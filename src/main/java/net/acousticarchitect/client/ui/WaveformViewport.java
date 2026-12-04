package net.acousticarchitect.client.ui;

/**
 * The arithmetic of the waveform view: which frames are on screen, where a frame lands in pixels, how zoom and
 * pan are limited, which handle the cursor is on, where ruler ticks go, and when new peaks are worth asking for.
 * No Minecraft classes and no allocation, so all of it is unit-tested, including for garbage.
 *
 * <p>The view is {@link #viewStart()} (the frame at the left edge, fractional) and {@link #framesPerPixel()}.
 * Zoom is limited between "the whole file fills the width" and "about 4 ms fills the width"; the view never
 * shows anything before frame 0 or after the last frame.
 */
public final class WaveformViewport {
    public static final int HANDLE_NONE = 0, HANDLE_START = 1, HANDLE_LOOP = 2, HANDLE_END = 3;

    private static final long[] TICK_STEPS_MS = {1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000,
            15000, 30000, 60000, 120000, 300000, 600000, 1800000, 3600000};

    private long totalFrames = 1;
    private int widthPx = 1;
    private int sampleRate = 44100;
    private double viewStart;
    private double framesPerPixel = 1;
    private boolean fitted;

    // ---- setup ------------------------------------------------------------------------------------------------

    /**
     * Tells the viewport the file length, sample rate and the pixel width of the waveform. The first call (and
     * any call that changes the file length) fits the whole file; otherwise the current view is kept and clamped.
     */
    public void configure(long totalFrames, int sampleRate, int widthPx) {
        long total = Math.max(1L, totalFrames);
        int width = Math.max(1, widthPx);
        boolean newFile = total != this.totalFrames;
        boolean wasFit = fitted && framesPerPixel >= fitFramesPerPixel() * 0.999;
        this.totalFrames = total;
        this.sampleRate = Math.max(1, sampleRate);
        this.widthPx = width;
        if (!fitted || newFile || wasFit) {
            fit();
        } else {
            clamp();
        }
    }

    /** Zooms all the way out: the whole file across the width. */
    public void fit() {
        framesPerPixel = fitFramesPerPixel();
        viewStart = 0;
        fitted = true;
    }

    public long totalFrames() {
        return totalFrames;
    }

    public int widthPx() {
        return widthPx;
    }

    public double viewStart() {
        return viewStart;
    }

    public double framesPerPixel() {
        return framesPerPixel;
    }

    /** One past the last visible frame (fractional). */
    public double viewEnd() {
        return viewStart + framesPerPixel * widthPx;
    }

    /** Frames per pixel at which the whole file exactly fills the width: the most zoomed-out the view goes. */
    public double fitFramesPerPixel() {
        return (double) totalFrames / widthPx;
    }

    /** The most zoomed-in the view goes: about 4 ms (never under 64 frames) across the width. */
    public double minFramesPerPixel() {
        double minVisible = Math.max(64.0, sampleRate * 0.004);
        return Math.min(fitFramesPerPixel(), minVisible / widthPx);
    }

    /** True when the whole file is in view. */
    public boolean isFit() {
        return framesPerPixel >= fitFramesPerPixel() * 0.999;
    }

    // ---- mapping ----------------------------------------------------------------------------------------------

    /** Pixel offset from the left edge of the waveform for a frame (may be negative or beyond the width). */
    public double frameToPx(double frame) {
        return (frame - viewStart) / framesPerPixel;
    }

    /** Frame (fractional) under a pixel offset from the left edge. */
    public double pxToFrame(double px) {
        return viewStart + px * framesPerPixel;
    }

    /** Nearest whole frame under a pixel offset, limited to the file. */
    public long pxToFrameClamped(double px) {
        long f = Math.round(pxToFrame(px));
        return Math.max(0L, Math.min(totalFrames, f));
    }

    // ---- zoom and pan -----------------------------------------------------------------------------------------

    /**
     * Zooms by {@code factor} (below 1 zooms in) keeping the frame under {@code anchorPx} where it is, as far as
     * the limits allow.
     */
    public void zoomAt(double anchorPx, double factor) {
        if (!(factor > 0)) {
            return;
        }
        double anchorFrame = pxToFrame(anchorPx);
        framesPerPixel = Math.max(minFramesPerPixel(), Math.min(fitFramesPerPixel(), framesPerPixel * factor));
        viewStart = anchorFrame - anchorPx * framesPerPixel;
        clamp();
    }

    /** Moves the view right by {@code px} pixels' worth of frames (negative moves left). */
    public void panPixels(double px) {
        viewStart += px * framesPerPixel;
        clamp();
    }

