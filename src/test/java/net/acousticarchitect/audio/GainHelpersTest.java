package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GainHelpersTest {
    @Test
    void decibelConversions() {
        assertEquals(1f, Gain.dbToLinear(0f), 1e-6f);
        assertEquals(0.5011872f, Gain.dbToLinear(-6f), 1e-6f);
        assertEquals(-6f, Gain.linearToDb(0.5011872f), 1e-4f);
        assertEquals(Float.NEGATIVE_INFINITY, Gain.linearToDb(0f));
    }

    @Test
    void peakAndNormalize() throws Exception {
        PcmClip c = new PcmClip(new float[] {0.1f, -0.5f, 0.25f, 0.2f}, 2, 8000);
        assertEquals(0.5f, Gain.peakOf(c));
        assertEquals(0.25f, Gain.peakOf(c, 1, 2));
        assertEquals(0f, Gain.peakOf(c, 2, 2));
        float db = Gain.normalizeGainDb(0.5f);
        assertEquals(Gain.DEFAULT_TARGET_DBFS, Gain.linearToDb(0.5f * Gain.dbToLinear(db)), 1e-4f);
        assertEquals(0f, Gain.normalizeGainDb(0f));
        assertTrue(Gain.normalizeGainDb(0.125f, -3f) > 14f);
    }

    @Test
    void edgeFadesApplyInPlace() {
        float[] s = new float[20];
        java.util.Arrays.fill(s, 1f);
        EdgeFades.apply(s, 10, 2, 4, 4);
        assertEquals(0f, s[0]);
        assertEquals(0.25f, s[2]);
        assertEquals(0.75f, s[6]);
        assertEquals(1f, s[8]);
        assertEquals(0f, s[18]);
        assertEquals(0.25f, s[16]);
        assertEquals(240, EdgeFades.msToFrames(5, 48000));
    }

    @Test
    void downmixHelper() {
        float[] out = new float[3];
        Downmix.stereoToMono(new float[] {1f, 0f, 0.5f, 0.5f, -1f, 1f}, 3, out);
        org.junit.jupiter.api.Assertions.assertArrayEquals(new float[] {0.5f, 0.5f, 0f}, out);
    }
}
