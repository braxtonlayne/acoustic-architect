package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StaticPcmPolicyTest {
    private static final AudioHeader TEN_SECONDS = new AudioHeader(2, 44100, 441_000);

    @Test
    void shortNonLoopingClipsAreStatic() {
        assertTrue(StaticPcmPolicy.isStatic(false, 0, 44100, TEN_SECONDS));
        assertTrue(StaticPcmPolicy.isStatic(false, 1000, 1000 + 5 * 44100, TEN_SECONDS), "exactly 5 s is still static");
    }

    @Test
    void clippedLengthDecidesNotFileLength() {
        assertTrue(StaticPcmPolicy.isStatic(false, 100_000, 200_000, TEN_SECONDS), "a 10 s file clipped to 2.3 s");
        assertFalse(StaticPcmPolicy.isStatic(false, 0, -1, TEN_SECONDS), "end of file of a 10 s file");
        assertFalse(StaticPcmPolicy.isStatic(false, 0, 5 * 44100 + 1, TEN_SECONDS), "one frame over 5 s");
        assertTrue(StaticPcmPolicy.isStatic(false, 441_000 - 22_050, -1, TEN_SECONDS), "last half second to EOF");
    }

    @Test
    void loopingUnknownOrEmptyClipsStream() {
        assertFalse(StaticPcmPolicy.isStatic(true, 0, 44100, TEN_SECONDS), "loops never go static");
        assertFalse(StaticPcmPolicy.isStatic(false, 0, 44100, null), "unknown header streams");
        assertFalse(StaticPcmPolicy.isStatic(false, 500_000, -1, TEN_SECONDS), "start past the end is empty");
        assertFalse(StaticPcmPolicy.isStatic(false, 10, 10, TEN_SECONDS), "empty range");
    }

    @Test
    void endBeyondTheFileIsClamped() {
        assertEquals(441_000 - 400_000, StaticPcmPolicy.clippedFrames(400_000, 9_999_999, TEN_SECONDS));
        assertEquals(0, StaticPcmPolicy.clippedFrames(9_999_999, -1, TEN_SECONDS));
    }

    @Test
    void gainQuantizesUpwardAndNeverBelowOne() {
        assertEquals(1f, StaticPcmPolicy.quantizeGain(0.3f));
        assertEquals(1f, StaticPcmPolicy.quantizeGain(1f));
        assertEquals(1.25f, StaticPcmPolicy.quantizeGain(1.01f));
        assertEquals(1.25f, StaticPcmPolicy.quantizeGain(1.25f));
        assertEquals(2f, StaticPcmPolicy.quantizeGain(1.99f));
        for (float g = 1f; g <= 2f; g += 0.013f) {
            float q = StaticPcmPolicy.quantizeGain(g);
            assertTrue(q >= g && q - g < StaticPcmPolicy.GAIN_STEP + 1e-5f, g + " -> " + q);
        }
    }

    @Test
    void pcmBytesCountsChannelsAndDownmix() {
        assertEquals(400, StaticPcmPolicy.pcmBytes(100, 2, false));
        assertEquals(200, StaticPcmPolicy.pcmBytes(100, 2, true));
        assertEquals(200, StaticPcmPolicy.pcmBytes(100, 1, false));
        assertEquals(400, StaticPcmPolicy.pcmBytes(100, 0, false), "unknown channels are sized as stereo");
    }
}
