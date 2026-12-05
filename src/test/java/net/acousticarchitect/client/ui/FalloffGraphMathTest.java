package net.acousticarchitect.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.zone.Falloff;
import org.junit.jupiter.api.Test;

class FalloffGraphMathTest {
    private static final int W = 121, H = 35;

    @Test
    void theAxisLeavesRoomPastTheDistance() {
        assertEquals(8f, FalloffGraphMath.axisMax(4f));
        assertEquals(8f, FalloffGraphMath.axisMax(6f));
        assertEquals(16f, FalloffGraphMath.axisMax(8f));
        assertEquals(32f, FalloffGraphMath.axisMax(16f));
        assertEquals(64f, FalloffGraphMath.axisMax(48f));
        assertEquals(128f, FalloffGraphMath.axisMax(64f));
        assertEquals(128f, FalloffGraphMath.axisMax(128f));
        for (float d = FalloffGraphMath.MIN_DISTANCE; d < 100f; d += 1f) {
            float axis = FalloffGraphMath.axisMax(d);
            assertTrue(axis > d, "the end point at " + d + " can be dragged outward on an axis of " + axis);
            assertTrue(d / axis > 0.39f, "the curve to " + d + " fills a good part of an axis of " + axis);
        }
    }

    @Test
    void distancesMapToColumnsAndBack() {
        assertEquals(0, FalloffGraphMath.columnOf(0f, 32f, W));
        assertEquals(W - 1, FalloffGraphMath.columnOf(32f, 32f, W));
        assertEquals(60, FalloffGraphMath.columnOf(16f, 32f, W));
        assertEquals(W - 1, FalloffGraphMath.columnOf(500f, 32f, W), "clamped to the plot");
        assertEquals(0, FalloffGraphMath.columnOf(-3f, 32f, W));
        assertEquals(16f, FalloffGraphMath.distanceOfColumn(60, 32f, W), 1e-4f);
        assertEquals(0f, FalloffGraphMath.distanceOfColumn(0, 32f, W));
        assertEquals(32f, FalloffGraphMath.distanceOfColumn(W - 1, 32f, W), 1e-4f);
        assertEquals(0f, FalloffGraphMath.distanceOfColumn(0, 32f, 1), "a plot one column wide does not divide by zero");
        for (int d = 0; d <= 32; d++) {
            int column = FalloffGraphMath.columnOf(d, 32f, W);
            assertEquals(d, FalloffGraphMath.distanceOfColumn(column, 32f, W), 0.2f);
        }
    }

    @Test
    void gainMapsToRows() {
        assertEquals(0, FalloffGraphMath.rowOf(1f, H));
        assertEquals(H - 1, FalloffGraphMath.rowOf(0f, H));
        assertEquals(17, FalloffGraphMath.rowOf(0.5f, H));
        assertEquals(0, FalloffGraphMath.rowOf(4f, H));
        assertEquals(H - 1, FalloffGraphMath.rowOf(-1f, H));
    }

    @Test
    void draggingTheEndPointSetsWholeBlocks() {
        int plotX = 200;
        assertEquals(16f, FalloffGraphMath.distanceAt(plotX + 60, plotX, 32f, W));
        assertEquals(24f, FalloffGraphMath.distanceAt(plotX + 90, plotX, 32f, W));
        assertEquals(17f, FalloffGraphMath.distanceAt(plotX + 63.2, plotX, 32f, W), "rounded to a block");
        assertEquals(32f, FalloffGraphMath.distanceAt(plotX + 5000, plotX, 32f, W), "never past the axis");
        assertEquals(FalloffGraphMath.MIN_DISTANCE, FalloffGraphMath.distanceAt(plotX - 50, plotX, 32f, W));
        assertEquals(FalloffGraphMath.MIN_DISTANCE, FalloffGraphMath.distanceAt(plotX + 2, plotX, 32f, W));
        assertEquals(FalloffGraphMath.MAX_DISTANCE, FalloffGraphMath.distanceAt(plotX + W - 1, plotX, 128f, W));
        assertEquals(FalloffGraphMath.MIN_DISTANCE, FalloffGraphMath.distanceAt(plotX + 10, plotX, 32f, 1));
    }

    @Test
    void aDragLandsWhereTheHandleIsDrawn() {
        // With a pixel or more for every block of the axis, pressing the handle without moving keeps the distance.
        int plotX = 37;
        for (float axis : new float[] {8f, 16f, 32f, 64f, 128f}) {
            int plotW = Math.max(W, (int) axis * 2 + 1);
            for (int d = (int) FalloffGraphMath.MIN_DISTANCE; d <= axis; d++) {
                int handle = plotX + FalloffGraphMath.columnOf(d, axis, plotW);
                assertEquals(d, FalloffGraphMath.distanceAt(handle, plotX, axis, plotW),
                        "pressing the handle at " + d + " on an axis of " + axis + " must not move it");
            }
        }
    }

