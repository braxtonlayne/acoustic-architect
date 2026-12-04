package net.acousticarchitect.client.ui;

/** Scrolling arithmetic shared by the list and the scroll pane. Pure, so it is unit-tested. All units are pixels. */
public final class ScrollMath {
    private ScrollMath() {}

    /** The furthest the content can scroll: zero when it fits in the view. */
    public static int maxScroll(int contentLength, int viewLength) {
        return Math.max(0, contentLength - viewLength);
    }

    public static double clamp(double scroll, int contentLength, int viewLength) {
        return Math.max(0.0, Math.min(scroll, maxScroll(contentLength, viewLength)));
    }

    /** Length of the scrollbar thumb: proportional to how much of the content is visible, never under {@code min}. */
    public static int thumbLength(int contentLength, int viewLength, int trackLength, int min) {
        if (contentLength <= viewLength || contentLength <= 0) {
            return trackLength;
        }
        long len = (long) trackLength * viewLength / contentLength;
        return (int) Math.max(Math.min(min, trackLength), Math.min(trackLength, len));
    }

    /** Offset of the thumb from the start of its track for a scroll position. */
    public static int thumbOffset(double scroll, int contentLength, int viewLength, int trackLength, int thumbLength) {
        int max = maxScroll(contentLength, viewLength);
        if (max == 0) {
            return 0;
        }
        return (int) Math.round(clamp(scroll, contentLength, viewLength) / max * (trackLength - thumbLength));
    }

    /** The scroll position that puts the thumb at an offset: the inverse of {@link #thumbOffset}. */
    public static double scrollForThumb(int thumbOffset, int contentLength, int viewLength, int trackLength,
                                        int thumbLength) {
        int travel = trackLength - thumbLength;
        if (travel <= 0) {
            return 0.0;
        }
        double t = Math.max(0.0, Math.min(1.0, thumbOffset / (double) travel));
        return t * maxScroll(contentLength, viewLength);
    }

    /** Index of the first row that is at least partly visible. */
    public static int firstVisibleRow(double scroll, int rowHeight) {
        return Math.max(0, (int) Math.floor(scroll / rowHeight));
    }

    /** Index one past the last row that is at least partly visible, capped at {@code rowCount}. */
    public static int endVisibleRow(double scroll, int rowHeight, int viewLength, int rowCount) {
        int end = (int) Math.ceil((scroll + viewLength) / rowHeight);
        return Math.max(0, Math.min(rowCount, end));
    }

    /** The nearest scroll position to {@code scroll} at which the span {@code [start, start + length)} is in view. */
    public static double scrollToReveal(double scroll, int start, int length, int viewLength) {
        if (start < scroll) {
            return start;
        }
        if (start + length > scroll + viewLength) {
            return Math.max(0, start + length - viewLength);
        }
        return scroll;
    }

    /** Row under a y position inside the list body, or -1 when it is past the last row. */
    public static int rowAt(double scroll, int rowHeight, double yInView, int rowCount) {
        if (yInView < 0) {
            return -1;
        }
        int row = (int) Math.floor((scroll + yInView) / rowHeight);
        return row >= 0 && row < rowCount ? row : -1;
    }

    /**
     * One frame of easing a displayed value toward its target: frame-rate independent, and it lands exactly once
     * it is within half a pixel.
     */
    public static double ease(double current, double target, double seconds) {
        double d = target - current;
        if (Math.abs(d) < 0.5) {
            return target;
        }
        return current + d * (1.0 - Math.exp(-seconds * 22.0));
    }
}
