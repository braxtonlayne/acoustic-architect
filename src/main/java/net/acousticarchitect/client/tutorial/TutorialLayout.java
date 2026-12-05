package net.acousticarchitect.client.tutorial;

import net.acousticarchitect.client.ui.AATheme;

/**
 * Where the tutorial screen's parts go for a given screen size (in GUI-scaled pixels). Pure arithmetic, so it is
 * unit-tested at every size a real window produces; the screen calls {@link #compute} from {@code init()}.
 *
 * <pre>
 * wide (600×320 and up)                          compact (smaller than that)
 * +------------------------------------------+   +------------------------------------+
 * | brand Tutorial      [back] [sounds] [x]  |   | brand [Chapters] [back][sounds][x] |
 * +----------+-------------------------------+   +------------------------------------+
 * | chapters | title              step 3 of 8|   | title                  step 3 of 8 |
 * |          |           scene               |   |              scene                 |
 * |          +-------------------------------+   +------------------------------------+
 * |          | caption                       |   | caption                            |
 * | progress | [Back][R]   . . ___ .   [Next]|   | [Back][R]     . . ___ .     [Next] |
 * +----------+-------------------------------+   +------------------------------------+
 * </pre>
 *
 * In the compact layout the chapter list is a drawer: the header's Chapters button drops it over the left of the
 * scene, so the scene and the caption get the whole width. A caption longer than its lines scrolls, the step dots
 * move aside or give way to the buttons, and the header drops its words before any two controls touch.
 */
public final class TutorialLayout {
    public static final int MARGIN = 4, GAP = 4;
    /** Below either of these the layout is compact. 640×360 and up is the wide layout. */
    public static final int COMPACT_BELOW_W = 600, COMPACT_BELOW_H = 320;
    public static final int DOT = 6, DOT_GAP = 4, DOT_WIDE = 14;
    /** Height of one caption line. */
    public static final int LINE_H = 10;
    /** The scene is never squeezed below this height by caption lines. */
    public static final int MIN_SCENE_H = 96;
    /** Where the header's text starts, after the note icon. */
    private static final int HEADER_TEXT_X = 20;

    /** Widths of the texts and buttons the layout arranges, measured by the screen with its font. */
    public static final class Sizes {
        /** The brand and the word "Tutorial" after it, in the header. */
        public int brand, word;
        /** The Sounds switch. */
        public int sounds;
        /** The "Back to Studio" button with its label; 0 when the tutorial has no screen to go back to. */
        public int returnTo;
        /** The Chapters button (compact layout only). */
        public int chapters;
        /** The step Back button and the widest Next button. */
        public int back, next;
    }

    public boolean compact;
    public int headerH, controlY;

    // Header, left to right.
    public boolean brandVisible, wordVisible;
    /** The Chapters button; its width is 0 in the wide layout, where the list is always there. */
    public int chaptersX, chaptersW;
    /** The "Back to Studio" button; width 0 when there is none, {@link AATheme#CTRL_H} when only its icon fits. */
    public int returnX, returnW;
    public boolean returnIconOnly;
    public int soundsX, soundsW, closeX;

    /** The chapter list: a column in the wide layout, the drawer's place in the compact one. */
    public int listX, listY, listW, listH;
    public int mainX, mainW, viewY, viewH, barY, barH, textLines;
    public int sceneX, sceneY, sceneW, sceneH;

    // The caption bar's button row.
    public int navY, backX, backW, replayX, nextX, nextW;
    public int dotsX, dotsY;
    public boolean dotsVisible;

    public void compute(int width, int height, Sizes s) {
        compact = width < COMPACT_BELOW_W || height < COMPACT_BELOW_H;
        headerH = compact ? 20 : AATheme.HEADER_H;
        controlY = (headerH - AATheme.CTRL_H) / 2;

        // Header: the controls keep their place on the right; the words on the left give way to them.
        closeX = width - MARGIN - AATheme.CTRL_H;
        soundsW = s.sounds;
        soundsX = closeX - GAP - soundsW;
        returnIconOnly = false;
        returnW = Math.max(0, s.returnTo);
        returnX = soundsX - (returnW > 0 ? GAP + returnW : 0);
        chaptersW = compact ? s.chapters : 0;
        int needed = chaptersW > 0 ? chaptersW + GAP : 0;
        if (returnW > AATheme.CTRL_H && HEADER_TEXT_X + needed > returnX) {
            returnIconOnly = true;
            returnW = AATheme.CTRL_H;
            returnX = soundsX - GAP - returnW;
        }
        int brandEnd = HEADER_TEXT_X + s.brand + 6;
        brandVisible = brandEnd + needed <= returnX;
        wordVisible = !compact && brandVisible && HEADER_TEXT_X + s.brand + 5 + s.word + GAP <= returnX;
        chaptersX = brandVisible ? brandEnd : HEADER_TEXT_X;

        listX = MARGIN;
        listY = headerH + GAP;
        if (compact) {
            listW = Math.max(120, Math.min(172, width * 2 / 5));
            mainX = MARGIN;
        } else {
            listW = Math.max(104, Math.min(172, width / 4));
            mainX = listX + listW + GAP;
        }
        mainW = width - mainX - MARGIN;
        viewY = listY;
        textLines = mainW < 430 ? 4 : 3;
        place(height);
        while (compact && textLines > 2 && sceneH < MIN_SCENE_H) {
            textLines--;
            place(height);
        }
        // The drawer covers the scene and leaves the caption and its buttons alone.
        listH = compact ? viewH : height - listY - MARGIN;

        navY = barY + barH - AATheme.PAD - AATheme.CTRL_H;
        backW = s.back;
        backX = mainX + AATheme.PAD + 1;
        replayX = backX + backW + GAP;
        nextW = s.next;
        nextX = mainX + mainW - AATheme.PAD - 1 - nextW;
        dotsY = navY + (AATheme.CTRL_H - DOT) / 2;
        placeDots(1);
    }