    @Test
    void theHandleIsGrabbedFromNearby() {
        assertTrue(FalloffGraphMath.grabsHandle(100.0, 100));
        assertTrue(FalloffGraphMath.grabsHandle(100.0 - FalloffGraphMath.HANDLE_REACH, 100));
        assertTrue(FalloffGraphMath.grabsHandle(100.0 + FalloffGraphMath.HANDLE_REACH, 100));
        assertFalse(FalloffGraphMath.grabsHandle(100.0 + FalloffGraphMath.HANDLE_REACH + 0.5, 100));
        assertFalse(FalloffGraphMath.grabsHandle(80.0, 100));
    }

    @Test
    void theCurveIsTheFalloffsGainColumnByColumn() {
        int[] rows = new int[W];
        for (Falloff falloff : Falloff.values()) {
            int end = FalloffGraphMath.curve(falloff, 16f, 32f, W, H, rows);
            assertEquals(60, end, falloff.toString());
            assertEquals(0, rows[0], falloff + " starts at full gain");
            assertEquals(H - 1, rows[end], falloff + " ends in silence");
            for (int c = 0; c < W; c++) {
                assertTrue(rows[c] >= 0 && rows[c] < H, falloff + " row in the plot at " + c);
                if (c > 0) {
                    assertTrue(rows[c] >= rows[c - 1], falloff + " never gets louder with distance at " + c);
                }
                if (c > end) {
                    assertEquals(H - 1, rows[c], falloff + " is silent past the distance");
                } else if (c < end) {
                    float gain = falloff.gainAt(FalloffGraphMath.distanceOfColumn(c, 32f, W), 16f);
                    assertEquals(FalloffGraphMath.rowOf(gain, H), rows[c], falloff + " at column " + c);
                }
            }
        }
    }

    @Test
    void theThreeCurvesLookDifferent() {
        int[] linear = new int[W], smooth = new int[W], flat = new int[W];
        FalloffGraphMath.curve(Falloff.LINEAR, 16f, 32f, W, H, linear);
        FalloffGraphMath.curve(Falloff.SMOOTH, 16f, 32f, W, H, smooth);
        FalloffGraphMath.curve(Falloff.FLAT, 16f, 32f, W, H, flat);
        assertEquals(17, linear[30], "linear is at half gain half way");
        assertEquals(17, smooth[30], "smooth crosses linear half way");
        assertTrue(smooth[15] < linear[15], "smooth is louder near the source");
        assertTrue(smooth[45] > linear[45], "and quieter near the edge");
        assertEquals(0, flat[30], "flat is still at full gain half way");
        assertEquals(0, flat[50]);
        assertTrue(flat[58] > 0, "and drops in the last tenth");
    }

    @Test
    void aShortRowBufferIsRespected() {
        int[] rows = new int[10];
        int end = FalloffGraphMath.curve(Falloff.LINEAR, 16f, 32f, W, H, rows);
        assertEquals(9, end);
        assertEquals(0, FalloffGraphMath.curve(Falloff.LINEAR, 16f, 32f, 1, H, new int[1]));
        assertEquals(-1, FalloffGraphMath.curve(Falloff.LINEAR, 16f, 32f, W, H, new int[0]));
    }

    @Test
    void presetsCycleBothWays() {
        assertEquals(Falloff.SMOOTH, FalloffGraphMath.cycle(Falloff.LINEAR, 1));
        assertEquals(Falloff.FLAT, FalloffGraphMath.cycle(Falloff.SMOOTH, 1));
        assertEquals(Falloff.LINEAR, FalloffGraphMath.cycle(Falloff.FLAT, 1));
        assertEquals(Falloff.FLAT, FalloffGraphMath.cycle(Falloff.LINEAR, -1));
        assertEquals(Falloff.LINEAR, FalloffGraphMath.cycle(Falloff.LINEAR, 0));
        assertEquals(Falloff.SMOOTH, FalloffGraphMath.cycle(Falloff.LINEAR, 7));
    }

    @Test
    void redrawingTheCurveAllocatesNothing() {
        int[] rows = new int[W];
        Falloff[] all = Falloff.values();
        long perCall = Allocations.perCall(5_000, i -> {
            float distance = FalloffGraphMath.distanceAt(40 + i % 100, 37, 64f, W);
            FalloffGraphMath.curve(all[i % all.length], distance, FalloffGraphMath.axisMax(distance), W, H, rows);
        });
        assertEquals(0L, perCall);
    }
}
