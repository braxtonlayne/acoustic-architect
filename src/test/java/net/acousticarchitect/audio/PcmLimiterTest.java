package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PcmLimiterTest {
    private static void assertWithinCeiling(float[] buf, int samples) {
        for (int i = 0; i < samples; i++) {
            float v = buf[i];
            assertTrue(Float.isFinite(v), "non-finite at " + i);
            assertTrue(Math.abs(v) <= PcmLimiter.CEILING, "sample " + i + " = " + v);
        }
    }

    @Test
    void thirtyDbOnFullScaleFixtureNeverExceedsCeiling() throws Exception {
        PcmClip ref = TestAudio.reference(TestAudio.STEREO_OGG);
        float[] buf = ref.interleaved().clone();
        // make it full scale, then +30 dB
        float peak = Gain.peakOf(ref);
        float g = (1f / peak) * Gain.dbToLinear(30f);
        for (int i = 0; i < buf.length; i++) {
            buf[i] *= g;
        }
        PcmLimiter lim = new PcmLimiter(44100);
        for (int off = 0; off < buf.length; off += 2048) {
            int frames = Math.min(1024, (buf.length - off) / 2);
            float[] part = java.util.Arrays.copyOfRange(buf, off, off + frames * 2);
            lim.process(part, frames, 2);
            assertWithinCeiling(part, frames * 2);
            System.arraycopy(part, 0, buf, off, part.length);
        }
        assertTrue(Gain.peakOf(buf, 0, buf.length) > 0.5f, "limiter must not mute the signal");
    }

    @Test
    void noiseTimesThousandStaysBounded() {
        Random rnd = new Random(42);
        float[] buf = new float[2 * 4096];
        PcmLimiter lim = new PcmLimiter(48000);
        for (int round = 0; round < 50; round++) {
            for (int i = 0; i < buf.length; i++) {
                buf[i] = (rnd.nextFloat() * 2f - 1f) * 1000f;
            }
            lim.process(buf, 4096, 2);
            assertWithinCeiling(buf, buf.length);
        }
    }

    @Test
    void nanAndInfinityBecomeSilenceOrLimited() {
        float[] buf = {Float.NaN, 0.5f, Float.POSITIVE_INFINITY, -0.25f, Float.NEGATIVE_INFINITY, Float.NaN,
                Float.MAX_VALUE, -Float.MAX_VALUE, 0.1f, 0.1f};
        PcmLimiter lim = new PcmLimiter(44100);
        lim.process(buf, 5, 2);
        assertWithinCeiling(buf, buf.length);
        assertEquals(0f, buf[0]);
        assertEquals(0f, buf[2]);
        assertEquals(0f, buf[4]);
        assertEquals(0f, buf[5]);
    }

    @Test
    void quietSignalPassesUntouchedAndLinkedChannelsKeepBalance() {
        float[] quiet = {0.1f, -0.2f, 0.3f, 0.4f};
        float[] copy = quiet.clone();
        new PcmLimiter(44100).process(quiet, 2, 2);
        org.junit.jupiter.api.Assertions.assertArrayEquals(copy, quiet);

        float[] loud = {4f, 1f}; // left needs 4x reduction; right must be reduced by the same factor
        new PcmLimiter(44100).process(loud, 1, 2);
        assertEquals(PcmLimiter.CEILING, loud[0], 1e-6f);
        assertEquals(PcmLimiter.CEILING / 4f, loud[1], 1e-6f);
    }

    @Test
    void releaseRecoversSmoothlyOverAboutFiftyMs() {
        int rate = 48000;
        PcmLimiter lim = new PcmLimiter(rate);
        float[] spike = {10f};
        lim.process(spike, 1, 1);
        float afterSpike = lim.currentGain();
        assertEquals(0.0944f, afterSpike, 1e-4f);
        float[] quiet = new float[rate / 20]; // 50 ms of silence = one time constant
        lim.process(quiet, quiet.length, 1);
        float g = lim.currentGain();
        assertEquals(0.0944f + (1f - 0.0944f) * (1f - (float) Math.exp(-1.0)), g, 0.01f);
        lim.process(quiet, quiet.length, 1);
        assertTrue(lim.currentGain() > 0.85f && lim.currentGain() < 1f, "gain after 100 ms release: " + lim.currentGain());
        float[] more = new float[rate];
        lim.process(more, more.length, 1);
        assertEquals(1f, lim.currentGain());
    }

    @Test
    void toPcm16RoundsAndClamps() {
        float[] in = {0f, 1f, -1f, 2f, -2f, 0.5f, Float.NaN, 1e9f, -1e9f, 1f / 32767f};
        ShortBuffer sb = ShortBuffer.allocate(in.length);
        PcmLimiter.toPcm16(in, in.length, sb);
        sb.flip();
        short[] want = {0, 32767, -32767, 32767, -32768, 16384, 0, 32767, -32768, 1};
        for (int i = 0; i < want.length; i++) {
            assertEquals(want[i], sb.get(i), "index " + i);
        }
        ByteBuffer bb = ByteBuffer.allocateDirect(in.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        PcmLimiter.toPcm16(in, in.length, bb);
        bb.flip();
        assertEquals(in.length * 2, bb.remaining());
        assertEquals(32767, bb.getShort(2));
        assertEquals(-32768, bb.getShort(8));
    }
}
