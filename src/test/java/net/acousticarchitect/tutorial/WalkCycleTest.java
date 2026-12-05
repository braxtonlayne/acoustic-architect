package net.acousticarchitect.tutorial;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

class WalkCycleTest {
    @Test
    void theWalkStartsAndEndsAtRest() {
        assertEquals(0f, WalkCycle.progress(-5f, 40f));
        assertEquals(0f, WalkCycle.progress(0f, 40f));
        assertEquals(0.5f, WalkCycle.progress(20f, 40f), 1.0e-6f);
        assertEquals(1f, WalkCycle.progress(40f, 40f));
        assertEquals(1f, WalkCycle.progress(1040f, 40f), "a walker carried over from an earlier step has arrived");
        float last = 0f;
        for (float age = 0f; age <= 40f; age += 0.25f) {
            float p = WalkCycle.progress(age, 40f);
            assertTrue(p >= last, "progress goes back at " + age);
            last = p;
        }
    }

    @Test
    void aMobThatStandsHasNoSwing() {
        // Before the walk, after it, and for a walk of no length: the model must not animate at all.
        assertEquals(0f, WalkCycle.limbSpeed(-1f, 40f, 3f));
        assertEquals(0f, WalkCycle.limbSpeed(0f, 40f, 3f));
        assertEquals(0f, WalkCycle.limbSpeed(40f, 40f, 3f));
        assertEquals(0f, WalkCycle.limbSpeed(500f, 40f, 3f));
        assertEquals(0f, WalkCycle.limbSpeed(20f, 40f, 0f));
        assertEquals(0f, WalkCycle.limbSpeed(20f, 0f, 3f));
        assertEquals(0f, WalkCycle.limbPosition(20f, 40f, 0f));
    }

    @Test
    void theLegsSwingWhileItWalksAndTheSwingFollowsTheSpeed() {
        float distance = 3f, walk = 40f;
        float mid = WalkCycle.limbSpeed(20f, walk, distance);
        assertTrue(mid > 0.2f, "a mob walking 3 blocks in 2 s visibly swings its legs, got " + mid);
        assertTrue(WalkCycle.limbSpeed(5f, walk, distance) < mid, "it eases off from rest");
        assertTrue(WalkCycle.limbSpeed(35f, walk, distance) < mid, "and eases to a stop");
        assertEquals(WalkCycle.LIMB_PER_BLOCK * WalkCycle.velocity(20f, walk, distance), mid, 1.0e-6f);
    }

    @Test
    void thePhaseGrowsWithTheDistanceWalkedAsInTheGame() {
        float distance = 4f, walk = 80f;
        assertEquals(0f, WalkCycle.limbPosition(0f, walk, distance));
        // The game adds the limb speed (4 x blocks moved this tick) to the phase every tick.
        assertEquals(4f * distance, WalkCycle.limbPosition(walk, walk, distance), 1.0e-5f);
        assertEquals(4f * distance, WalkCycle.limbPosition(walk + 300f, walk, distance), 1.0e-5f, "then it stays put");
        float last = -1f;
        for (int age = 0; age <= 80; age++) {
            float p = WalkCycle.limbPosition(age, walk, distance);
            assertTrue(p > last || age == 0 && p == 0f, "the phase must keep growing while it walks (tick " + age + ")");
            last = p;
        }
        // The phase's rate of change is the limb speed: legs neither slide nor run on the spot.
        for (float age = 4f; age < 76f; age += 4f) {
            float rate = (WalkCycle.limbPosition(age + 0.01f, walk, distance)
                    - WalkCycle.limbPosition(age - 0.01f, walk, distance)) / 0.02f;
            assertEquals(WalkCycle.limbSpeed(age, walk, distance), rate, 2.0e-3f, "at tick " + age);
        }
    }

    @Test
    void theSwingIsCappedLikeTheGames() {
        assertEquals(1f, WalkCycle.limbSpeed(5f, 10f, 12f), "a sprint across the stage still swings at most 1");
    }

    @Test
    void distanceAndHeading() {
        assertEquals(5f, WalkCycle.distance(1f, 1f, 4f, 5f), 1.0e-6f);
        assertEquals(0f, WalkCycle.heading(2f, 2f, 2f, 6f), 1.0e-4f, "walking toward +z faces yaw 0");
        assertEquals(-90f, WalkCycle.heading(2f, 2f, 6f, 2f), 1.0e-4f, "walking toward +x");
        assertEquals(180f, Math.abs(WalkCycle.heading(2f, 6f, 2f, 2f)), 1.0e-4f, "walking toward -z");
        assertEquals(90f, WalkCycle.heading(6f, 2f, 2f, 2f), 1.0e-4f, "walking toward -x");
    }

    @Test
    void aFrameOfWalkingAllocatesNothing() {
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        float sink = 0f;
        long before = 0L;
        int calls = 50_000;
        for (int pass = 0; pass < 2; pass++) {
            before = bean.getThreadAllocatedBytes(thread);
            for (int i = 0; i < calls; i++) {
                float age = i % 90;
                float d = WalkCycle.distance(1.5f, 6.5f, 1.5f, 4.5f);
                sink += WalkCycle.progress(age, 40f) + WalkCycle.limbSpeed(age, 40f, d)
                        + WalkCycle.limbPosition(age, 40f, d) + WalkCycle.heading(1.5f, 6.5f, 1.5f, 4.5f);
            }
        }
        long perCall = (bean.getThreadAllocatedBytes(thread) - before) / calls;
        assertEquals(0L, perCall, "walk cycle math allocated (sink " + sink + ")");
    }
}
