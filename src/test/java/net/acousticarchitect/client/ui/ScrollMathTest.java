package net.acousticarchitect.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScrollMathTest {
    @Test
    void contentThatFitsCannotScroll() {
        assertEquals(0, ScrollMath.maxScroll(100, 100));
        assertEquals(0, ScrollMath.maxScroll(40, 100));
        assertEquals(60, ScrollMath.maxScroll(160, 100));
        assertEquals(0.0, ScrollMath.clamp(50, 40, 100));
        assertEquals(60.0, ScrollMath.clamp(500, 160, 100));
        assertEquals(0.0, ScrollMath.clamp(-3, 160, 100));
        assertEquals(12.5, ScrollMath.clamp(12.5, 160, 100));
    }

    @Test
    void thumbIsProportionalWithAMinimum() {
        assertEquals(100, ScrollMath.thumbLength(50, 100, 100, 12), "content fits: thumb fills the track");
        assertEquals(50, ScrollMath.thumbLength(200, 100, 100, 12));
        assertEquals(12, ScrollMath.thumbLength(100_000, 100, 100, 12));
        assertEquals(8, ScrollMath.thumbLength(100_000, 100, 8, 12), "never longer than the track");
        assertEquals(100, ScrollMath.thumbLength(0, 100, 100, 12));
    }

    @Test
    void thumbOffsetSpansTheTrack() {
        int content = 1000, view = 100, track = 100;
        int thumb = ScrollMath.thumbLength(content, view, track, 12);
        assertEquals(0, ScrollMath.thumbOffset(0, content, view, track, thumb));
        assertEquals(track - thumb, ScrollMath.thumbOffset(900, content, view, track, thumb));
        assertEquals(track - thumb, ScrollMath.thumbOffset(5000, content, view, track, thumb));
        assertEquals((track - thumb) / 2, ScrollMath.thumbOffset(450, content, view, track, thumb));
        assertEquals(0, ScrollMath.thumbOffset(30, 50, view, track, track));
    }

    @Test
    void draggingTheThumbIsTheInverseOfDrawingIt() {
        int content = 3210, view = 140, track = 140;
        int thumb = ScrollMath.thumbLength(content, view, track, 12);
        for (int offset = 0; offset <= track - thumb; offset++) {
            double scroll = ScrollMath.scrollForThumb(offset, content, view, track, thumb);
            assertEquals(offset, ScrollMath.thumbOffset(scroll, content, view, track, thumb));
        }
        assertEquals(0.0, ScrollMath.scrollForThumb(-20, content, view, track, thumb));
        assertEquals(content - view, ScrollMath.scrollForThumb(9999, content, view, track, thumb));
        assertEquals(0.0, ScrollMath.scrollForThumb(5, 50, view, track, track), "no travel, no scroll");
    }

    @Test
    void onlyVisibleRowsAreInRange() {
        // 16-px rows in a 100-px view.
        assertEquals(0, ScrollMath.firstVisibleRow(0, 16));
        assertEquals(7, ScrollMath.endVisibleRow(0, 16, 100, 1000));
        assertEquals(1, ScrollMath.firstVisibleRow(16, 16));
        assertEquals(0, ScrollMath.firstVisibleRow(15.9, 16));
        assertEquals(8, ScrollMath.endVisibleRow(16, 16, 100, 1000));
        assertEquals(3, ScrollMath.endVisibleRow(0, 16, 100, 3), "capped at the row count");
        assertEquals(0, ScrollMath.endVisibleRow(0, 16, 100, 0));
        // A million rows still draw a handful.
        double scroll = 16.0 * 500_000;
        int first = ScrollMath.firstVisibleRow(scroll, 16), end = ScrollMath.endVisibleRow(scroll, 16, 100, 1_000_000);
        assertEquals(500_000, first);
        assertTrue(end - first <= 8);
    }

    @Test
    void rowUnderTheCursor() {
        assertEquals(0, ScrollMath.rowAt(0, 16, 0, 10));
        assertEquals(0, ScrollMath.rowAt(0, 16, 15.9, 10));
        assertEquals(1, ScrollMath.rowAt(0, 16, 16, 10));
        assertEquals(3, ScrollMath.rowAt(40, 16, 10, 10));
        assertEquals(-1, ScrollMath.rowAt(0, 16, 200, 10), "below the last row");
        assertEquals(-1, ScrollMath.rowAt(0, 16, -1, 10));
        assertEquals(-1, ScrollMath.rowAt(0, 16, 5, 0));
    }

    @Test
    void revealScrollsTheLeastNeeded() {
        assertEquals(40.0, ScrollMath.scrollToReveal(40, 48, 16, 100), "already visible");
        assertEquals(32.0, ScrollMath.scrollToReveal(40, 32, 16, 100), "above: align to top");
        assertEquals(76.0, ScrollMath.scrollToReveal(40, 160, 16, 100), "below: align to bottom");
        assertEquals(0.0, ScrollMath.scrollToReveal(0, 0, 16, 100));
    }

    @Test
    void easingConvergesAndLandsExactly() {
        double value = 0;
        for (int i = 0; i < 120; i++) {
            double next = ScrollMath.ease(value, 300, 1 / 60.0);
            assertTrue(next >= value && next <= 300, "overshoot or reversal");
            value = next;
        }
        assertEquals(300.0, value);
        assertEquals(300.0, ScrollMath.ease(299.7, 300, 0.001), "within half a pixel snaps");
        assertEquals(10.0, ScrollMath.ease(10, 10, 0.016));
        // A long frame cannot overshoot.
        assertTrue(ScrollMath.ease(0, 300, 5.0) <= 300);
    }
}
