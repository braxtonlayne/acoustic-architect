package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.acousticarchitect.core.spatial.Doppler;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.MovingSource;
import net.acousticarchitect.core.spatial.PathPoint;
import net.acousticarchitect.core.spatial.VelocityTracker;
import org.junit.jupiter.api.Test;

/** Wave J runtime: a sound moving along its route (time to position), the anchor and listener velocity, Doppler. */
class MotionRuntimeTest {
    private static final double EPS = 1e-9;

    private static MotionPath path(MotionPath.Mode mode, float speed, float... xyz) {
        List<PathPoint> pts = new ArrayList<>();
        for (int i = 0; i < xyz.length; i += 3) {
            pts.add(new PathPoint(xyz[i], xyz[i + 1], xyz[i + 2]));
        }
        return new MotionPath(pts, speed, mode);
    }

    private static void ticks(MovingSource s, int n) {
        for (int i = 0; i < n; i++) {
            s.tick();
        }
    }

    @Test
    void onceMovesFromTheAnchorAndHoldsAtTheEnd() {
        MovingSource s = new MovingSource();
        s.start(path(MotionPath.Mode.ONCE, 2f, 0, 1, 0, 4, 1, 0), 0f, 10, 64, 20);
        assertEquals(10, s.x(), EPS);
        assertEquals(65, s.y(), EPS);
        assertEquals(2, s.vx(), EPS);
        assertTrue(s.moving());
        ticks(s, 20); // 1 s at 2 blocks/s
        assertEquals(1.0, s.seconds(), EPS);
        assertEquals(12, s.x(), EPS);
        assertEquals(20, s.z(), EPS);
        ticks(s, 100); // long past the end: holds at the last point, still
        assertEquals(14, s.x(), EPS);
        assertEquals(0, s.vx(), EPS);
    }

    @Test
    void loopReturnsToTheStartAndPingPongReverses() {
        MovingSource loop = new MovingSource();
        // a 4x4 square, 16 blocks round at 4 blocks/s: 4 s (80 ticks) per circuit
        loop.start(path(MotionPath.Mode.LOOP, 4f, 0, 0, 0, 4, 0, 0, 4, 0, 4, 0, 0, 4), 0f, 0, 0, 0);
        ticks(loop, 30); // 1.5 s: 6 blocks, 2 along the second side
        assertEquals(4, loop.x(), EPS);
        assertEquals(2, loop.z(), EPS);
        assertEquals(4, loop.vz(), EPS);
        ticks(loop, 50); // 4 s: back at the start
        assertEquals(0, loop.x(), 1e-6);
        assertEquals(0, loop.z(), 1e-6);
        ticks(loop, 70); // 7.5 s: 2 blocks along the closing side (0,0,4) -> (0,0,0)
        assertEquals(0, loop.x(), 1e-6);
        assertEquals(2, loop.z(), 1e-6);
        assertEquals(-4, loop.vz(), EPS);

        MovingSource pp = new MovingSource();
        pp.start(path(MotionPath.Mode.PING_PONG, 2f, 0, 0, 0, 4, 0, 0), 0f, 0, 0, 0);
        ticks(pp, 20);
        assertEquals(2, pp.x(), EPS);
        assertEquals(2, pp.vx(), EPS);
        ticks(pp, 40); // 3 s: out 4 blocks, 2 back
        assertEquals(2, pp.x(), EPS);
        assertEquals(-2, pp.vx(), EPS);
    }

    @Test
    void stationaryPathStaysOnItsAnchor() {
        MovingSource s = new MovingSource();
        s.start(MotionPath.NONE, 1f, 3.5, 70, -2.5);
        ticks(s, 40);
        assertFalse(s.moving());
        assertTrue(s.dopplerOn());
        assertEquals(3.5, s.x(), EPS);
        assertEquals(-2.5, s.z(), EPS);
        assertEquals(0, s.vx(), EPS);
    }

    @Test
    void anEditKeepsTheTimeAndAnEntityAnchorAddsItsVelocity() {
        MovingSource s = new MovingSource();
        s.start(path(MotionPath.Mode.ONCE, 1f, 0, 0, 0, 10, 0, 0), 0f, 0, 0, 0);
        ticks(s, 40);
        assertEquals(2, s.x(), EPS);
        s.configure(path(MotionPath.Mode.ONCE, 1f, 0, 0, 0, 0, 0, 10), 2f);
        assertEquals(2, s.z(), EPS, "the edited route continues from the elapsed time");
        assertEquals(0, s.x(), EPS);
        assertEquals(2f, s.doppler());

        MovingSource riding = new MovingSource();
        riding.start(MotionPath.NONE, 1f, 0, 0, 0);
        riding.followAnchor(0, 0, 0);
        riding.tick();
        assertEquals(0, riding.vx(), EPS, "the first sample is at rest");
        riding.followAnchor(0.25, 0, 0); // 0.25 blocks per tick = 5 blocks/s
        riding.tick();
        assertEquals(5, riding.vx(), 1e-6);
        assertEquals(0.25, riding.x(), EPS);
        riding.followAnchor(100, 0, 0); // a teleport: no burst of speed
        riding.tick();
        assertEquals(0, riding.vx(), EPS);
        riding.followAnchor(100.5, 0, 0);
        riding.stopFollowing();
        riding.tick();
        assertEquals(0, riding.vx(), EPS, "a lost entity stops moving the sound");
        assertEquals(100.5, riding.x(), EPS);
    }