    private void place(int height) {
        barH = AATheme.PAD + 2 + textLines * LINE_H + AATheme.PAD + AATheme.CTRL_H + AATheme.PAD;
        viewH = height - viewY - MARGIN - barH - GAP;
        barY = viewY + viewH + GAP;
        sceneX = mainX + 1;
        sceneY = viewY + AATheme.TAB_H + 1;
        sceneW = mainW - 2;
        sceneH = viewH - AATheme.TAB_H - 2;
    }

    /** Width of the row of step dots for a chapter of {@code steps} steps. */
    public static int dotsWidth(int steps) {
        return Math.max(0, steps - 1) * (DOT + DOT_GAP) + DOT_WIDE;
    }

    /**
     * Places the step dots for a chapter of {@code steps} steps: centred under the scene when that clears the
     * buttons, otherwise centred in the gap between Replay and Next, and hidden when even the gap is too small (the
     * "Step 3 of 8" label above the scene still says where the reader is).
     */
    public void placeDots(int steps) {
        int w = dotsWidth(steps);
        int left = replayX + AATheme.CTRL_H + GAP + 2, right = nextX - GAP - 2;
        int centred = mainX + (mainW - w) / 2;
        if (centred >= left && centred + w <= right) {
            dotsX = centred;
            dotsVisible = true;
        } else if (w <= right - left) {
            dotsX = left + (right - left - w) / 2;
            dotsVisible = true;
        } else {
            dotsX = left;
            dotsVisible = false;
        }
    }

    /** True when a point is over the chapter list's panel (the drawer, in the compact layout). */
    public boolean overList(double x, double y) {
        return x >= listX && x < listX + listW && y >= listY && y < listY + listH;
    }

    public boolean overChaptersButton(double x, double y) {
        return chaptersW > 0 && x >= chaptersX && x < chaptersX + chaptersW && y >= controlY
                && y < controlY + AATheme.CTRL_H;
    }

    /** True when a point is over the caption's text lines. */
    public boolean overCaption(double x, double y) {
        return x >= mainX && x < mainX + mainW && y >= barY && y < navY;
    }

    // ---- caption scrolling ------------------------------------------------------------------------------------------

    /** The furthest a caption of {@code lines} lines can scroll when {@code visible} of them show. */
    public static int maxCaptionScroll(int lines, int visible) {
        return Math.max(0, lines - Math.max(1, visible));
    }

    public static int clampCaptionScroll(int scroll, int lines, int visible) {
        return Math.max(0, Math.min(scroll, maxCaptionScroll(lines, visible)));
    }

    // ---- the Studio mock in a short scene ---------------------------------------------------------------------------

    /** Height of the mock's header, the padding around its rows, and the strip that says rows are cut off below. */
    public static final int MOCK_HEADER_H = AATheme.TAB_H + 1, MOCK_ROW_PITCH = AATheme.CTRL_H + 2, MOCK_MORE_H = 8;
    /** Space kept between the mock and the top and bottom of the scene. */
    public static final int MOCK_INSET = 6;

    /** Height of a mock panel that shows {@code visible} rows; {@code cut} when some rows do not fit. */
    public static int mockHeight(int visible, boolean cut) {
        return MOCK_HEADER_H + AATheme.PAD + visible * MOCK_ROW_PITCH + AATheme.PAD + (cut ? MOCK_MORE_H : 0);
    }

    /** How many of a mock's {@code rows} rows fit in a scene {@code sceneH} high: all of them, or at least one. */
    public static int mockVisibleRows(int rows, int sceneH) {
        int room = sceneH - 2 * MOCK_INSET;
        if (mockHeight(rows, false) <= room) {
            return rows;
        }
        int fit = (room - mockHeight(0, true)) / MOCK_ROW_PITCH;
        return Math.max(1, Math.min(rows - 1, fit));
    }

    /**
     * The first row shown when only {@code visible} of {@code rows} fit: the window is centred on the row the mock
     * points at ({@code pointer}, -1 for none), because that row is what the step is about.
     */
    public static int mockFirstRow(int rows, int visible, int pointer) {
        if (visible >= rows || pointer < 0) {
            return 0;
        }
        return Math.max(0, Math.min(rows - visible, pointer - (visible - 1) / 2));
    }
}
