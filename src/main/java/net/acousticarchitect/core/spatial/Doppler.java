package net.acousticarchitect.core.spatial;

/**
 * Doppler math for a moving sound, in blocks (= metres) and seconds. Pure and allocation-free.
 *
 * <p>OpenAL's model (AL 1.1, section 3.5.2) shifts a source's pitch by
 * {@code (SS - DF * vls) / (SS - DF * vss)}, where {@code vls} and {@code vss} are the listener's and the source's
 * speeds along the source-to-listener line. The mod leaves OpenAL's listener at rest (so vanilla sounds, which never
 * move, are never shifted) and gives each of its own Doppler sources the velocity <em>relative to the listener</em>,
 * scaled by its own Doppler factor (OpenAL's factor is global, the mod's is per zone/binding). That is the formula with
 * {@code vls = 0} and {@code vss' = DF * (vss - vls)}: the same shift as the full model to first order in v/SS, and
 * exact when only the source moves.
 */
public final class Doppler {
    /** Speed of sound in blocks per second (a block is a metre). */
    public static final float SPEED_OF_SOUND = 343f;
    /**
     * Largest relative speed handed to OpenAL, after the factor: half the speed of sound, so the pitch stays within
     * roughly 0.67x (receding) .. 2x (approaching) even for a factor-4 sound passing an elytra flyer.
     */
    public static final double MAX_RELATIVE_SPEED = SPEED_OF_SOUND * 0.5;
    /** Largest Doppler factor (matches {@code AcousticZone.MAX_DOPPLER}). */
    public static final float MAX_FACTOR = 4f;

    private Doppler() {
    }

    /** True when {@code factor} turns Doppler on (positive and not NaN). */
    public static boolean enabled(float factor) {
        return factor > 0f;
    }

    /**
     * Writes the velocity to give the OpenAL source into {@code out[0..2]}: (source velocity - listener velocity) times
     * {@code factor} (clamped to 0..{@link #MAX_FACTOR}), with its length clamped to {@link #MAX_RELATIVE_SPEED}.
     * A factor of 0 (or NaN) and non-finite inputs give zero.
     */
    public static void relativeVelocity(double svx, double svy, double svz, double lvx, double lvy, double lvz,
                                        float factor, double[] out) {
        out[0] = 0;
        out[1] = 0;
        out[2] = 0;
        if (!enabled(factor)) {
            return;
        }
        double f = Math.min(factor, MAX_FACTOR);
        double x = (svx - lvx) * f;
        double y = (svy - lvy) * f;
        double z = (svz - lvz) * f;
        double len2 = x * x + y * y + z * z;
        if (!Double.isFinite(len2)) {
            return;
        }
        if (len2 > MAX_RELATIVE_SPEED * MAX_RELATIVE_SPEED) {
            double k = MAX_RELATIVE_SPEED / Math.sqrt(len2);
            x *= k;
            y *= k;
            z *= k;
        }
        out[0] = x;
        out[1] = y;
        out[2] = z;
    }

    /**
     * Speed (blocks per second) at which a source at (sx, sy, sz) moving with velocity (vx, vy, vz) closes in on a
     * listener at (lx, ly, lz): positive while approaching, negative while receding, 0 when they coincide.
     */
    public static double approachSpeed(double sx, double sy, double sz, double vx, double vy, double vz,
                                       double lx, double ly, double lz) {
        double dx = lx - sx;
        double dy = ly - sy;
        double dz = lz - sz;
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!(d > 1e-6)) {
            return 0;
        }
        double s = (vx * dx + vy * dy + vz * dz) / d;
        return Double.isFinite(s) ? s : 0;
    }

    /**
     * The pitch multiplier OpenAL applies for a source closing in at {@code approachSpeed} (already scaled by the
     * factor, as {@link #relativeVelocity} produces) on a listener at rest: {@code SS / (SS - approach)}. Above 1 while
     * approaching, below 1 while receding.
     */
    public static float pitchFactor(double approachSpeed) {
        double a = Math.max(-MAX_RELATIVE_SPEED, Math.min(MAX_RELATIVE_SPEED, approachSpeed));
        if (!Double.isFinite(a)) {
            return 1f;
        }
        return (float) (SPEED_OF_SOUND / (SPEED_OF_SOUND - a));
    }
}
