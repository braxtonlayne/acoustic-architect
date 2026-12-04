package net.acousticarchitect.client.studio.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.cue.ClipRange;
import org.junit.jupiter.api.Test;

class HandlesTest {
    private static final int RATE = 48_000;
    private static final long TOTAL = 480_000;

    private static void assertInvariant(Handles h) {
        assertTrue(h.start() >= 0, "start >= 0");
        assertTrue(h.start() <= h.loop(), "start <= loop");
        assertTrue(h.loop() + h.minLen() <= h.end(), "loop + minLen <= end");
        assertTrue(h.end() <= h.total(), "end <= total");
        assertTrue(h.end() - h.start() >= h.minLen(), "min length");
    }

    @Test
    void fullRangeStartsAtWholeFile() {
        Handles h = new Handles(TOTAL, RATE, ClipRange.FULL);
        assertEquals(0, h.start());
        assertEquals(0, h.loop());
        assertEquals(TOTAL, h.end());
        assertEquals(48, h.minLen());
        assertEquals(ClipRange.FULL, h.toRange(0f));
    }

    @Test
    void initialRangeIsClamped() {
        Handles h = new Handles(TOTAL, RATE, new ClipRange(900_000, 1_000_000, 5, 99f, 500));
        assertInvariant(h);
        assertEquals(TOTAL, h.end());
        assertEquals(24f, h.toRange(99f).normalizeGainDb());
        assertEquals(50, h.toRange(0f).edgeFadeMs());
        h = new Handles(TOTAL, RATE, new ClipRange(100, 100, 100, 0f, 0));
        assertInvariant(h);
        h = new Handles(10, RATE, ClipRange.FULL);
        assertEquals(10, h.minLen());
        assertInvariant(h);
        assertThrows(IllegalArgumentException.class, () -> new Handles(0, RATE, ClipRange.FULL));
    }

    @Test
    void settersKeepTheOrdering() {
        Handles h = new Handles(TOTAL, RATE, new ClipRange(1000, 400_000, 2000, 0f, 5));
        h.setStart(-50);
        assertEquals(0, h.start());
        h.setStart(10_000_000);
        assertEquals(h.end() - h.minLen(), h.start());
        assertInvariant(h);

        h = new Handles(TOTAL, RATE, new ClipRange(1000, 400_000, 2000, 0f, 5));
        h.setLoop(500);
        assertEquals(1000, h.loop()); // not before start
        h.setLoop(10_000_000);
        assertEquals(400_000 - 48, h.loop());
        h.setEnd(100);
        assertEquals(h.loop() + 48, h.end()); // not before loop + minLen
        h.setEnd(10_000_000);
        assertEquals(TOTAL, h.end());
        assertInvariant(h);
    }

    @Test
    void loopFollowsStartWhenThereIsNoIntro() {
        Handles h = new Handles(TOTAL, RATE, ClipRange.FULL);
        h.setStart(5000);
        assertEquals(5000, h.loop());
        h.setLoop(9000);
        h.setStart(20_000); // start passes the loop point: loop is pushed along
        assertEquals(20_000, h.loop());
        h.setLoop(30_000);
        h.setStart(10_000); // intro exists: loop stays
        assertEquals(30_000, h.loop());
        assertInvariant(h);
    }

    @Test
    void rangeMapsEndOfFileAndFades() {
        Handles h = new Handles(TOTAL, RATE, ClipRange.FULL);
        assertEquals(0, h.edgeFadeMs());
        h.setEnd(TOTAL - 1000);
        ClipRange r = h.toRange(-2.5f);
        assertEquals(TOTAL - 1000, r.endSample());
        assertEquals(-2.5f, r.normalizeGainDb());
        assertEquals(Handles.TRIM_FADE_MS, r.edgeFadeMs());
        h.setEnd(TOTAL);
        h.setStart(0);
        assertEquals(-1, h.toRange(0f).endSample());
        assertFalse(h.trimmed());
        Handles fadedBase = new Handles(TOTAL, RATE, new ClipRange(0, -1, 0, 0f, 20));
        fadedBase.setStart(100);
        assertEquals(20, fadedBase.edgeFadeMs());
    }

    @Test
    void randomEditsNeverBreakTheInvariant() {
        Handles h = new Handles(TOTAL, RATE, new ClipRange(100, 300_000, 5000, 0f, 5));
        java.util.Random rnd = new java.util.Random(42);
        for (int i = 0; i < 20_000; i++) {
            long v = rnd.nextInt(700_000) - 100_000;
            switch (rnd.nextInt(3)) {
                case 0 -> h.setStart(v);
                case 1 -> h.setLoop(v);
                default -> h.setEnd(v);
            }
            assertInvariant(h);
        }
    }
}
