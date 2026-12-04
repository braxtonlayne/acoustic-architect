package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioFormat;
import net.acousticarchitect.audio.AudioFormatException;
import net.acousticarchitect.audio.AudioSources;
import net.acousticarchitect.audio.ClipSpec;
import net.acousticarchitect.audio.ClippedPcmStream;
import net.acousticarchitect.audio.PcmClip;
import net.acousticarchitect.audio.PcmLimiter;
import net.acousticarchitect.audio.PcmSource;
import net.acousticarchitect.core.cue.ClipRange;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

class PcmAudioStreamTest {
    private static final int CEILING_16 = Math.round(PcmLimiter.CEILING * 32767f);

    private static ByteBuffer fixture(String name) throws IOException {
        try (InputStream in = PcmAudioStreamTest.class.getResourceAsStream("/fixtures/" + name)) {
            assertNotNull(in, name);
            byte[] b = in.readAllBytes();
            ByteBuffer buf = MemoryUtil.memAlloc(b.length);
            buf.put(b).flip();
            return buf;
        }
    }

    private static PcmSource stereoFixture(ClipSpec spec) throws IOException, AudioFormatException {
        return AudioSources.open(fixture("tone_stereo_44k.ogg"), true, spec);
    }

    /** A full-scale square wave, the worst case for clipping once gain is applied. */
    private static PcmClip loudSquare(int channels, int frames) {
        float[] pcm = new float[frames * channels];
        for (int f = 0; f < frames; f++) {
            float v = (f / 50) % 2 == 0 ? 1f : -1f;
            for (int c = 0; c < channels; c++) {
                pcm[f * channels + c] = v;
            }
        }
        return new PcmClip(pcm, channels, 44100);
    }

    @Test
    void formatIsLittleEndianSixteenBitWithTheSourceChannelsAndRate() throws Exception {
        try (PcmAudioStream stereo = new PcmAudioStream(stereoFixture(ClipSpec.whole()))) {
            AudioFormat f = stereo.getFormat();
            assertEquals(44100f, f.getSampleRate());
            assertEquals(16, f.getSampleSizeInBits());
            assertEquals(2, f.getChannels());
            assertFalse(f.isBigEndian());
            assertEquals(AudioFormat.Encoding.PCM_SIGNED, f.getEncoding());
        }
        ClipSpec mono = new ClipSpec(0, -1, 0, false, true, 1f, 0);
        try (PcmAudioStream s = new PcmAudioStream(stereoFixture(mono))) {
            assertEquals(1, s.getFormat().getChannels(), "downmixToMono must give the engine a mono stream for 3D");
        }
    }

    @Test
    void byteCountsMatchTheClipAndTheStreamEndsWithNull() throws Exception {
        long frames = 30_000;
        try (PcmAudioStream s = new PcmAudioStream(stereoFixture(ClipSpec.range(1000, 1000 + frames)))) {
            long total = 0;
            int reads = 0;
            ByteBuffer b;
            while ((b = s.read(16384)) != null) {
                assertTrue(b.remaining() <= 16384);
                assertEquals(0, b.remaining() % 4, "whole stereo frames only");
                assertEquals(ByteOrder.LITTLE_ENDIAN, b.order());
                total += b.remaining();
                reads++;
                assertTrue(reads < 100);
            }
            assertEquals(frames * 4, total);
            assertEquals(frames * 4, s.bytesStreamed());
            assertTrue(s.isEof());
            assertNull(s.read(16384));
        }
    }

    @Test
    void cueVolumeTwoNeverExceedsTheLimiterCeiling() throws Exception {
        // cue volume 2.0 is applied as PCM gain before the limiter, plus +24 dB of normalize gain on top
        float gain = 2.0f * net.acousticarchitect.audio.Gain.dbToLinear(24f);
        for (int channels = 1; channels <= 2; channels++) {
            ClipSpec spec = new ClipSpec(0, -1, 0, true, false, gain, 0);
            try (PcmAudioStream s = new PcmAudioStream(ClippedPcmStream.of(loudSquare(channels, 20_000), spec))) {
                int maxAbs = 0;
                long samples = 0;
                for (int i = 0; i < 30; i++) {
                    ByteBuffer b = s.read(8192);
                    assertNotNull(b);
                    while (b.remaining() >= 2) {
                        maxAbs = Math.max(maxAbs, Math.abs((int) b.getShort()));
                        samples++;
                    }
                }
                assertTrue(samples > 40_000);
                assertTrue(maxAbs <= CEILING_16, "sample " + maxAbs + " above the -0.5 dBFS ceiling " + CEILING_16);
                assertTrue(maxAbs > CEILING_16 / 2, "the limiter must not silence the clip");
                assertTrue(s.peak() <= PcmLimiter.CEILING + 1e-6f);
            }
        }
    }

    @Test
    void pcmGainFromVolumeSplitReachesTheLimiterNotOpenAl() {
        assertEquals(2f, VolumeSplit.pcmGain(2f));
        assertEquals(1f, VolumeSplit.sourceGain(2f));
        assertEquals(1f, VolumeSplit.pcmGain(0.4f));
        assertEquals(0.4f, VolumeSplit.sourceGain(0.4f));
        assertEquals(0f, VolumeSplit.sourceGain(-1f));
        float v = 1.7f;
        assertEquals(v, VolumeSplit.pcmGain(v) * VolumeSplit.sourceGain(v), 1e-6f);
    }