    @Test
    void dopplerFactorIsClampedAndNanIsOff() {
        MovingSource s = new MovingSource();
        s.start(MotionPath.NONE, Float.NaN, 0, 0, 0);
        assertFalse(s.dopplerOn());
        s.configure(MotionPath.NONE, 9f);
        assertEquals(Doppler.MAX_FACTOR, s.doppler());
        s.configure(MotionPath.NONE, -1f);
        assertFalse(s.dopplerOn());
        s.configure(null, 1f);
        assertFalse(s.moving());
    }

    @Test
    void velocityTrackerReadsTicksAndIgnoresTeleports() {
        VelocityTracker t = new VelocityTracker();
        t.sample(0, 0, 0);
        assertEquals(0, t.vx(), EPS);
        t.sample(0, 0.1, -0.2);
        assertEquals(2, t.vy(), 1e-9);
        assertEquals(-4, t.vz(), 1e-9);
        t.sample(0, 50, 0);
        assertEquals(0, t.vy(), EPS);
        t.sample(Double.NaN, 0, 0);
        assertEquals(0, t.vx(), EPS);
        t.sample(1, 50, 0);
        assertEquals(0, t.vx(), EPS, "after a non-finite sample the next one starts at rest");
        t.reset();
        t.sample(5, 5, 5);
        assertEquals(0, t.vx(), EPS);
    }

    @Test
    void relativeVelocityScalesSubtractsAndClamps() {
        double[] out = new double[3];
        Doppler.relativeVelocity(10, 0, 0, 0, 0, 0, 0f, out);
        assertEquals(0, out[0], EPS, "factor 0 is off");
        Doppler.relativeVelocity(10, 0, 0, 0, 0, 0, Float.NaN, out);
        assertEquals(0, out[0], EPS);
        Doppler.relativeVelocity(10, 2, 0, 4, 2, 0, 2f, out);
        assertEquals(12, out[0], EPS);
        assertEquals(0, out[1], EPS);
        Doppler.relativeVelocity(10, 0, 0, 0, 0, 0, 40f, out);
        assertEquals(40, out[0], EPS, "factor clamps to 4");
        Doppler.relativeVelocity(300, 0, 300, 0, 0, 0, 4f, out);
        assertEquals(Doppler.MAX_RELATIVE_SPEED, Math.hypot(out[0], out[2]), 1e-6, "length clamps");
        Doppler.relativeVelocity(Double.POSITIVE_INFINITY, 0, 0, 0, 0, 0, 1f, out);
        assertEquals(0, out[0], EPS);
    }

    @Test
    void approachSpeedAndPitchFollowTheDirection() {
        // source at x=-20 moving +x at 10 b/s toward a listener at the origin
        double a = Doppler.approachSpeed(-20, 0, 0, 10, 0, 0, 0, 0, 0);
        assertEquals(10, a, EPS);
        assertEquals(343f / 333f, Doppler.pitchFactor(a), 1e-6f);
        assertTrue(Doppler.pitchFactor(a) > 1f);
        double away = Doppler.approachSpeed(20, 0, 0, 10, 0, 0, 0, 0, 0);
        assertEquals(-10, away, EPS);
        assertTrue(Doppler.pitchFactor(away) < 1f);
        assertEquals(0, Doppler.approachSpeed(0, 10, 0, 10, 0, 0, 0, 0, 0), EPS, "passing sideways: no shift");
        assertEquals(0, Doppler.approachSpeed(1, 1, 1, 10, 0, 0, 1, 1, 1), EPS, "at the listener: no shift");
        assertEquals(2f, Doppler.pitchFactor(1e9), 1e-6f, "capped at half the speed of sound");
        assertEquals(1f, Doppler.pitchFactor(Double.NaN));
    }

    @Test
    void passingSoundRisesThenFallsInPitch() {
        MovingSource s = new MovingSource();
        // anchor at x=-30, travels 60 blocks along +x at 10 b/s past a listener at the origin
        s.start(path(MotionPath.Mode.ONCE, 10f, 0, 0, 0, 60, 0, 0), 1f, -30, 0, 0);
        VelocityTracker listener = new VelocityTracker();
        double[] rel = new double[3];
        float first = 0f;
        float last = 0f;
        for (int i = 0; i < 110; i++) {
            s.tick();
            listener.sample(0, 0, 0.5);
            Doppler.relativeVelocity(s.vx(), s.vy(), s.vz(), listener.vx(), listener.vy(), listener.vz(), s.doppler(), rel);
            float p = Doppler.pitchFactor(Doppler.approachSpeed(s.x(), s.y(), s.z(), rel[0], rel[1], rel[2], 0, 0, 0.5));
            if (i == 5) {
                first = p;
            }
            if (i == 100) {
                last = p;
            }
        }
        assertTrue(first > 1.02f, "approaching: " + first);
        assertTrue(last < 0.98f, "receding: " + last);
        s.tick();
        ticks(s, 20);
        assertEquals(30, s.x(), EPS);
        assertEquals(0, s.vx(), EPS, "a finished ONCE route is still");
    }

