package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.acousticarchitect.audio.AudioSources;
import net.acousticarchitect.audio.ClipSpec;
import net.acousticarchitect.audio.ClippedPcmStream;
import net.acousticarchitect.audio.PcmClip;
import net.acousticarchitect.audio.PcmLimiter;
import net.acousticarchitect.audio.PcmSource;
import net.acousticarchitect.audio.VorbisDecoder;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

class PcmRenderTest {
    private static final int CEILING_16 = Math.round(PcmLimiter.CEILING * 32767f);

    private static ByteBuffer fixture(String name) throws IOException {
        try (InputStream in = PcmRenderTest.class.getResourceAsStream("/fixtures/" + name)) {
            assertNotNull(in, name);
            byte[] b = in.readAllBytes();
            ByteBuffer buf = MemoryUtil.memAlloc(b.length);
            buf.put(b).flip();
            return buf;
        }
    }

    private static int maxAbs(PcmRender.Rendered r) {
        ByteBuffer b = r.pcm().duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int max = 0;
        while (b.remaining() >= 2) {
            max = Math.max(max, Math.abs((int) b.getShort()));
        }
        return max;
    }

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
    void clippedFixtureHasExactlyTheClippedFramesAndNeverExceedsTheCeiling() throws Exception {
        long start = 1000;
        long end = 1000 + 30_000;
        for (boolean mono : new boolean[] {false, true}) {
            for (float gain : new float[] {1f, 2f, 8f}) {
                ClipSpec spec = new ClipSpec(start, end, start, false, mono, gain, 220);
                try (PcmSource s = AudioSources.open(fixture("tone_stereo_44k.ogg"), true, spec)) {
                    PcmRender.Rendered r = PcmRender.render(s, 44100 * 5);
                    String what = "mono=" + mono + " gain=" + gain;
                    assertEquals(30_000, r.frames(), what);
                    assertEquals(mono ? 1 : 2, r.channels(), what);
                    assertEquals(44100, r.sampleRate(), what);
                    assertEquals(r.bytes(), r.pcm().remaining(), what);
                    assertTrue(r.pcm().isDirect(), what);
                    assertTrue(r.peak() <= PcmLimiter.CEILING + 1e-4f, what + " peak " + r.peak());
                    assertTrue(maxAbs(r) <= CEILING_16, what + " 16-bit peak " + maxAbs(r));
                }
            }
        }
    }

    @Test
    void wavAndMonoFixturesRenderToo() throws Exception {
        ByteBuffer ogg = fixture("sweep_mono_22k.ogg");
        PcmClip clip = VorbisDecoder.decodeAll(ogg);
        MemoryUtil.memFree(ogg);
        try (PcmSource s = ClippedPcmStream.of(clip, ClipSpec.range(0, clip.frames()))) {
            PcmRender.Rendered r = PcmRender.render(s, clip.frames());
            assertEquals(clip.frames(), r.frames());
            assertEquals(1, r.channels());
            assertEquals(22050, r.sampleRate());
        }
    }

    @Test
    void aFullScaleSquareWithBoostIsLimitedExactlyLikeTheStreamingPath() throws Exception {
        PcmClip loud = loudSquare(2, 20_000);
        try (PcmSource s = ClippedPcmStream.of(loud, new ClipSpec(0, -1, 0, false, false, 6f, 0))) {
            PcmRender.Rendered r = PcmRender.render(s, 20_000);
            assertEquals(20_000, r.frames());
            assertTrue(maxAbs(r) <= CEILING_16, "peak " + maxAbs(r));
            assertTrue(maxAbs(r) > CEILING_16 * 0.9, "the limiter should hold the level near the ceiling, not mute it");
        }
    }

    @Test
    void aSourceLongerThanTheCapIsRejected() {
        PcmClip clip = loudSquare(1, 10_000);
        try (PcmSource s = ClippedPcmStream.of(clip, ClipSpec.whole())) {
            assertThrows(IOException.class, () -> PcmRender.render(s, 9_999));
        }
        try (PcmSource s = ClippedPcmStream.of(clip, ClipSpec.whole())) {
            assertThrows(IOException.class, () -> PcmRender.render(s, 10_000 - 1));
        }
    }

    @Test
    void anEmptyClipIsRejected() {
        PcmClip clip = loudSquare(1, 100);
        try (PcmSource s = ClippedPcmStream.of(clip, ClipSpec.range(100, 100))) {
            assertThrows(IOException.class, () -> PcmRender.render(s, 1000));
        }
    }

    @Test
    void shortClipsDoNotKeepAFiveSecondBuffer() throws Exception {
        PcmClip clip = loudSquare(1, 1000);
        try (PcmSource s = ClippedPcmStream.of(clip, ClipSpec.whole())) {
            PcmRender.Rendered r = PcmRender.render(s, 44100 * 5);
            assertEquals(2000, r.pcm().capacity());
        }
    }
}
