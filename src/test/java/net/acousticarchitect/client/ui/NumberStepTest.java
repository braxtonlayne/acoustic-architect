package net.acousticarchitect.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Stepping a number field, with and without an open end ("off" below a tempo, "no limit" beyond a score). */
class NumberStepTest {
    @Test
    void aPlainFieldClampsToItsRange() {
        assertEquals(6, AANumberField.step(5, 1, 0, 10, false, 0, 0));
        assertEquals(10, AANumberField.step(5, 100, 0, 10, false, 0, 0));
        assertEquals(0, AANumberField.step(5, -100, 0, 10, false, 0, 0));
        assertEquals(10, AANumberField.step(10, Long.MAX_VALUE / 2, 0, 10, false, 0, 0));
    }

    @Test
    void tempoStepsBelowTwentyToOffAndBackToAUsefulTempo() {
        // Tempo: 20..300 BPM, 0 = off, the first step away from off lands on 120.
        assertEquals(21, AANumberField.step(20, 1, 20, 300, true, 0, 120));
        assertEquals(0, AANumberField.step(20, -1, 20, 300, true, 0, 120));
        assertEquals(0, AANumberField.step(25, -10, 20, 300, true, 0, 120));
        assertEquals(300, AANumberField.step(295, 10, 20, 300, true, 0, 120), "the other end is a plain clamp");
        assertEquals(120, AANumberField.step(0, 1, 20, 300, true, 0, 120));
        assertEquals(120, AANumberField.step(0, -1, 20, 300, true, 0, 120));
        assertEquals(120, AANumberField.step(0, 10, 20, 300, true, 0, 120));
        assertEquals(0, AANumberField.step(0, 0, 20, 300, true, 0, 120), "no step, no change");
    }

    @Test
    void anOpenEndAboveTheRange() {
        int open = Integer.MAX_VALUE, min = -1_000_000, max = 1_000_000;
        assertEquals(open, AANumberField.step(max, 1, min, max, true, open, 0));
        assertEquals(open, AANumberField.step(max - 5, 10, min, max, true, open, 0));
        assertEquals(min, AANumberField.step(min, -1, min, max, true, open, 0), "the other end is a plain clamp");
        assertEquals(0, AANumberField.step(open, -1, min, max, true, open, 0));
        assertEquals(0, AANumberField.step(open, 1, min, max, true, open, 0));
    }

    @Test
    void anOpenEndBelowTheRangeAtTheIntegerLimit() {
        int open = Integer.MIN_VALUE, min = -1_000_000, max = 1_000_000;
        assertEquals(open, AANumberField.step(min, -1, min, max, true, open, 0));
        assertEquals(max, AANumberField.step(max, 10, min, max, true, open, 0));
        assertEquals(0, AANumberField.step(open, 10, min, max, true, open, 0), "no overflow stepping off the limit");
    }
}