    @Test
    void syncedElapsedTicksCountFromTheAnchor() {
        assertEquals(0L, MovingSource.syncedElapsedTicks(1000L, 0L), "no anchor: start at 0");
        assertEquals(0L, MovingSource.syncedElapsedTicks(900L, 1000L), "clock behind the anchor: 0");
        assertEquals(0L, MovingSource.syncedElapsedTicks(1000L, 1000L));
        assertEquals(250L, MovingSource.syncedElapsedTicks(1250L, 1000L));
        assertEquals(Long.MAX_VALUE - 1, MovingSource.syncedElapsedTicks(Long.MAX_VALUE, 1L));
    }

    @Test
    void playersJoiningAtDifferentTimesShareTheRoutePoint() {
        long anchor = 5_000L;
        // a 4x4 square LOOP at 4 b/s (80 ticks a circuit); A joins at tick 5 030, B at 5 517
        MotionPath square = path(MotionPath.Mode.LOOP, 4f, 0, 0, 0, 4, 0, 0, 4, 0, 4, 0, 0, 4);
        MovingSource a = new MovingSource();
        a.start(square, 0f, 10, 64, 10);
        a.setElapsedTicks(MovingSource.syncedElapsedTicks(5_030L, anchor));
        MovingSource b = new MovingSource();
        b.start(square, 0f, 10, 64, 10);
        b.setElapsedTicks(MovingSource.syncedElapsedTicks(5_517L, anchor));
        ticks(a, 5_517 - 5_030); // A keeps playing until B joins
        assertEquals(a.x(), b.x(), 1e-6);
        assertEquals(a.z(), b.z(), 1e-6);
        assertEquals(a.vx(), b.vx(), 1e-9);
        ticks(a, 13);
        ticks(b, 13);
        assertEquals(a.x(), b.x(), 1e-6);
        assertEquals(a.z(), b.z(), 1e-6);
        // ONCE clamps: joining long after the end puts the sound at the last point, still
        MovingSource late = new MovingSource();
        late.start(path(MotionPath.Mode.ONCE, 2f, 0, 0, 0, 6, 0, 0), 0f, 0, 0, 0);
        late.setElapsedTicks(MovingSource.syncedElapsedTicks(anchor + 10_000L, anchor));
        assertEquals(6, late.x(), EPS);
        assertEquals(0, late.vx(), EPS);
    }

    @Test
    void everyRouteModeHasAHudKey() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/acoustic_architect/lang/en_us.json"),
                StandardCharsets.UTF_8);
        for (MotionPath.Mode m : MotionPath.Mode.values()) {
            String key = "\"hud.acoustic_architect.motion.mode." + m.name().toLowerCase(Locale.ROOT) + "\"";
            assertTrue(lang.contains(key), "missing " + key);
        }
    }

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    @Test
    void perTickMotionAndDopplerAllocateNothing() {
        MovingSource s = new MovingSource();
        s.start(path(MotionPath.Mode.LOOP, 6f, 0, 0, 0, 8, 2, 0, 8, 2, 8, 0, 0, 8, -3, 1, 4), 1.5f, 100, 64, -40);
        VelocityTracker listener = new VelocityTracker();
        double[] rel = new double[3];
        int iterations = 200_000;
        double sink = 0;
        for (int round = 0; round < 3; round++) {
            long probe = allocated();
            long overhead = allocated() - probe;
            long before = allocated();
            for (int i = 0; i < iterations; i++) {
                s.followAnchor(100 + (i & 7) * 0.1, 64, -40);
                s.tick();
                listener.sample(i * 0.01 % 4, 65, -38);
                Doppler.relativeVelocity(s.vx(), s.vy(), s.vz(), listener.vx(), listener.vy(), listener.vz(),
                        s.doppler(), rel);
                double a = Doppler.approachSpeed(s.x(), s.y(), s.z(), rel[0], rel[1], rel[2], 0, 65, -38);
                sink += Doppler.pitchFactor(a) + s.x();
                if ((i & 1023) == 0) {
                    s.setElapsedTicks(0);
                }
            }
            long bytes = allocated() - before - overhead;
            if (round == 2) {
                assertTrue(bytes < 1024, "allocated " + bytes + " bytes over " + iterations + " ticks");
            }
        }
        assertTrue(Double.isFinite(sink));
    }
}
