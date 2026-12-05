package net.acousticarchitect.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.client.ui.StudioLayout.Rect;
import org.junit.jupiter.api.Test;

class StudioLayoutTest {
    /** GUI-scaled sizes that real windows produce, from GUI scale 4 at 1080p up to scale 1 at 1440p. */
    private static final int[][] SIZES = {{480, 270}, {640, 360}, {683, 384}, {720, 405}, {800, 450}, {854, 480},
            {960, 540}, {1280, 720}, {1920, 1080}, {2560, 1440}, {640, 480}, {427, 240}, {759, 400}, {760, 400}};

    private static StudioLayout layout(int w, int h, boolean drawerOpen) {
        StudioLayout l = new StudioLayout();
        l.compute(w, h, drawerOpen);
        return l;
    }

    private static void assertInside(Rect r, int w, int h, String what) {
        assertTrue(r.x >= 0 && r.y >= 0 && r.right() <= w && r.bottom() <= h, what + " " + r + " leaves " + w + "x" + h);
        assertTrue(r.w > 0 && r.h > 0, what + " " + r + " is empty at " + w + "x" + h);
    }

    @Test
    void everythingIsOnScreenAtEverySize() {
        for (int[] s : SIZES) {
            for (boolean open : new boolean[] {false, true}) {
                StudioLayout l = layout(s[0], s[1], open);
                String at = " at " + s[0] + "x" + s[1] + (open ? " drawer open" : " drawer closed");
                assertInside(l.header, s[0], s[1], "header" + at);
                assertInside(l.title, s[0], s[1], "title" + at);
                assertInside(l.masterVolume, s[0], s[1], "master volume" + at);
                assertInside(l.close, s[0], s[1], "close" + at);
                assertInside(l.browser, s[0], s[1], "browser" + at);
                assertInside(l.waveform, s[0], s[1], "waveform" + at);
                assertInside(l.inspector, s[0], s[1], "inspector" + at);
                assertInside(l.drawer, s[0], s[1], "drawer" + at);
            }
        }
    }

    @Test
    void panelsNeverOverlapUnlessTheDrawerFloats() {
        for (int[] s : SIZES) {
            for (boolean open : new boolean[] {false, true}) {
                StudioLayout l = layout(s[0], s[1], open);
                String at = " at " + s[0] + "x" + s[1] + (open ? " open" : " closed");
                Rect[] panels = {l.header, l.browser, l.waveform, l.inspector};
                for (int i = 0; i < panels.length; i++) {
                    for (int j = i + 1; j < panels.length; j++) {
                        assertFalse(panels[i].intersects(panels[j]), "panels " + i + " and " + j + " overlap" + at);
                    }
                    if (!l.drawerOverlay) {
                        assertFalse(panels[i].intersects(l.drawer), "drawer overlaps panel " + i + at);
                    }
                }
                assertFalse(l.browser.intersects(l.drawer), "even a floating drawer must leave the browser" + at);
                assertFalse(l.header.intersects(l.drawer), "drawer under the header" + at);
            }
        }
    }

    @Test
    void headerControlsDoNotCollide() {
        for (int[] s : SIZES) {
            StudioLayout l = layout(s[0], s[1], false);
            assertFalse(l.masterVolume.intersects(l.close));
            assertFalse(l.title.intersects(l.masterVolume));
            assertTrue(l.masterVolume.right() < l.close.x);
            assertTrue(l.header.contains(l.close.x, l.close.y) && l.header.contains(l.masterVolume.x, l.masterVolume.y));
            assertTrue(l.masterVolume.w >= 96, "volume slider too narrow to read at " + s[0]);
            assertTrue(l.title.w >= 120, "no room for the title at " + s[0]);
            assertFalse(l.tutorial.intersects(l.title) || l.tutorial.intersects(l.masterVolume),
                    "the tutorial button sits between the title and the volume at " + s[0]);
            assertTrue(l.header.contains(l.tutorial.x, l.tutorial.y) && l.tutorial.right() < l.masterVolume.x);
        }
    }

    @Test
    void undoAndRedoSitTogetherBetweenTheTitleAndTheTutorialButton() {
        for (int[] s : SIZES) {
            StudioLayout l = layout(s[0], s[1], false);
            String at = " at " + s[0] + "x" + s[1];
            assertInside(l.undo, s[0], s[1], "undo" + at);
            assertInside(l.redo, s[0], s[1], "redo" + at);
            assertEquals(l.undo.right(), l.redo.x, "the two buttons touch" + at);
            assertEquals(l.undo.y, l.redo.y);
            assertEquals(l.tutorial.y, l.undo.y, "on the header's control line" + at);
            assertEquals(l.tutorial.h, l.undo.h);
            assertEquals(l.undo.w, l.redo.w);
            assertTrue(l.redo.right() < l.tutorial.x, "a gap before the tutorial button" + at);
            assertTrue(l.title.right() < l.undo.x, "a gap after the title" + at);
            assertTrue(l.header.contains(l.undo.x, l.undo.y) && l.header.contains(l.redo.x, l.redo.y));
            for (Rect other : new Rect[] {l.title, l.tutorial, l.masterVolume, l.close}) {
                assertFalse(l.undo.intersects(other) || l.redo.intersects(other), "header controls collide" + at);
            }
        }
    }

