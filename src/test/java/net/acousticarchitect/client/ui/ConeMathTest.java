package net.acousticarchitect.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ConeMathTest {
    private static final float EPS = 1e-3f;

    @Test
    void theDiagramIsAMapWithNorthAtTheTop() {
        // yaw 0 = south = down the screen, -90 = east = right, 90 = west = left, 180 = north = up.
        assertEquals(50f, ConeMath.rimX(0f, 10f, 50f), EPS);
        assertEquals(60f, ConeMath.rimY(0f, 10f, 50f), EPS);
        assertEquals(60f, ConeMath.rimX(-90f, 10f, 50f), EPS);
        assertEquals(50f, ConeMath.rimY(-90f, 10f, 50f), EPS);
        assertEquals(40f, ConeMath.rimX(90f, 10f, 50f), EPS);
        assertEquals(50f, ConeMath.rimY(90f, 10f, 50f), EPS);
        assertEquals(50f, ConeMath.rimX(180f, 10f, 50f), EPS);
        assertEquals(40f, ConeMath.rimY(180f, 10f, 50f), EPS);
    }

    @Test
    void aPointOnTheDiagramAimsTheCone() {
        assertEquals(0f, ConeMath.yawAt(0, 5), EPS);
        assertEquals(-90f, ConeMath.yawAt(5, 0), EPS);
        assertEquals(90f, ConeMath.yawAt(-5, 0), EPS);
        assertEquals(180f, ConeMath.yawAt(0, -5), EPS);
        assertEquals(-45f, ConeMath.yawAt(3, 3), EPS);
        assertEquals(135f, ConeMath.yawAt(-3, -3), EPS);
        assertEquals(0f, ConeMath.yawAt(0, 0), "the centre aims nowhere new");
    }

    @Test
    void aimingAndDrawingAgree() {
        for (int yaw = -175; yaw <= 180; yaw += 5) {
            double dx = ConeMath.rimX(yaw, 20f, 0f), dy = ConeMath.rimY(yaw, 20f, 0f);
            assertEquals(yaw, ConeMath.yawAt(dx, dy), 0.01f, "yaw " + yaw);
        }
    }

    @Test
    void yawSnapsAndWraps() {
        assertEquals(45f, ConeMath.snapYaw(43f, 5f));
        assertEquals(40f, ConeMath.snapYaw(42f, 5f));
        assertEquals(180f, ConeMath.snapYaw(179f, 5f));
        assertEquals(180f, ConeMath.snapYaw(-179f, 5f), "-180 is written as 180");
        assertEquals(180f, ConeMath.snapYaw(-180f, 5f));
        assertEquals(-175f, ConeMath.snapYaw(185f, 5f));
        assertEquals(0f, ConeMath.snapYaw(360f, 5f));
        assertEquals(0f, Math.abs(ConeMath.snapYaw(-2f, 5f)));
        assertEquals(-90f, ConeMath.snapYaw(270f, 5f));
    }

    @Test
    void aWedgeSpansItsAngleAroundTheYaw() {
        float[] out = new float[ConeMath.MAX_POINTS * 2];
        int n = ConeMath.wedge(0f, 90f, 10f, 50f, 50f, out);
        assertEquals(7, n, "90 degrees in 15 degree segments");
        assertEquals(ConeMath.rimX(-45f, 10f, 50f), out[0], EPS);
        assertEquals(ConeMath.rimY(-45f, 10f, 50f), out[1], EPS);
        assertEquals(ConeMath.rimX(45f, 10f, 50f), out[(n - 1) * 2], EPS);
        assertEquals(ConeMath.rimY(45f, 10f, 50f), out[(n - 1) * 2 + 1], EPS);
        assertEquals(50f, out[6], EPS, "the middle point is on the axis");
        assertEquals(60f, out[7], EPS);
        for (int i = 0; i < n; i++) {
            double r = Math.hypot(out[i * 2] - 50f, out[i * 2 + 1] - 50f);
            assertEquals(10.0, r, 1e-3, "every point is on the rim");
        }
    }

    @Test
    void wedgesFromNothingToAFullCircle() {
        float[] out = new float[ConeMath.MAX_POINTS * 2];
        int none = ConeMath.wedge(30f, 0f, 10f, 0f, 0f, out);
        assertEquals(2, none);
        assertEquals(out[0], out[2], EPS);
        assertEquals(out[1], out[3], EPS);
        int full = ConeMath.wedge(30f, 360f, 10f, 0f, 0f, out);
        assertEquals(ConeMath.MAX_POINTS, full);
        assertEquals(out[0], out[(full - 1) * 2], EPS, "a full circle closes");
        assertEquals(out[1], out[(full - 1) * 2 + 1], EPS);
        assertEquals(ConeMath.MAX_POINTS, ConeMath.wedge(0f, 9999f, 10f, 0f, 0f, out), "angles are clamped");
        assertEquals(2, ConeMath.wedge(0f, -50f, 10f, 0f, 0f, out));
        assertEquals(4, ConeMath.wedge(0f, 40f, 10f, 0f, 0f, out), "40 degrees need three segments");
    }

    @Test
    void aSmallBufferGetsFewerSegments() {
        float[] out = new float[8];
        int n = ConeMath.wedge(0f, 360f, 10f, 0f, 0f, out);
        assertEquals(4, n);
        assertEquals(out[0], out[6], EPS);
    }

    @Test
    void wedgesAllocateNothing() {
        float[] out = new float[ConeMath.MAX_POINTS * 2];
        long perCall = Allocations.perCall(5_000, i -> {
            float yaw = ConeMath.snapYaw(ConeMath.yawAt(i % 40 - 20, i % 30 - 15), 5f);
            int n = ConeMath.wedge(yaw, i % 361, 20f, 50f, 50f, out);
            assertTrue(n >= 2);
        });
        assertEquals(0L, perCall);
    }
}
