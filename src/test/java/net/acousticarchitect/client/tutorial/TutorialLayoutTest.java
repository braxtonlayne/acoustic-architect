package net.acousticarchitect.client.tutorial;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TutorialLayoutTest {
    /** GUI-scaled sizes real windows produce, down to GUI scale 4 on 1708×960 (427×240) and the game's floor. */
    private static final int[][] SIZES = {{320, 240}, {427, 240}, {480, 270}, {599, 400}, {640, 319}, {600, 320},
            {640, 360}, {683, 384}, {854, 480}, {960, 540}, {1280, 720}, {1920, 1080}, {640, 480}, {400, 600}};
    private static final int CTRL = 16;

    /** Widths the English texts come to with the game's font, near enough. */
    private static TutorialLayout.Sizes sizes(boolean fromStudio) {
        TutorialLayout.Sizes s = new TutorialLayout.Sizes();
        s.brand = 98;
        s.word = 40;
        s.sounds = 70;
        s.returnTo = fromStudio ? 96 : 0;
        s.chapters = 66;
        s.back = 46;
        s.next = fromStudio ? 96 : 88;
        return s;
    }

    private static TutorialLayout layout(int w, int h, boolean fromStudio) {
        TutorialLayout l = new TutorialLayout();
        l.compute(w, h, sizes(fromStudio));
        return l;
    }

    @Test
    void theWideLayoutIsWhatItAlwaysWas() {
        TutorialLayout l = layout(640, 360, false);
        assertFalse(l.compact);
        assertEquals(24, l.headerH);
        assertEquals(4, l.listX);
        assertEquals(28, l.listY);
        assertEquals(160, l.listW);
        assertEquals(328, l.listH);
        assertEquals(168, l.mainX);
        assertEquals(468, l.mainW);
        assertEquals(3, l.textLines);
        assertEquals(60, l.barH);
        assertEquals(264, l.viewH);
        assertEquals(296, l.barY);
        assertEquals(169, l.sceneX);
        assertEquals(45, l.sceneY);
        assertEquals(466, l.sceneW);
        assertEquals(246, l.sceneH);
        assertEquals(620, l.closeX);
        assertEquals(546, l.soundsX);
        assertEquals(0, l.chaptersW, "no Chapters button: the list is always there");
        assertEquals(0, l.returnW);
        assertTrue(l.brandVisible && l.wordVisible);
        assertEquals(173, l.backX);
        assertEquals(336, l.navY);
        assertEquals(168 + 468 - 5 - 88, l.nextX);
        l.placeDots(8);
        assertTrue(l.dotsVisible);
        assertEquals(168 + (468 - TutorialLayout.dotsWidth(8)) / 2, l.dotsX, "dots stay centred under the scene");
        assertEquals(341, l.dotsY);

        TutorialLayout big = layout(1280, 720, true);
        assertFalse(big.compact);
        assertEquals(172, big.listW);
        assertEquals(96, big.returnW);
        assertFalse(big.returnIconOnly);
        assertEquals(big.soundsX - 4 - 96, big.returnX);
    }

    @Test
    void smallScreensAreCompact() {
        assertTrue(layout(480, 270, false).compact);
        assertTrue(layout(427, 240, false).compact);
        assertTrue(layout(599, 400, false).compact);
        assertTrue(layout(640, 319, false).compact);
        assertFalse(layout(600, 320, false).compact);
        for (int[] size : new int[][] {{480, 270}, {427, 240}}) {
            TutorialLayout l = layout(size[0], size[1], true);
            assertEquals(4, l.mainX, "the scene and caption take the whole width");
            assertEquals(size[0] - 8, l.mainW);
            assertTrue(l.chaptersW > 0, "the chapter list is behind a button");
            assertTrue(l.sceneH >= TutorialLayout.MIN_SCENE_H, "scene " + l.sceneH + " high at " + size[1]);
            assertTrue(l.sceneW >= 400);
            assertTrue(l.returnW > 0 && !l.returnIconOnly, "Back to Studio keeps its words at " + size[0]);
            assertTrue(l.brandVisible);
        }
    }

    @Test
    void nothingOverlapsOrLeavesTheScreenAtAnySize() {
        for (int[] size : SIZES) {
            for (boolean fromStudio : new boolean[] {false, true}) {
                int w = size[0], h = size[1];
                TutorialLayout l = layout(w, h, fromStudio);
                String at = " at " + w + "x" + h + (fromStudio ? " from the Studio" : "");

                // Header, left to right: brand, word, [Chapters], [Back to Studio], Sounds, close.
                int x = 20;
                if (l.brandVisible) {
                    x += sizes(fromStudio).brand;
                }
                if (l.wordVisible) {
                    x += 5 + sizes(fromStudio).word;
                }
                if (l.chaptersW > 0) {
                    assertTrue(l.chaptersX >= x, "Chapters over the brand" + at);
                    x = l.chaptersX + l.chaptersW;
                }
                if (l.returnW > 0) {
                    assertTrue(l.returnX >= x, "Back to Studio over what is left of it" + at);
                    x = l.returnX + l.returnW;
                }
                assertTrue(l.soundsX >= x, "Sounds over what is left of it" + at);
                assertTrue(l.soundsX + l.soundsW <= l.closeX, "Sounds over close" + at);
                assertTrue(l.closeX + CTRL <= w, "close off screen" + at);
                assertTrue(l.controlY >= 0 && l.controlY + CTRL <= l.headerH, "header controls outside the header" + at);

                // Body: header, scene panel, caption bar, top to bottom, all on screen.
                assertTrue(l.viewY >= l.headerH, "scene under the header" + at);
                assertTrue(l.viewH > 0 && l.sceneH >= 60 && l.sceneW >= 200, "scene too small" + at + ": " + l.sceneW
                        + "x" + l.sceneH);
                assertTrue(l.sceneY >= l.viewY && l.sceneY + l.sceneH <= l.viewY + l.viewH, "scene outside its panel" + at);
                assertTrue(l.barY >= l.viewY + l.viewH, "caption over the scene" + at);
                assertTrue(l.barY + l.barH <= h, "caption bar off screen" + at);
                assertTrue(l.mainX >= 0 && l.mainX + l.mainW <= w, "main column off screen" + at);
                assertTrue(l.textLines >= 2 && l.textLines <= 4);
                int captionBottom = l.barY + 6 + l.textLines * TutorialLayout.LINE_H;
                assertTrue(captionBottom <= l.navY, "caption lines over the buttons" + at);
                assertTrue(l.navY + CTRL <= l.barY + l.barH, "buttons outside the bar" + at);

                // The list: beside the main column when wide; a drawer over the scene only when compact.
                assertTrue(l.listX >= 0 && l.listY >= l.headerH && l.listY + l.listH <= h, "list off screen" + at);
                assertTrue(l.listH >= 90, "list too short to use" + at);
                if (l.compact) {
                    assertTrue(l.listY + l.listH <= l.barY, "the drawer must leave the caption and buttons alone" + at);
                    assertTrue(l.listX + l.listW < l.mainX + l.mainW, "the drawer hides the whole scene" + at);
                    assertTrue(l.overList(l.listX + 5, l.listY + 5) && !l.overList(l.listX + l.listW + 1, l.listY + 5));
                    assertTrue(l.overChaptersButton(l.chaptersX + 1, l.controlY + 1));
                } else {
                    assertTrue(l.listX + l.listW <= l.mainX, "list over the main column" + at);
                    assertFalse(l.overChaptersButton(l.chaptersX + 1, l.controlY + 1));
                }

                // Button row: Back, Replay, dots, Next never touch, for every chapter length the format allows.
                int replayEnd = l.replayX + CTRL;
                assertTrue(l.backX >= l.mainX && l.backX + l.backW <= l.replayX, "Back over Replay" + at);
                assertTrue(replayEnd < l.nextX, "Replay over Next" + at);
                assertTrue(l.nextX + l.nextW <= l.mainX + l.mainW, "Next off the bar" + at);
                for (int steps = 1; steps <= 12; steps++) {
                    l.placeDots(steps);
                    if (l.dotsVisible) {
                        assertTrue(l.dotsX > replayEnd, steps + " dots over Replay" + at);
                        assertTrue(l.dotsX + TutorialLayout.dotsWidth(steps) < l.nextX, steps + " dots over Next" + at);
                    }
                }
                l.placeDots(3);
                assertTrue(l.dotsVisible, "a short chapter's dots always fit" + at);
            }
        }
    }

    @Test
    void dotsGiveWayToTheButtons() {
        TutorialLayout.Sizes s = sizes(true);
        s.next = 150; // a long translation of "Next chapter"
        TutorialLayout l = new TutorialLayout();
        l.compute(320, 240, s);
        l.placeDots(12);
        assertFalse(l.dotsVisible, "12 dots cannot fit beside a 150 px button at 320 wide");
        l.placeDots(4);
        assertTrue(l.dotsVisible);
        assertTrue(l.dotsX > l.replayX + CTRL && l.dotsX + TutorialLayout.dotsWidth(4) < l.nextX);
        int centred = l.mainX + (l.mainW - TutorialLayout.dotsWidth(4)) / 2;
        assertTrue(l.dotsX <= centred, "moved aside toward the free gap instead of sitting under the button");
    }

    @Test
    void theHeaderDropsItsWordsBeforeControlsTouch() {
        TutorialLayout l = layout(320, 240, true);
        // 320 wide cannot hold brand + Chapters + Back to Studio + Sounds + close.
        assertFalse(l.brandVisible);
        assertEquals(20, l.chaptersX);
        assertTrue(l.returnW > 0, "the way back is never dropped");
        assertTrue(l.chaptersX + l.chaptersW <= l.returnX);

        TutorialLayout.Sizes wide = sizes(true);
        wide.returnTo = 190; // a long translation
        TutorialLayout tight = new TutorialLayout();
        tight.compute(320, 240, wide);
        assertTrue(tight.returnIconOnly, "falls back to its icon");
        assertEquals(CTRL, tight.returnW);
        assertTrue(tight.chaptersX + tight.chaptersW <= tight.returnX);
    }

    @Test
    void aShortSceneKeepsItsCaptionReadable() {
        TutorialLayout l = layout(427, 240, false);
        assertEquals(4, l.textLines, "a narrow bar gets the fourth line");
        assertEquals(3, layout(480, 270, false).textLines);
        // Too short for four lines and a usable scene: lines give way first, the caption scrolls instead.
        TutorialLayout squat = layout(427, 200, false);
        assertTrue(squat.textLines < 4 && squat.textLines >= 2);
    }

    @Test
    void captionScrollStaysInRange() {
        assertEquals(0, TutorialLayout.maxCaptionScroll(3, 3));
        assertEquals(0, TutorialLayout.maxCaptionScroll(1, 4));
        assertEquals(2, TutorialLayout.maxCaptionScroll(6, 4));
        assertEquals(0, TutorialLayout.clampCaptionScroll(-1, 6, 4));
        assertEquals(1, TutorialLayout.clampCaptionScroll(1, 6, 4));
        assertEquals(2, TutorialLayout.clampCaptionScroll(9, 6, 4));
        assertEquals(0, TutorialLayout.clampCaptionScroll(2, 3, 4), "a caption that fits never scrolls");
    }

    @Test
    void theStudioMockShowsTheRowsAroundItsPointerWhenTheSceneIsShort() {
        // A tall scene shows every row.
        assertEquals(7, TutorialLayout.mockVisibleRows(7, 246));
        assertEquals(0, TutorialLayout.mockFirstRow(7, 7, 5));
        // The scene of a 427x240 window.
        int sceneH = layout(427, 240, false).sceneH;
        for (int rows = 1; rows <= 7; rows++) {
            int visible = TutorialLayout.mockVisibleRows(rows, sceneH);
            assertTrue(visible >= 1 && visible <= rows);
            assertTrue(TutorialLayout.mockHeight(visible, visible < rows) <= sceneH - 2 * TutorialLayout.MOCK_INSET,
                    rows + " rows: the panel is clipped by a scene " + sceneH + " high");
            for (int pointer = -1; pointer < rows; pointer++) {
                int first = TutorialLayout.mockFirstRow(rows, visible, pointer);
                assertTrue(first >= 0 && first + visible <= rows);
                if (pointer >= 0) {
                    assertTrue(pointer >= first && pointer < first + visible, "the pointed row " + pointer
                            + " of " + rows + " is not shown");
                }
            }
        }
        assertEquals(4, TutorialLayout.mockVisibleRows(7, 120));
        assertEquals(0, TutorialLayout.mockFirstRow(7, 4, 0));
        assertEquals(2, TutorialLayout.mockFirstRow(7, 4, 3));
        assertEquals(3, TutorialLayout.mockFirstRow(7, 4, 6));
        assertEquals(0, TutorialLayout.mockFirstRow(7, 4, -1), "no pointer: from the top");
        assertEquals(1, TutorialLayout.mockVisibleRows(3, 20), "never fewer than one row");
    }
}