    /** Puts {@code frame} under the pixel offset {@code px}: dragging the waveform with the cursor. */
    public void panToAnchor(double frame, double px) {
        viewStart = frame - px * framesPerPixel;
        clamp();
    }

    /** Centres the view on a frame, as far as the limits allow. */
    public void centerOn(double frame) {
        viewStart = frame - framesPerPixel * widthPx * 0.5;
        clamp();
    }

    /** Shows the frames {@code [from, to)} across the width, as far as the zoom limits allow. */
    public void showRange(double from, double to) {
        if (to > from) {
            framesPerPixel = (to - from) / widthPx;
            clamp();
            viewStart = (from + to) * 0.5 - framesPerPixel * widthPx * 0.5;
            clamp();
        }
    }

    private void clamp() {
        double fit = fitFramesPerPixel();
        framesPerPixel = Math.max(minFramesPerPixel(), Math.min(fit, framesPerPixel));
        double maxStart = totalFrames - framesPerPixel * widthPx;
        viewStart = Math.max(0.0, Math.min(Math.max(0.0, maxStart), viewStart));
    }

    // ---- handles ----------------------------------------------------------------------------------------------

    /**
     * Which handle the cursor is on. Each handle is a vertical line with a grab area {@code grabPx} either side;
     * the nearest line within reach wins. When Start and Loop sit on the same pixel (a clip with no intro) the
     * upper half of the waveform takes Start and the lower half Loop, matching where their flags are drawn; when
     * End is on the same pixel as another handle, the side of the line the cursor is on decides.
     *
     * @param px      cursor offset from the left edge of the waveform
     * @param yFrac   cursor height in the waveform, 0 at the top and 1 at the bottom
     */
    public static int hitHandle(double px, double yFrac, double startPx, double loopPx, double endPx, double grabPx) {
        double ds = Math.abs(px - startPx), dl = Math.abs(px - loopPx), de = Math.abs(px - endPx);
        boolean s = ds <= grabPx, l = dl <= grabPx, e = de <= grabPx;
        if (!s && !l && !e) {
            return HANDLE_NONE;
        }
        // End against an earlier handle on (almost) the same pixel: left of the line is the earlier one.
        if (e && (s || l) && Math.abs(endPx - (l ? loopPx : startPx)) < 1.0) {
            if (px >= endPx) {
                return HANDLE_END;
            }
            e = false;
        }
        if (s && l && Math.abs(startPx - loopPx) < 1.0) {
            if (e && de < ds) {
                return HANDLE_END;
            }
            return yFrac > 0.5 ? HANDLE_LOOP : HANDLE_START;
        }
        int best = HANDLE_NONE;
        double bestD = Double.MAX_VALUE;
        if (s && ds < bestD) {
            best = HANDLE_START;
            bestD = ds;
        }
        if (l && dl < bestD) {
            best = HANDLE_LOOP;
            bestD = dl;
        }
        if (e && de < bestD) {
            best = HANDLE_END;
        }
        return best;
    }

    /** Start may go anywhere before the last frame of the selection; the caller pushes Loop along if needed. */
    public static long constrainStart(long wanted, long end) {
        return Math.max(0L, Math.min(end - 1, wanted));
    }

    /** Loop stays inside the selection: {@code start <= loop < end}. */
    public static long constrainLoop(long wanted, long start, long end) {
        return Math.max(start, Math.min(end - 1, wanted));
    }

    /** End stays after Loop and inside the file: {@code loop < end <= total}. */
    public static long constrainEnd(long wanted, long loop, long total) {
        return Math.max(loop + 1, Math.min(total, wanted));
    }

    /**
     * Snaps a dragged position: to frame 0 or to the end of the file when within {@code snapPx} pixels of them,
     * and, when {@code toPlayhead} (Shift held), to the playhead when within twice that.
     */
    public static long snap(long frame, double framesPerPixel, long totalFrames, long playhead, boolean toPlayhead,
                            double snapPx) {
        double reach = snapPx * framesPerPixel;
        if (toPlayhead && Math.abs(frame - playhead) <= reach * 2) {
            return playhead;
        }
        if (frame <= reach) {
            return 0L;
        }
        if (totalFrames - frame <= reach) {
            return totalFrames;
        }
        return frame;
    }

    // ---- ruler ------------------------------------------------------------------------------------------------