    @Test
    void readsAreAllocationFreeOnceWarm() throws Exception {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        ClipSpec spec = new ClipSpec(1234, 100_001, 5000, true, false, 2.5f, 200);
        try (PcmAudioStream s = new PcmAudioStream(stereoFixture(spec))) {
            for (int i = 0; i < 400; i++) {
                assertNotNull(s.read(44100 * 4));
            }
            long before = bean.getThreadAllocatedBytes(tid);
            for (int i = 0; i < 400; i++) {
                assertNotNull(s.read(44100 * 4));
            }
            long allocated = bean.getThreadAllocatedBytes(tid) - before;
            assertTrue(allocated < 2048, "allocated " + allocated + " bytes over 400 one-second reads");
        }
    }

    @Test
    void closeRunsTheHookOnceAndStopsReading() throws Exception {
        PcmAudioStream s = new PcmAudioStream(stereoFixture(ClipSpec.whole()));
        int[] closed = new int[1];
        s.setOnClose(() -> closed[0]++);
        assertNotNull(s.read(4096));
        s.close();
        s.close();
        assertEquals(1, closed[0]);
        assertNull(s.read(4096));
    }

    @Test
    void clipRangeMapsOntoClipSpec() {
        ClipRange range = new ClipRange(1000, 90_000, 5000, -6f, 5);
        ClipSpec spec = ClipSpecs.map(range, 48_000, true, true, 2f);
        assertEquals(1000, spec.startFrame());
        assertEquals(90_000, spec.endFrame());
        assertEquals(5000, spec.loopStartFrame());
        assertTrue(spec.loop());
        assertTrue(spec.downmixToMono());
        assertEquals(net.acousticarchitect.audio.Gain.dbToLinear(-6f) * 2f, spec.gainLinear(), 1e-6f);
        assertEquals(240, spec.edgeFadeFrames(), "5 ms at 48 kHz");

        ClipSpec whole = ClipSpecs.map(ClipRange.FULL, 44_100, false, false, 1f);
        assertEquals(-1, whole.endFrame(), "end -1 (EOF) is kept");
        assertEquals(0, whole.startFrame());
        assertEquals(1f, whole.gainLinear(), 1e-6f);
        assertEquals(0, whole.edgeFadeFrames());
        assertFalse(whole.loop());

        // a looping range whose loop start lies before its start (the Studio's loop-seam audition; sanitized cues never
        // have one) plays start -> end once and then loops from the earlier loop start
        ClipSpec early = ClipSpecs.map(new ClipRange(500, -1, 100, 0f, 0), 44_100, true, false, 1f);
        assertTrue(early.loopBeforeStart());
        assertEquals(100, early.effectiveLoopStart());
        // a normal cue range keeps the standard rule
        ClipSpec normal = ClipSpecs.map(new ClipRange(500, -1, 900, 0f, 0), 44_100, true, false, 1f);
        assertFalse(normal.loopBeforeStart());
        assertEquals(900, normal.effectiveLoopStart());
    }

    @Test
    void recentBytesSumTheLastBuffersHandedOut() throws Exception {
        long frames = 30_000;
        try (PcmAudioStream s = new PcmAudioStream(stereoFixture(ClipSpec.range(0, frames)))) {
            assertEquals(0, s.recentBytes(0));
            assertEquals(-1, s.recentBytes(1), "nothing read yet");
            int[] sizes = new int[16];
            int reads = 0;
            ByteBuffer b;
            while ((b = s.read(16384)) != null) {
                sizes[reads++] = b.remaining();
                long expected = 0;
                for (int n = 1; n <= Math.min(reads, PcmAudioStream.RECENT_READS); n++) {
                    expected += sizes[reads - n];
                    assertEquals(expected, s.recentBytes(n), n + " buffers after " + reads + " reads");
                }
                assertEquals(-1, s.recentBytes(Math.min(reads, PcmAudioStream.RECENT_READS) + 1));
            }
            // 120000 bytes in 16384-byte buffers: 7 full ones and a short tail, which is counted at its real size
            assertEquals(8, reads);
            assertEquals(frames * 4 - 7 * 16384, s.recentBytes(1));
            assertEquals(frames * 4, s.recentBytes(8));
            assertEquals(-1, s.recentBytes(-1));
        }
    }

    @Test
    void recentBytesKeepWorkingAfterTheRingWraps() throws Exception {
        ClipSpec spec = new ClipSpec(0, 50_000, 0, true, false, 1f, 0);
        try (PcmAudioStream s = new PcmAudioStream(stereoFixture(spec))) {
            for (int i = 0; i < 37; i++) {
                assertNotNull(s.read(4096 + 4 * (i % 5)));
            }
            // the last four reads were i = 33..36
            assertEquals(4 * 4096L + 4 * (3 + 4 + 0 + 1), s.recentBytes(4));
            assertEquals(s.bytesStreamed() - 29 * 4096L - 4 * (5 * (0 + 1 + 2 + 3 + 4) + 0 + 1 + 2 + 3),
                    s.recentBytes(8));
        }
    }
}
