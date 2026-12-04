package net.acousticarchitect.client.audio;

/** Per-play random variation of pitch and volume (spec 3.3), with the engine's clamps. */
public final class Jitter {
    private Jitter() {
    }

    /** {@code base +/- variance}, uniformly, clamped to the engine's 0.5..2 pitch range. {@code r} is in [0, 1). */
    public static float pitch(float base, float variance, float r) {
        float v = base + (r * 2f - 1f) * variance;
        return Math.min(2f, Math.max(0.5f, v));
    }

    /** {@code volume * (1 +/- variance)}, clamped to the cue range 0..2. {@code r} is in [0, 1). */
    public static float volume(float volume, float variance, float r) {
        float v = volume * (1f + (r * 2f - 1f) * variance);
        return Math.min(2f, Math.max(0f, v));
    }
}