    /**
     * The spacing of labelled ruler ticks in milliseconds: the smallest "round" step (1, 2, 5, 10 ... ms, then
     * 1, 2, 5, 10, 15, 30 s, then minutes) whose ticks are at least {@code minPx} pixels apart.
     */
    public static long tickStepMillis(double framesPerPixel, int sampleRate, int minPx) {
        double msPerPx = framesPerPixel * 1000.0 / Math.max(1, sampleRate);
        double needed = msPerPx * minPx;
        for (long step : TICK_STEPS_MS) {
            if (step >= needed) {
                return step;
            }
        }
        long step = TICK_STEPS_MS[TICK_STEPS_MS.length - 1];
        while (step < needed && step < Long.MAX_VALUE / 4) {
            step *= 2;
        }
        return step;
    }

    /** How many unlabelled divisions a labelled step is cut into (so minor ticks also fall on round times). */
    public static int minorDivisions(long stepMillis) {
        if (stepMillis <= 1) {
            return 1;
        }
        if (stepMillis == 2) {
            return 2;
        }
        if (stepMillis == 15000 || stepMillis == 30000 || stepMillis == 1800000) {
            return 3;
        }
        long lead = stepMillis;
        while (lead >= 10 && lead % 10 == 0) {
            lead /= 10;
        }
        if (lead == 2 || lead == 12 || stepMillis == 60000 || stepMillis == 3600000) {
            return 4;
        }
        return 5;
    }

    /** Frame position of a time in milliseconds. */
    public static double millisToFrame(long millis, int sampleRate) {
        return millis * (double) sampleRate / 1000.0;
    }

    // ---- peaks ------------------------------------------------------------------------------------------------

    /** How many buckets to ask for: about two per pixel of width (the request covers twice the view). */
    public static int bucketsFor(int widthPx) {
        int wanted = (Math.max(1, widthPx) * 2 + 63) / 64 * 64;
        return Math.max(256, Math.min(2048, wanted));
    }

    /** First frame of a peaks request for the current view: the view plus half a view of margin on the left. */
    public long requestFrom() {
        double span = framesPerPixel * widthPx;
        return Math.max(0L, (long) Math.floor(viewStart - span * 0.5));
    }

    /** End frame of a peaks request for the current view: the view plus half a view of margin on the right. */
    public long requestTo() {
        double span = framesPerPixel * widthPx;
        return Math.min(totalFrames, (long) Math.ceil(viewStart + span * 1.5));
    }

    /**
     * Whether the peaks in hand are no longer good enough for the current view: there are none, they do not cover
     * what is visible, or their resolution is off by more than 2× from one bucket per pixel (finer peaks exist to
     * be had only while a bucket still spans more than one frame).
     */
    public boolean needsPeaks(boolean havePeaks, long peaksFrom, long peaksTo, int buckets) {
        if (!havePeaks || buckets <= 0 || peaksTo <= peaksFrom) {
            return true;
        }
        if (peaksFrom > Math.floor(viewStart) || peaksTo < Math.min(totalFrames, Math.ceil(viewEnd()))) {
            return true;
        }
        double framesPerBucket = (peaksTo - peaksFrom) / (double) buckets;
        if (framesPerBucket > framesPerPixel * 2.0 && framesPerBucket > 1.0) {
            return true;
        }
        return framesPerBucket < framesPerPixel * 0.25 && buckets > bucketsFor(widthPx) * 2;
    }

    /**
     * Min and max of the peaks that fall in the frame span {@code [f0, f1)} (one pixel column), written to
     * {@code out[0]} and {@code out[1]}.
     *
     * @return false when the peaks do not cover any of the span (nothing is written)
     */
    public static boolean columnMinMax(float[] peaks, long peaksFrom, long peaksTo, double f0, double f1,
                                       float[] out) {
        int buckets = peaks.length >> 1;
        if (buckets == 0 || peaksTo <= peaksFrom || f1 <= peaksFrom || f0 >= peaksTo) {
            return false;
        }
        double framesPerBucket = (peaksTo - peaksFrom) / (double) buckets;
        int b0 = (int) Math.floor((f0 - peaksFrom) / framesPerBucket);
        int b1 = (int) Math.ceil((f1 - peaksFrom) / framesPerBucket) - 1;
        b0 = Math.max(0, Math.min(buckets - 1, b0));
        b1 = Math.max(b0, Math.min(buckets - 1, b1));
        float lo = peaks[b0 << 1], hi = peaks[(b0 << 1) + 1];
        for (int b = b0 + 1; b <= b1; b++) {
            float mn = peaks[b << 1], mx = peaks[(b << 1) + 1];
            if (mn < lo) {
                lo = mn;
            }
            if (mx > hi) {
                hi = mx;
            }
        }
        out[0] = lo;
        out[1] = hi;
        return true;
    }
}