    @Test
    void theDesignMinimumHasWorkableSpace() {
        StudioLayout l = layout(640, 360, false);
        assertFalse(l.compact);
        assertTrue(l.drawerCollapsed);
        assertEquals(StudioLayout.RAIL_W, l.drawer.w);
        assertTrue(l.browser.w >= 136, "browser " + l.browser);
        assertTrue(l.waveform.w >= 440, "waveform " + l.waveform);
        assertTrue(l.waveform.h >= 150, "waveform " + l.waveform);
        assertTrue(l.inspector.h >= 112, "inspector " + l.inspector);
    }

    @Test
    void scaleFourAtTenEightyStillHoldsTogether() {
        StudioLayout l = layout(480, 270, false);
        assertTrue(l.compact);
        assertEquals(20, l.header.h);
        assertTrue(l.waveform.w >= 300, "waveform " + l.waveform);
        assertTrue(l.waveform.h >= 96, "waveform " + l.waveform);
        assertTrue(l.inspector.h >= 88, "inspector " + l.inspector);
    }

    @Test
    void drawerDocksOnlyOnWideScreens() {
        StudioLayout wide = layout(960, 540, true);
        assertFalse(wide.drawerCollapsed);
        assertFalse(wide.drawerOverlay);
        assertTrue(wide.drawer.w >= 148);
        assertEquals(wide.drawer.x - 4, wide.waveform.right(), "centre column ends a gap before the docked drawer");

        StudioLayout wideClosed = layout(960, 540, false);
        assertTrue(wideClosed.drawerCollapsed);
        assertTrue(wideClosed.waveform.w > wide.waveform.w, "closing the drawer gives the width to the waveform");

        StudioLayout narrow = layout(640, 360, true);
        assertFalse(narrow.drawerCollapsed);
        assertTrue(narrow.drawerOverlay, "below the docking width an open drawer floats");
        StudioLayout narrowClosed = layout(640, 360, false);
        assertEquals(narrowClosed.waveform.w, narrow.waveform.w, "a floating drawer must not squeeze the waveform");

        assertFalse(layout(StudioLayout.DOCK_MIN_W, 400, true).drawerOverlay);
        assertTrue(layout(StudioLayout.DOCK_MIN_W - 1, 400, true).drawerOverlay);
    }

    @Test
    void centreColumnIsWaveformOverInspector() {
        for (int[] s : SIZES) {
            StudioLayout l = layout(s[0], s[1], false);
            assertEquals(l.waveform.x, l.inspector.x);
            assertEquals(l.waveform.w, l.inspector.w);
            assertEquals(l.waveform.bottom() + 4, l.inspector.y);
            assertEquals(l.browser.bottom(), l.inspector.bottom(), "columns end on the same line");
            assertEquals(l.browser.y, l.waveform.y, "columns start on the same line");
            assertEquals(l.browser.right() + 4, l.waveform.x);
        }
    }

    @Test
    void everyEdgeSitsOnTheFourPixelGridAtTheDesignSize() {
        StudioLayout l = layout(640, 360, false);
        for (Rect r : new Rect[] {l.browser, l.waveform, l.inspector, l.drawer}) {
            assertEquals(0, r.x % 4, "x of " + r);
            assertEquals(0, r.y % 4, "y of " + r);
            assertEquals(0, r.right() % 4, "right of " + r);
            assertEquals(0, r.bottom() % 4, "bottom of " + r);
        }
    }

    @Test
    void absurdlySmallSizesDoNotProduceNegativeRects() {
        StudioLayout l = layout(10, 10, true);
        for (Rect r : new Rect[] {l.header, l.title, l.masterVolume, l.close, l.browser, l.waveform, l.inspector,
                l.drawer}) {
            assertTrue(r.w >= 0 && r.h >= 0, "negative size " + r);
        }
    }

    @Test
    void rectHelpers() {
        Rect a = new Rect();
        a.set(10, 20, 30, 40);
        assertEquals(40, a.right());
        assertEquals(60, a.bottom());
        assertTrue(a.contains(10, 20) && a.contains(39.9, 59.9));
        assertFalse(a.contains(40, 20) || a.contains(10, 60) || a.contains(9.9, 30));
        Rect b = new Rect();
        b.set(40, 20, 5, 5);
        assertFalse(a.intersects(b), "touching edges do not intersect");
        b.set(39, 59, 5, 5);
        assertTrue(a.intersects(b));
        a.set(0, 0, -5, -5);
        assertEquals(0, a.w);
        assertEquals(0, a.h);
    }
}
