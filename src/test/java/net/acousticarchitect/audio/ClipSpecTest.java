package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ClipSpecTest {
    @Test
    void effectiveLoopStartFallsBackToStart() {
        assertEquals(500, new ClipSpec(500, -1, 100, true, false, 1f, 0).effectiveLoopStart());
        assertEquals(500, new ClipSpec(500, -1, 500, true, false, 1f, 0).effectiveLoopStart());
        assertEquals(900, new ClipSpec(500, -1, 900, true, false, 1f, 0).effectiveLoopStart());
        // only the explicit opt-in honours a loop start below the start
        assertEquals(100, new ClipSpec(500, -1, 100, true, false, 1f, 0, true).effectiveLoopStart());
        assertEquals(500, new ClipSpec(500, -1, -1, true, false, 1f, 0, true).effectiveLoopStart());
    }

    @Test
    void clampToKnownTotal() {
        ClipSpec c = new ClipSpec(50, 5000, 10, true, true, 2f, 7).clampTo(1000);
        assertEquals(50, c.startFrame());
        assertEquals(1000, c.endFrame());
        assertEquals(50, c.loopStartFrame());
        assertEquals(7, c.edgeFadeFrames());

        ClipSpec eof = new ClipSpec(5000, -1, 6000, false, false, 1f, 0).clampTo(1000);
        assertEquals(1000, eof.startFrame());
        assertEquals(1000, eof.endFrame());

        ClipSpec inverted = new ClipSpec(400, 300, 0, false, false, 1f, 0).clampTo(1000);
        assertEquals(400, inverted.endFrame());

        ClipSpec ok = new ClipSpec(10, 900, 300, true, false, 1f, 0).clampTo(1000);
        assertEquals(300, ok.loopStartFrame());
        assertEquals(900, ok.endFrame());
    }

    @Test
    void rejectsBadValues() {
        assertThrows(IllegalArgumentException.class, () -> new ClipSpec(-1, 0, 0, false, false, 1f, 0));
        assertThrows(IllegalArgumentException.class, () -> new ClipSpec(0, 0, 0, false, false, Float.NaN, 0));
        assertThrows(IllegalArgumentException.class, () -> new ClipSpec(0, 0, 0, false, false, -1f, 0));
        assertThrows(IllegalArgumentException.class, () -> new ClipSpec(0, 0, 0, false, false, 1f, -1));
    }
}
