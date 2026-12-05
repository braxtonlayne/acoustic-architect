package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.client.audio.SpatialGain.ConeMode;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.zone.Falloff;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class SpatialGainTest {
    private static final Directivity CONE = new Directivity(true, true, 0f, 0f, 60f, 180f, 0.2f);

    @Test
    void linearKeepsTodaysRampAndTheOtherCurvesDifferInsideTheEdge() {
        float a = 16f;
        assertEquals(0.75f, SpatialGain.falloffGain(Falloff.LINEAR, 0, 0, 0, 4, 0, 0, a), 1e-6f);
        float smooth = SpatialGain.falloffGain(Falloff.SMOOTH, 0, 0, 0, 4, 0, 0, a);
        float flat = SpatialGain.falloffGain(Falloff.FLAT, 0, 0, 0, 4, 0, 0, a);
        assertEquals(0.84375f, smooth, 1e-6f);
        assertEquals(1f, flat, 1e-6f);
        assertTrue(smooth > 0.75f && flat > smooth, "SMOOTH and FLAT are louder than LINEAR at a quarter of the range");
        for (Falloff f : Falloff.values()) {
            assertEquals(0f, SpatialGain.falloffGain(f, 0, 0, 0, a, 0, 0, a), 1e-6f, f + " is silent at the edge");
            assertEquals(0f, SpatialGain.falloffGain(f, 0, 0, 0, 0, a + 3, 0, a), 1e-6f, f + " is silent past the edge");
            assertEquals(1f, SpatialGain.falloffGain(f, 5, 5, 5, 5, 5, 5, a), 1e-6f, f + " is full at the source");
        }
        // distance is three-dimensional
        assertEquals(Falloff.SMOOTH.gainAt(13f, a), SpatialGain.falloffGain(Falloff.SMOOTH, 0, 0, 0, 3, 4, 12, a), 1e-6f);
    }

    @Test
    void onlyNonLinearPositionalSoundsDriveTheirOwnCurve() {
        assertFalse(SpatialGain.curveDrivenFalloff(Falloff.LINEAR, true));
        assertTrue(SpatialGain.curveDrivenFalloff(Falloff.SMOOTH, true));
        assertTrue(SpatialGain.curveDrivenFalloff(Falloff.FLAT, true));
        assertFalse(SpatialGain.curveDrivenFalloff(Falloff.SMOOTH, false), "UI_2D ignores falloff");
        assertFalse(SpatialGain.curveDrivenFalloff(Falloff.FLAT, false));
    }

    @Test
    void coneGainFollowsTheDirectivityRecord() {
        float[] north = new float[3];
        SpatialGain.facingAxis(Direction.NORTH, north);
        // listener north of the source: on axis, full gain
        assertEquals(1f, SpatialGain.coneGain(CONE, north[0], north[1], north[2], 0, 0, 0, 0, 0, -5), 1e-6f);
        // listener south: behind the cone, outer gain
        assertEquals(0.2f, SpatialGain.coneGain(CONE, north[0], north[1], north[2], 0, 0, 0, 0, 0, 5), 1e-6f);
        // 60 degrees off axis: halfway between inner (30) and outer (90) half angles
        double rad = Math.toRadians(60);
        float mid = SpatialGain.coneGain(CONE, north[0], north[1], north[2], 0, 0, 0, Math.sin(rad) * 5, 0,
                -Math.cos(rad) * 5);
        assertEquals(0.6f, mid, 1e-4f);
        assertEquals(0.6f, 1f + 0.5f * (0.2f - 1f), 1e-6f);
        assertEquals(1f, SpatialGain.coneGain(Directivity.OFF, 0, 0, 1, 0, 0, 0, 3, 3, 3), "no cone, no change");
    }

    @Test
    void combinedGainIsTheProduct() {
        assertEquals(0.84375f * 0.2f * 0.5f, SpatialGain.combine(0.84375f, 0.2f, 0.5f), 1e-6f);
        assertEquals(1f, SpatialGain.combine(1f, 1f, 1f));
    }

    @Test
    void facingMapsToTheSixAxes() {
        float[] out = new float[3];
        float[][] expected = new float[6][];
        expected[Direction.DOWN.ordinal()] = new float[] {0, -1, 0};
        expected[Direction.UP.ordinal()] = new float[] {0, 1, 0};
        expected[Direction.NORTH.ordinal()] = new float[] {0, 0, -1};
        expected[Direction.SOUTH.ordinal()] = new float[] {0, 0, 1};
        expected[Direction.WEST.ordinal()] = new float[] {-1, 0, 0};
        expected[Direction.EAST.ordinal()] = new float[] {1, 0, 0};
        for (Direction d : Direction.values()) {
            SpatialGain.facingAxis(d, out);
            assertEquals(expected[d.ordinal()][0], out[0], 0f, d + " x");
            assertEquals(expected[d.ordinal()][1], out[1], 0f, d + " y");
            assertEquals(expected[d.ordinal()][2], out[2], 0f, d + " z");
        }
        // the yaw/pitch fallback uses the same world axes: yaw 180 is north, -90 is east, pitch -90 is up
        float[] yawAxis = new float[3];
        Directivity.directionFor(180f, 0f, yawAxis);
        SpatialGain.facingAxis(Direction.NORTH, out);
        assertEquals(out[2], yawAxis[2], 1e-6f);
        Directivity.directionFor(-90f, 0f, yawAxis);
        assertEquals(1f, yawAxis[0], 1e-6f);
        Directivity.directionFor(0f, -90f, yawAxis);
        assertEquals(1f, yawAxis[1], 1e-6f);
    }

    @Test
    void aFacingConeIsLouderInFrontOfEachFacing() {
        float[] axis = new float[3];
        for (Direction d : Direction.values()) {
            SpatialGain.facingAxis(d, axis);
            double fx = d.getStepX() * 6.0;
            double fy = d.getStepY() * 6.0;
            double fz = d.getStepZ() * 6.0;
            float front = SpatialGain.coneGain(CONE, axis[0], axis[1], axis[2], 0, 0, 0, fx, fy, fz);
            float back = SpatialGain.coneGain(CONE, axis[0], axis[1], axis[2], 0, 0, 0, -fx, -fy, -fz);
            assertEquals(1f, front, 1e-6f, d + " front");
            assertEquals(0.2f, back, 1e-6f, d + " back");
        }
    }

    @Test
    void coneModeSelection() {
        assertEquals(ConeMode.NONE, SpatialGain.coneMode(false, true, true, true), "directivity off");
        assertEquals(ConeMode.NONE, SpatialGain.coneMode(true, false, false, true), "UI_2D ignores directivity");
        assertEquals(ConeMode.OPENAL, SpatialGain.coneMode(true, true, true, true));
        assertEquals(ConeMode.SOFTWARE, SpatialGain.coneMode(true, true, true, false), "OpenAL refused the cone");
        assertEquals(ConeMode.SOFTWARE, SpatialGain.coneMode(true, true, false, true),
                "a stereo buffer is not spatialised by OpenAL, so the volume fallback handles it");
    }

    @Test
    void axisChangeDetection() {
        assertFalse(SpatialGain.axisChanged(0, 0, -1, 0, 0, -1));
        assertTrue(SpatialGain.axisChanged(0, 0, -1, 0, 0, 1));
        assertTrue(SpatialGain.axisChanged(0, 0, -1, 0.1f, 0f, -0.995f), "about 6 degrees");
        assertFalse(SpatialGain.axisChanged(0, 0, -1, 0.001f, 0f, -0.9999995f), "far below a degree");
    }

    @Test
    void theHotPathAllocatesNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        float[] axis = new float[3];
        Falloff[] falloffs = Falloff.values();
        float sink = 0f;
        for (int i = 0; i < 20_000; i++) { // warm up
            sink += step(i, axis, falloffs);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 100_000; i++) {
            sink += step(i, axis, falloffs);
        }
        long used = bean.getThreadAllocatedBytes(tid) - before;
        assertTrue(sink != 0f);
        assertTrue(used < 4096, "allocated " + used + " bytes over 100000 spatial updates");
    }

    private static float step(int i, float[] axis, Falloff[] falloffs) {
        double t = i * 0.01;
        Directivity.directionFor(i % 360 - 180, 0f, axis);
        float f = SpatialGain.falloffGain(falloffs[i % falloffs.length], 0, 0, 0, t % 20, 1, 2, 16f);
        float c = SpatialGain.coneGain(CONE, axis[0], axis[1], axis[2], 0, 0, 0, t % 7, 1, -3);
        SpatialGain.facingAxis(Direction.NORTH, axis);
        boolean moved = SpatialGain.axisChanged(axis[0], axis[1], axis[2], 0, 0, 1);
        return SpatialGain.combine(f, c, moved ? 0.5f : 1f) + SpatialGain.coneMode(true, true, true, true).ordinal();
    }
}
