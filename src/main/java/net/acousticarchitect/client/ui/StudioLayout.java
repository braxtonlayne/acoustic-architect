package net.acousticarchitect.client.ui;

/**
 * Where the Studio's parts go for a given screen size (in GUI-scaled pixels). Pure arithmetic, no Minecraft
 * classes: the screen calls {@link #compute} from {@code init()} and positions widgets from the rectangles.
 *
 * <pre>
 * +--------------------------------------------------------------+
 * | header: title           [undo][redo] [?] [master volume] [x] |
 * +-----------+--------------------------------------+-----------+
 * |           |  waveform clipper                    |           |
 * |  source   |                                      |  diag-    |
 * |  browser  +--------------------------------------+  nostics  |
 * |           |  trigger and zone inspector          |  drawer   |
 * +-----------+--------------------------------------+-----------+
 * </pre>
 *
 * The diagnostics drawer is docked on the right when the screen is at least {@link #DOCK_MIN_W} wide. Narrower
 * than that it collapses to a 16-px rail; opening it then lays it over the right edge of the centre column
 * instead of squeezing the waveform ({@link #drawerOverlay}). The layout is designed for 640×360 and up, and
 * still holds together down to 480×270 (GUI scale 4 on a 1080p monitor) by tightening the header and browser.
 */
public final class StudioLayout {
    public static final int DOCK_MIN_W = 760;
    public static final int RAIL_W = 16;
    private static final int MARGIN = 4, GAP = 4;

    /** A mutable rectangle. */
    public static final class Rect {
        public int x, y, w, h;

        void set(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = Math.max(0, w);
            this.h = Math.max(0, h);
        }

        public int right() {
            return x + w;
        }

        public int bottom() {
            return y + h;
        }

        public boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        public boolean intersects(Rect o) {
            return x < o.right() && o.x < right() && y < o.bottom() && o.y < bottom();
        }

        @Override
        public String toString() {
            return "[" + x + "," + y + " " + w + "x" + h + "]";
        }
    }

    /** The bar across the top. */
    public final Rect header = new Rect();
    /** Where the title text may go, inside the header. */
    public final Rect title = new Rect();
    /** The master volume slider, top right. */
    public final Rect masterVolume = new Rect();
    /** The close button, far top right. */
    public final Rect close = new Rect();
    /** The button that opens the tutorial, left of the master volume. */
    public final Rect tutorial = new Rect();
    /** The Undo and Redo buttons, side by side left of the tutorial button. */
    public final Rect undo = new Rect(), redo = new Rect();
    public final Rect browser = new Rect();
    public final Rect waveform = new Rect();
    public final Rect inspector = new Rect();
    /** The drawer panel when open, or its rail when collapsed. */
    public final Rect drawer = new Rect();

    /** True when the drawer is shown as its narrow rail. */
    public boolean drawerCollapsed;
    /** True when the open drawer floats over the centre column (narrow screens) rather than being docked. */
    public boolean drawerOverlay;
    /** True on small screens: the header is shorter and panels use tighter insets. */
    public boolean compact;

    /**
     * @param drawerOpen whether the player wants the drawer open. On a wide screen it starts open; the screen
     *                   decides that default and passes the current wish here.
     */
    public void compute(int screenW, int screenH, boolean drawerOpen) {
        int w = Math.max(320, screenW), h = Math.max(200, screenH);
        compact = w < 600 || h < 320;
        int headerH = compact ? 20 : AATheme.HEADER_H;
        header.set(0, 0, w, headerH);
        int cy = (headerH - AATheme.CTRL_H) / 2;
        close.set(w - MARGIN - AATheme.CTRL_H, cy, AATheme.CTRL_H, AATheme.CTRL_H);
        int volW = clamp(w / 5, 96, 152);
        masterVolume.set(close.x - GAP - volW, cy, volW, AATheme.CTRL_H);
        tutorial.set(masterVolume.x - GAP - AATheme.CTRL_H, cy, AATheme.CTRL_H, AATheme.CTRL_H);
        redo.set(tutorial.x - GAP - AATheme.CTRL_H, cy, AATheme.CTRL_H, AATheme.CTRL_H);
        undo.set(redo.x - AATheme.CTRL_H, cy, AATheme.CTRL_H, AATheme.CTRL_H);
        title.set(MARGIN + 2, 0, undo.x - GAP * 2 - (MARGIN + 2), headerH);

        int top = headerH + GAP, bottom = h - MARGIN;
        int bodyH = bottom - top;
        int browserW = clamp(Math.round(w * 0.25f), compact ? 120 : 136, 212);
        browser.set(MARGIN, top, browserW, bodyH);

        boolean wide = w >= DOCK_MIN_W;
        int centerRight;
        if (wide && drawerOpen) {
            int drawerW = clamp(Math.round(w * 0.21f), 148, 196);
            drawer.set(w - MARGIN - drawerW, top, drawerW, bodyH);
            drawerCollapsed = false;
            drawerOverlay = false;
            centerRight = drawer.x - GAP;
        } else {
            int railX = w - MARGIN - RAIL_W;
            centerRight = railX - GAP;
            if (drawerOpen) {
                int drawerW = Math.min(172, w - browser.right() - GAP * 2);
                drawer.set(w - MARGIN - drawerW, top, drawerW, bodyH);
                drawerCollapsed = false;
                drawerOverlay = true;
            } else {
                drawer.set(railX, top, RAIL_W, bodyH);
                drawerCollapsed = true;
                drawerOverlay = false;
            }
        }

        int centerX = browser.right() + GAP;
        int centerW = centerRight - centerX;
        int minInspector = compact ? 88 : 112;
        int waveH = clamp(Math.round(bodyH * 0.5f), 96, 280);
        waveH = Math.max(72, Math.min(waveH, bodyH - GAP - minInspector));
        waveform.set(centerX, top, centerW, waveH);
        inspector.set(centerX, waveform.bottom() + GAP, centerW, bottom - (waveform.bottom() + GAP));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
