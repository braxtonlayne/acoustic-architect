package net.acousticarchitect.core.spatial;

/**
 * Velocity of something sampled once per game tick (a listener's camera, the entity a sound follows), from the
 * change of its position. Allocation-free. The first sample, and any jump longer than {@link #TELEPORT_BLOCKS} in one
 * tick (a teleport, a dimension change), reads as standing still rather than as a burst of speed.
 */
public final class VelocityTracker {
    /** Seconds per game tick. */
    public static final double TICK_SECONDS = 0.05;
    /** A move longer than this in one tick is a teleport (normal movement, even elytra flight, stays well under). */
    public static final double TELEPORT_BLOCKS = 8.0;

    private double px;
    private double py;
    private double pz;
    private boolean seen;
    private double vx;
    private double vy;
    private double vz;

    /** Records this tick's position and updates the velocity. */
    public void sample(double x, double y, double z) {
        if (!seen || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            vx = 0;
            vy = 0;
            vz = 0;
        } else {
            double dx = x - px;
            double dy = y - py;
            double dz = z - pz;
            if (dx * dx + dy * dy + dz * dz > TELEPORT_BLOCKS * TELEPORT_BLOCKS) {
                vx = 0;
                vy = 0;
                vz = 0;
            } else {
                vx = dx / TICK_SECONDS;
                vy = dy / TICK_SECONDS;
                vz = dz / TICK_SECONDS;
            }
        }
        px = x;
        py = y;
        pz = z;
        seen = Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    /** Forgets the last position: the next sample reads as standing still. */
    public void reset() {
        seen = false;
        vx = 0;
        vy = 0;
        vz = 0;
    }

    public double vx() {
        return vx;
    }

    public double vy() {
        return vy;
    }

    public double vz() {
        return vz;
    }
}
