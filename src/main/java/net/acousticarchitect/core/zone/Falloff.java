package net.acousticarchitect.core.zone;

/**
 * How a positional sound's gain falls off with distance. Saved by name (unknown or missing = {@link #LINEAR}), sent by
 * ordinal: append new constants at the end only.
 */
public enum Falloff {
    /** {@code 1 - d/a}: the classic linear ramp (today's behavior). */
    LINEAR,
    /** The same ramp shaped with smoothstep: gentle near the source and near the edge. */
    SMOOTH,
    /** Full gain until 90% of the distance, then a linear ramp to silence at the edge. */
    FLAT;

    /** Gain 0..1 at {@code distance} for an attenuation distance of {@code attenuationDistance}. Allocation-free. */
    public float gainAt(float distance, float attenuationDistance) {
        if (!(attenuationDistance > 0f)) {
            return distance <= 0f ? 1f : 0f;
        }
        if (!(distance > 0f)) {
            return 1f;
        }
        switch (this) {
            case SMOOTH -> {
                float s = distance / attenuationDistance;
                if (s >= 1f) {
                    return 0f;
                }
                return 1f - s * s * (3f - 2f * s);
            }
            case FLAT -> {
                float knee = 0.9f * attenuationDistance;
                if (distance <= knee) {
                    return 1f;
                }
                if (distance >= attenuationDistance) {
                    return 0f;
                }
                return (attenuationDistance - distance) / (attenuationDistance - knee);
            }
            default -> {
                return Math.max(0f, 1f - distance / attenuationDistance);
            }
        }
    }

    /** The constant called {@code name}, or {@link #LINEAR} for a missing or unknown name. */
    public static Falloff byName(String name) {
        for (Falloff f : values()) {
            if (f.name().equals(name)) {
                return f;
            }
        }
        return LINEAR;
    }
}
