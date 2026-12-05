package net.acousticarchitect.tutorial;

/**
 * The walk cycle of an {@code entity} action that has a {@code to}: where along its path the entity is at an age, and
 * the limb swing that goes with it. The numbers are the game's own (a mob's limb speed is four times the blocks it
 * moved this tick, capped at 1, and its limb position is the sum of those speeds), so the legs step exactly as far as
 * the feet travel and a mob that stands still has no swing at all. Pure functions of the age: a replayed or
 * jumped-to step shows the same pose every time. Allocation-free.
 */
public final class WalkCycle {
    /** Limb swing per block walked: the game's factor between distance per tick and limb speed. */
    public static final float LIMB_PER_BLOCK = 4f;

    private WalkCycle() {
    }

    /** 0..1 along the path at {@code age} ticks of a walk that takes {@code walk} ticks: eases off and to a stop. */
    public static float progress(float age, float walk) {
        if (walk <= 0f) {
            return age >= 0f ? 1f : 0f;
        }
        float t = Math.max(0f, Math.min(1f, age / walk));
        return t * t * (3f - 2f * t);
    }

    /** Blocks per tick at {@code age} over a path {@code distance} blocks long; 0 before the start and at the end. */
    public static float velocity(float age, float walk, float distance) {
        if (walk <= 0f || age <= 0f || age >= walk) {
            return 0f;
        }
        float t = age / walk;
        return distance * 6f * t * (1f - t) / walk;
    }

    /** The model's limb swing amount, 0..1: 0 means standing (the walk animation is not applied at all). */
    public static float limbSpeed(float age, float walk, float distance) {
        return Math.min(1f, LIMB_PER_BLOCK * velocity(age, walk, distance));
    }

    /** The model's limb swing phase: grows with the distance walked so far, and stays put once the walk is over. */
    public static float limbPosition(float age, float walk, float distance) {
        return LIMB_PER_BLOCK * distance * progress(age, walk);
    }

    /** Length of the walk on the ground (height is ignored, as the game does for mobs that walk). */
    public static float distance(float x0, float z0, float x1, float z1) {
        float dx = x1 - x0, dz = z1 - z0;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    /** The yaw (degrees, 0 faces +z) of an entity walking from one point toward another. */
    public static float heading(float x0, float z0, float x1, float z1) {
        return (float) Math.toDegrees(Math.atan2(-(x1 - x0), z1 - z0));
    }
}
