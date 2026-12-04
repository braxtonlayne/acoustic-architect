package net.acousticarchitect.client.audio;

/** Redstone analog power (1..15) to pitch / volume mapping for {@code REDSTONE_ANALOG} cues. */
public final class AnalogMap {
    public static final int MIN_POWER = 1;
    public static final int MAX_POWER = 15;
    public static final float MIN_PITCH = 0.5f;
    public static final float MAX_PITCH = 2.0f;

    private AnalogMap() {
    }

    /** Position of {@code power} in {@code [0, 1]}: power 1 is 0, power 15 is 1 (clamped). */
    public static float fraction(int power) {
        int p = Math.min(Math.max(power, MIN_POWER), MAX_POWER);
        return (p - MIN_POWER) / (float) (MAX_POWER - MIN_POWER);
    }

    /** Linear pitch: power 1 gives 0.5, power 15 gives 2.0. */
    public static float pitch(int power) {
        return MIN_PITCH + (MAX_PITCH - MIN_PITCH) * fraction(power);
    }

    /** Linear volume: power 1 gives 0, power 15 gives the cue's own volume. */
    public static float volume(int power, float cueVolume) {
        return cueVolume * fraction(power);
    }
}
