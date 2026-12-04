package net.acousticarchitect.client.ui;

import static net.acousticarchitect.client.ui.WaveformViewport.HANDLE_END;
import static net.acousticarchitect.client.ui.WaveformViewport.HANDLE_LOOP;
import static net.acousticarchitect.client.ui.WaveformViewport.HANDLE_NONE;
import static net.acousticarchitect.client.ui.WaveformViewport.HANDLE_START;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WaveformViewportTest {
    private static final int RATE = 44100;
    private static final long TOTAL = RATE * 90L;
    private static final double EPS = 1e-6;

    private static WaveformViewport view(int width) {
        WaveformViewport vp = new WaveformViewport();
        vp.configure(TOTAL, RATE, width);
        return vp;
    }

    // ---- fit, mapping -----------------------------------------------------------------------------------------

    @Test
    void firstConfigureFitsTheWholeFile() {
        WaveformViewport vp = view(500);
        assertTrue(vp.isFit());
        assertEquals(0.0, vp.viewStart(), EPS);
        assertEquals(TOTAL / 500.0, vp.framesPerPixel(), EPS);
        assertEquals(TOTAL, vp.viewEnd(), 1e-3);
    }

    @Test
    void frameAndPixelMappingsAreInverse() {
        WaveformViewport vp = view(400);
        vp.zoomAt(123, 0.1);
        for (double px : new double[] {0, 1, 57.5, 399, 400}) {
            assertEquals(px, vp.frameToPx(vp.pxToFrame(px)), 1e-6);
        }
        assertEquals(0.0, vp.frameToPx(vp.viewStart()), EPS);
        assertEquals(400.0, vp.frameToPx(vp.viewEnd()), 1e-6);
    }

    @Test
    void pxToFrameClampedStaysInTheFile() {
        WaveformViewport vp = view(400);
        assertEquals(0, vp.pxToFrameClamped(-50));
        assertEquals(TOTAL, vp.pxToFrameClamped(10_000));
        assertEquals(Math.round(TOTAL / 2.0), vp.pxToFrameClamped(200));
    }

    @Test
    void resizingAFittedViewKeepsItFitted() {
        WaveformViewport vp = view(400);
        vp.configure(TOTAL, RATE, 900);
        assertTrue(vp.isFit());
        assertEquals(TOTAL / 900.0, vp.framesPerPixel(), EPS);
    }

    @Test
    void resizingAZoomedViewKeepsItsZoomAndStart() {
        WaveformViewport vp = view(400);
        vp.zoomAt(200, 0.05);
        double fpp = vp.framesPerPixel(), start = vp.viewStart();
        vp.configure(TOTAL, RATE, 600);
        assertEquals(fpp, vp.framesPerPixel(), EPS);
        assertEquals(start, vp.viewStart(), EPS);
    }

    @Test
    void aDifferentFileIsFittedAgain() {
        WaveformViewport vp = view(400);
        vp.zoomAt(200, 0.05);
        vp.configure(TOTAL * 2, RATE, 400);
        assertTrue(vp.isFit());
        assertEquals(0.0, vp.viewStart(), EPS);
    }

    @Test
    void degenerateSizesDoNotBreakTheMaths() {
        WaveformViewport vp = new WaveformViewport();
        vp.configure(0, 0, 0);
        assertTrue(vp.framesPerPixel() > 0);
        assertTrue(Double.isFinite(vp.frameToPx(10)));
        vp.zoomAt(0, 0.5);
        vp.panPixels(100);
        assertEquals(0.0, vp.viewStart(), EPS);
    }

    // ---- zoom -------------------------------------------------------------------------------------------------

    @Test
    void zoomKeepsTheFrameUnderTheCursor() {
        WaveformViewport vp = view(500);
        double anchorPx = 320;
        double frame = vp.pxToFrame(anchorPx);
        vp.zoomAt(anchorPx, 0.5);
        assertEquals(frame, vp.pxToFrame(anchorPx), 1e-3);
        vp.zoomAt(anchorPx, 0.5);
        assertEquals(frame, vp.pxToFrame(anchorPx), 1e-3);
        vp.zoomAt(anchorPx, 1.6);
        assertEquals(frame, vp.pxToFrame(anchorPx), 1e-3);
    }

    @Test
    void zoomOutStopsAtFit() {
        WaveformViewport vp = view(500);
        vp.zoomAt(250, 0.25);
        for (int i = 0; i < 50; i++) {
            vp.zoomAt(480, 1.5);
        }
        assertTrue(vp.isFit());
        assertEquals(0.0, vp.viewStart(), EPS);
        assertEquals(vp.fitFramesPerPixel(), vp.framesPerPixel(), EPS);
    }

    @Test
    void zoomInStopsAtAFewMillisecondsAcrossTheWidth() {
        WaveformViewport vp = view(500);
        for (int i = 0; i < 200; i++) {
            vp.zoomAt(250, 0.5);
        }
        assertEquals(vp.minFramesPerPixel(), vp.framesPerPixel(), EPS);
        double visible = vp.framesPerPixel() * 500;
        assertEquals(RATE * 0.004, visible, 1e-6);
        assertTrue(visible >= 64);
    }

    @Test
    void aFileShorterThanTheZoomLimitJustStaysFitted() {
        WaveformViewport vp = new WaveformViewport();
        vp.configure(40, RATE, 500);
        vp.zoomAt(100, 0.01);
        assertTrue(vp.isFit());
        assertEquals(40 / 500.0, vp.framesPerPixel(), EPS);
    }

    @Test
    void zoomNearTheEdgesNeverShowsOutsideTheFile() {
        WaveformViewport vp = view(500);
        vp.zoomAt(0, 0.1);
        assertTrue(vp.viewStart() >= 0);
        vp.fit();
        vp.zoomAt(500, 0.1);
        assertTrue(vp.viewEnd() <= TOTAL + 1e-6);
        // Zooming out around the far right must slide the view left rather than run past the end.
        vp.zoomAt(500, 3.0);
        assertTrue(vp.viewStart() >= 0);
        assertTrue(vp.viewEnd() <= TOTAL + 1e-6);
    }

    @Test
    void invalidZoomFactorsAreIgnored() {
        WaveformViewport vp = view(500);
        vp.zoomAt(100, 0.5);
        double fpp = vp.framesPerPixel(), start = vp.viewStart();
        vp.zoomAt(100, 0);
        vp.zoomAt(100, -2);
        vp.zoomAt(100, Double.NaN);
        assertEquals(fpp, vp.framesPerPixel(), EPS);
        assertEquals(start, vp.viewStart(), EPS);
    }

    // ---- pan --------------------------------------------------------------------------------------------------

    @Test
    void panIsClampedToTheFile() {
        WaveformViewport vp = view(500);
        vp.zoomAt(250, 0.1);
        vp.panPixels(-1_000_000);
        assertEquals(0.0, vp.viewStart(), EPS);
        vp.panPixels(1_000_000);
        assertEquals(TOTAL, vp.viewEnd(), 1e-3);
    }

    @Test
    void panMovesByWholePixelsOfFrames() {
        WaveformViewport vp = view(500);
        vp.zoomAt(250, 0.1);
        double start = vp.viewStart();
        vp.panPixels(10);
        assertEquals(start + 10 * vp.framesPerPixel(), vp.viewStart(), 1e-6);
    }

    @Test
    void panningAFittedViewDoesNothing() {
        WaveformViewport vp = view(500);
        vp.panPixels(40);
        assertEquals(0.0, vp.viewStart(), EPS);
    }

    @Test
    void panToAnchorPutsTheFrameUnderThePixel() {
        WaveformViewport vp = view(500);
        vp.zoomAt(250, 0.1);
        double frame = TOTAL * 0.4;
        vp.panToAnchor(frame, 130);
        assertEquals(130.0, vp.frameToPx(frame), 1e-6);
    }

    @Test
    void centerOnAndShowRange() {
        WaveformViewport vp = view(500);
        vp.zoomAt(250, 0.1);
        vp.centerOn(TOTAL * 0.5);
        assertEquals(250.0, vp.frameToPx(TOTAL * 0.5), 1e-6);
        vp.centerOn(0);
        assertEquals(0.0, vp.viewStart(), EPS);

        vp.showRange(RATE * 10.0, RATE * 20.0);
        assertEquals(RATE * 10.0, vp.viewStart(), 1e-6);
        assertEquals(RATE * 20.0, vp.viewEnd(), 1e-6);
        // A range wider than the file is the fitted view.
        vp.showRange(-RATE * 50.0, TOTAL * 3.0);
        assertTrue(vp.isFit());
        // An empty range changes nothing.
        vp.showRange(RATE * 10.0, RATE * 20.0);
        double fpp = vp.framesPerPixel();
        vp.showRange(5, 5);
        assertEquals(fpp, vp.framesPerPixel(), EPS);
    }

    // ---- handles ----------------------------------------------------------------------------------------------

    @Test
    void hitNothingAwayFromEveryHandle() {
        assertEquals(HANDLE_NONE, WaveformViewport.hitHandle(50, 0.5, 100, 200, 300, 4));
        assertEquals(HANDLE_NONE, WaveformViewport.hitHandle(104.5, 0.5, 100, 200, 300, 4));
    }

    @Test
    void grabAreaIsWiderThanTheLine() {
        assertEquals(HANDLE_START, WaveformViewport.hitHandle(96, 0.5, 100, 200, 300, 4));
        assertEquals(HANDLE_START, WaveformViewport.hitHandle(104, 0.5, 100, 200, 300, 4));
        assertEquals(HANDLE_LOOP, WaveformViewport.hitHandle(203, 0.1, 100, 200, 300, 4));
        assertEquals(HANDLE_END, WaveformViewport.hitHandle(297, 0.9, 100, 200, 300, 4));
    }

    @Test
    void nearestHandleWinsWhenGrabAreasOverlap() {
        assertEquals(HANDLE_START, WaveformViewport.hitHandle(101, 0.5, 100, 105, 300, 4));
        assertEquals(HANDLE_LOOP, WaveformViewport.hitHandle(104, 0.5, 100, 105, 300, 4));
        assertEquals(HANDLE_LOOP, WaveformViewport.hitHandle(201, 0.5, 100, 200, 205, 4));
        assertEquals(HANDLE_END, WaveformViewport.hitHandle(204, 0.5, 100, 200, 205, 4));
    }

    @Test
    void startAndLoopOnTheSamePixelSplitByHeight() {
        // No intro: Loop sits on Start. The top half grabs Start, the bottom half Loop.
        assertEquals(HANDLE_START, WaveformViewport.hitHandle(100, 0.2, 100, 100, 300, 4));
        assertEquals(HANDLE_LOOP, WaveformViewport.hitHandle(100, 0.8, 100, 100, 300, 4));
        assertEquals(HANDLE_START, WaveformViewport.hitHandle(97, 0.5, 100, 100.4, 300, 4));
        assertEquals(HANDLE_LOOP, WaveformViewport.hitHandle(103, 0.51, 100, 100.4, 300, 4));
    }

    @Test
    void endOnTheSamePixelAsAnEarlierHandleSplitsBySide() {
        // A selection one frame long when zoomed out: all three lines on one pixel.
        assertEquals(HANDLE_END, WaveformViewport.hitHandle(101, 0.2, 100, 100, 100.2, 4));
        assertEquals(HANDLE_START, WaveformViewport.hitHandle(99, 0.2, 100, 100, 100.2, 4));
        assertEquals(HANDLE_LOOP, WaveformViewport.hitHandle(99, 0.8, 100, 100, 100.2, 4));
        // Loop and End together, Start elsewhere.
        assertEquals(HANDLE_END, WaveformViewport.hitHandle(202, 0.5, 100, 200, 200.5, 4));
        assertEquals(HANDLE_LOOP, WaveformViewport.hitHandle(198, 0.5, 100, 200, 200.5, 4));
    }

    @Test
    void everyHandleStaysReachableWhateverTheLayout() {
        // For any arrangement there must be some cursor position that grabs each handle.
        double[][] layouts = {{100, 100, 100.3}, {100, 100, 300}, {100, 300, 300.4}, {10, 12, 14}, {0, 0, 500}};
        for (double[] l : layouts) {
            boolean s = false, lo = false, e = false;
            for (double px = l[0] - 6; px <= l[2] + 6; px += 0.5) {
                for (double y = 0.05; y < 1; y += 0.3) {
                    int hit = WaveformViewport.hitHandle(px, y, l[0], l[1], l[2], 4);
                    s |= hit == HANDLE_START;
                    lo |= hit == HANDLE_LOOP;
                    e |= hit == HANDLE_END;
                }
            }
            assertTrue(s && lo && e, "unreachable handle with lines at " + java.util.Arrays.toString(l));
        }
    }

    // ---- constraints and snapping -----------------------------------------------------------------------------

    @Test
    void constraintsKeepStartLoopEndInOrder() {
        long total = 1000;
        assertEquals(0, WaveformViewport.constrainStart(-20, 500));
        assertEquals(499, WaveformViewport.constrainStart(900, 500));
        assertEquals(123, WaveformViewport.constrainStart(123, 500));

        assertEquals(100, WaveformViewport.constrainLoop(50, 100, 500));
        assertEquals(499, WaveformViewport.constrainLoop(700, 100, 500));
        assertEquals(300, WaveformViewport.constrainLoop(300, 100, 500));

        assertEquals(301, WaveformViewport.constrainEnd(10, 300, total));
        assertEquals(total, WaveformViewport.constrainEnd(5000, 300, total));
        assertEquals(800, WaveformViewport.constrainEnd(800, 300, total));
    }

    @Test
    void anyDragSequenceLeavesAValidSelection() {
        long total = 5000, start = 100, loop = 100, end = 5000;
        java.util.Random random = new java.util.Random(42);
        for (int i = 0; i < 20_000; i++) {
            long wanted = random.nextInt(7000) - 1000;
            switch (random.nextInt(3)) {
                case 0 -> {
                    start = WaveformViewport.constrainStart(wanted, end);
                    loop = Math.max(loop, start);
                }
                case 1 -> loop = WaveformViewport.constrainLoop(wanted, start, end);
                default -> end = WaveformViewport.constrainEnd(wanted, loop, total);
            }
            assertTrue(0 <= start && start <= loop && loop < end && end <= total,
                    "start " + start + " loop " + loop + " end " + end);
        }
    }

    @Test
    void snapsToTheFileEndsWhenNear() {
        double fpp = 100;
        assertEquals(0, WaveformViewport.snap(400, fpp, 1_000_000, 500_000, false, 5));
        assertEquals(501, WaveformViewport.snap(501, fpp, 1_000_000, 500_000, false, 5));
        assertEquals(1_000_000, WaveformViewport.snap(999_600, fpp, 1_000_000, 500_000, false, 5));
        assertEquals(999_499, WaveformViewport.snap(999_499, fpp, 1_000_000, 500_000, false, 5));
    }

    @Test
    void snapsToThePlayheadOnlyWithShift() {
        double fpp = 100;
        assertEquals(500_700, WaveformViewport.snap(500_700, fpp, 1_000_000, 500_000, false, 5));
        assertEquals(500_000, WaveformViewport.snap(500_700, fpp, 1_000_000, 500_000, true, 5));
        assertEquals(500_000, WaveformViewport.snap(499_100, fpp, 1_000_000, 500_000, true, 5));
        assertEquals(501_001, WaveformViewport.snap(501_001, fpp, 1_000_000, 500_000, true, 5));
        // The playhead wins over frame 0 when both are in reach.
        assertEquals(300, WaveformViewport.snap(350, fpp, 1_000_000, 300, true, 5));
    }

    // ---- ruler ------------------------------------------------------------------------------------------------

    @Test
    void tickStepIsTheSmallestRoundStepWithEnoughRoom() {
        // 1 pixel = 10 ms: 64 px need 640 ms, so the step is 1 s.
        assertEquals(1000, WaveformViewport.tickStepMillis(441, RATE, 64));
        // 1 pixel = 1 ms: 64 px need 64 ms, so 100 ms.
        assertEquals(100, WaveformViewport.tickStepMillis(44.1, RATE, 64));
        // 1 pixel = 0.01 ms: the finest step, 1 ms.
        assertEquals(1, WaveformViewport.tickStepMillis(0.441, RATE, 64));
        // 1 pixel = 200 ms: 12.8 s needed, so 15 s.
        assertEquals(15000, WaveformViewport.tickStepMillis(RATE * 0.2, RATE, 64));
        // An exact fit is allowed.
        assertEquals(5000, WaveformViewport.tickStepMillis(RATE * 5.0 / 64, RATE, 64));
    }

    @Test
    void tickStepGrowsWithZoomOutAndAlwaysLeavesRoom() {
        long last = 0;
        for (double fpp = 0.2; fpp < 5e7; fpp *= 1.37) {
            long step = WaveformViewport.tickStepMillis(fpp, RATE, 64);
            assertTrue(step >= last, "step shrank while zooming out");
            double px = step * RATE / 1000.0 / fpp;
            assertTrue(px >= 64 - 1e-6 || step == 1, "labels " + px + " px apart at fpp " + fpp);
            last = step;
        }
    }

    @Test
    void tickStepSurvivesAbsurdZoomAndRates() {
        assertTrue(WaveformViewport.tickStepMillis(1e15, RATE, 64) >= 3600000);
        assertTrue(WaveformViewport.tickStepMillis(100, 0, 64) > 0);
    }

    @Test
    void minorTicksFallOnRoundTimes() {
        long[] steps = {1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 15000, 30000, 60000, 120000,
                300000, 600000, 1800000, 3600000};
        int[] expected = {1, 2, 5, 5, 4, 5, 5, 4, 5, 5, 4, 5, 5, 3, 3, 4, 4, 5, 5, 3, 4};
        for (int i = 0; i < steps.length; i++) {
            int div = WaveformViewport.minorDivisions(steps[i]);
            assertEquals(expected[i], div, "divisions of " + steps[i] + " ms");
            assertEquals(0, steps[i] % div, "minor ticks of " + steps[i] + " ms are not whole milliseconds");
        }
    }

    @Test
    void millisToFrame() {
        assertEquals(44100.0, WaveformViewport.millisToFrame(1000, RATE), EPS);
        assertEquals(22.05, WaveformViewport.millisToFrame(1, 22050), EPS);
    }

    // ---- peaks ------------------------------------------------------------------------------------------------

    @Test
    void bucketsAreAboutTwoPerPixelWithinLimits() {
        assertEquals(256, WaveformViewport.bucketsFor(1));
        assertEquals(256, WaveformViewport.bucketsFor(100));
        assertEquals(832, WaveformViewport.bucketsFor(400));
        assertEquals(2048, WaveformViewport.bucketsFor(4000));
        assertEquals(0, WaveformViewport.bucketsFor(333) % 64);
    }

    @Test
    void requestCoversTheViewWithMarginInsideTheFile() {
        WaveformViewport vp = view(400);
        assertEquals(0, vp.requestFrom());
        assertEquals(TOTAL, vp.requestTo());
        vp.showRange(RATE * 40.0, RATE * 50.0);
        assertEquals(RATE * 35L, vp.requestFrom());
        assertEquals(RATE * 55L, vp.requestTo());
        vp.showRange(0, RATE * 10.0);
        assertEquals(0, vp.requestFrom());
    }

    @Test
    void needsPeaksWhenThereAreNoneOrTheyDoNotCoverTheView() {
        WaveformViewport vp = view(400);
        assertTrue(vp.needsPeaks(false, 0, 0, 0));
        assertTrue(vp.needsPeaks(true, 0, 0, 512));
        assertFalse(vp.needsPeaks(true, 0, TOTAL, 512));
        vp.showRange(RATE * 40.0, RATE * 50.0);
        assertTrue(vp.needsPeaks(true, RATE * 41L, RATE * 60L, 512), "left edge not covered");
        assertTrue(vp.needsPeaks(true, RATE * 30L, RATE * 49L, 512), "right edge not covered");
    }

    @Test
    void needsFinerPeaksAfterZoomingInButNotOncePerFrameResolution() {
        WaveformViewport vp = view(400);
        // Whole-file peaks at 512 buckets: about 7750 frames per bucket.
        vp.showRange(RATE * 40.0, RATE * 50.0);
        assertTrue(vp.needsPeaks(true, 0, TOTAL, 512), "zoomed 9x in on coarse peaks");
        // What the view would request is good enough for itself.
        assertFalse(vp.needsPeaks(true, vp.requestFrom(), vp.requestTo(), WaveformViewport.bucketsFor(400)));
        // And stays good enough across a modest further zoom.
        long from = vp.requestFrom(), to = vp.requestTo();
        vp.zoomAt(200, 0.7);
        assertFalse(vp.needsPeaks(true, from, to, WaveformViewport.bucketsFor(400)));
        // Peaks already at one frame per bucket cannot get finer.
        for (int i = 0; i < 60; i++) {
            vp.zoomAt(200, 0.5);
        }
        long f = (long) Math.floor(vp.viewStart()), t = (long) Math.ceil(vp.viewEnd());
        assertFalse(vp.needsPeaks(true, f, t, (int) (t - f)));
    }

    @Test
    void theRequestForAnyViewSatisfiesThatView() {
        WaveformViewport vp = view(640);
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 2000; i++) {
            vp.zoomAt(random.nextInt(640), random.nextBoolean() ? 0.8 : 1.25);
            vp.panPixels(random.nextInt(200) - 100);
            assertFalse(vp.needsPeaks(true, vp.requestFrom(), vp.requestTo(), WaveformViewport.bucketsFor(640)),
                    "a fresh answer would be asked for again at fpp " + vp.framesPerPixel());
        }
    }

    @Test
    void columnMinMaxReducesTheBucketsUnderAPixel() {
        // 4 buckets of 100 frames each starting at frame 1000.
        float[] peaks = {-0.1f, 0.2f, -0.5f, 0.3f, -0.2f, 0.9f, -0.7f, 0.1f};
        float[] out = new float[2];
        assertTrue(WaveformViewport.columnMinMax(peaks, 1000, 1400, 1000, 1100, out));
        assertArrayEquals(new float[] {-0.1f, 0.2f}, out);
        assertTrue(WaveformViewport.columnMinMax(peaks, 1000, 1400, 1100, 1300, out));
        assertArrayEquals(new float[] {-0.5f, 0.9f}, out);
        assertTrue(WaveformViewport.columnMinMax(peaks, 1000, 1400, 1000, 1400, out));
        assertArrayEquals(new float[] {-0.7f, 0.9f}, out);
        // A column narrower than a bucket reads the bucket it is in.
        assertTrue(WaveformViewport.columnMinMax(peaks, 1000, 1400, 1250, 1251, out));
        assertArrayEquals(new float[] {-0.2f, 0.9f}, out);
        // Partly covered columns use what there is.
        assertTrue(WaveformViewport.columnMinMax(peaks, 1000, 1400, 900, 1050, out));
        assertArrayEquals(new float[] {-0.1f, 0.2f}, out);
        assertTrue(WaveformViewport.columnMinMax(peaks, 1000, 1400, 1399, 2000, out));
        assertArrayEquals(new float[] {-0.7f, 0.1f}, out);
    }

    @Test
    void columnMinMaxReportsUncoveredColumns() {
        float[] peaks = {-0.1f, 0.2f, -0.5f, 0.3f};
        float[] out = {7f, 7f};
        assertFalse(WaveformViewport.columnMinMax(peaks, 1000, 1200, 0, 1000, out));
        assertFalse(WaveformViewport.columnMinMax(peaks, 1000, 1200, 1200, 1300, out));
        assertFalse(WaveformViewport.columnMinMax(new float[0], 1000, 1200, 1000, 1100, out));
        assertFalse(WaveformViewport.columnMinMax(peaks, 1000, 1000, 1000, 1100, out));
        assertArrayEquals(new float[] {7f, 7f}, out, "nothing may be written for an uncovered column");
    }

    // ---- the mandate: no garbage on the render path --------------------------------------------------------------

    @Test
    void aFrameOfViewportMathAllocatesNothing() {
        WaveformViewport vp = view(640);
        vp.zoomAt(300, 0.2);
        float[] peaks = new float[2048];
        for (int i = 0; i < peaks.length; i += 2) {
            peaks[i] = -(i % 97) / 97f;
            peaks[i + 1] = (i % 89) / 89f;
        }
        long from = vp.requestFrom(), to = vp.requestTo();
        float[] out = new float[2];
        long[] sink = new long[1];
        long bytes = Allocations.perCall(20_000, i -> {
            // What WaveformView does per frame: configure, pan a little, map the handles, hit-test, ticks,
            // the peaks decision, and one min/max per pixel column.
            vp.configure(TOTAL, RATE, 640);
            vp.panPixels((i & 1) == 0 ? 1 : -1);
            double s = vp.frameToPx(RATE * 20L), l = vp.frameToPx(RATE * 25L), e = vp.frameToPx(RATE * 60L);
            sink[0] += WaveformViewport.hitHandle(i % 640, 0.4, s, l, e, 4);
            sink[0] += WaveformViewport.tickStepMillis(vp.framesPerPixel(), RATE, 64);
            sink[0] += WaveformViewport.snap(vp.pxToFrameClamped(i % 640), vp.framesPerPixel(), TOTAL, 1234, true, 5);
            sink[0] += vp.needsPeaks(true, from, to, 1024) ? 1 : 0;
            double fpp = vp.framesPerPixel(), f = vp.viewStart();
            for (int px = 0; px < 640; px++, f += fpp) {
                if (WaveformViewport.columnMinMax(peaks, from, to, f, f + fpp, out)) {
                    sink[0] += out[0] < out[1] ? 1 : 0;
                }
            }
        });
        assertEquals(0, bytes, "bytes allocated per frame of viewport math");
        assertTrue(sink[0] != 0);
    }
}
