package net.acousticarchitect.client.audio;

/**
 * Voxel ray walk (Amanatides-Woo) from the listener to a sound source that counts the sound-blocking cells between
 * them. Allocation-free; {@link Solids} is implemented over the client level by the mixer and by a grid in tests.
 */
public final class OcclusionRay {
    private OcclusionRay() {
    }

    /** Tells whether a block cell blocks sound. */
    public interface Solids {
        boolean blocksSound(int x, int y, int z);
    }

    /**
     * Counts blocking cells on the segment, not counting the cell of the start (the listener) or of the end (the
     * source), stopping once {@code limit} are found.
     */
    public static int count(Solids solids, double x0, double y0, double z0, double x1, double y1, double z1, int limit) {
        int x = floor(x0);
        int y = floor(y0);
        int z = floor(z0);
        int ex = floor(x1);
        int ey = floor(y1);
        int ez = floor(z1);
        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        int sx = Double.compare(dx, 0.0);
        int sy = Double.compare(dy, 0.0);
        int sz = Double.compare(dz, 0.0);
        double tDx = sx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
        double tDy = sy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
        double tDz = sz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
        double tMx = sx == 0 ? Double.POSITIVE_INFINITY : (sx > 0 ? (x + 1 - x0) : (x0 - x)) * tDx;
        double tMy = sy == 0 ? Double.POSITIVE_INFINITY : (sy > 0 ? (y + 1 - y0) : (y0 - y)) * tDy;
        double tMz = sz == 0 ? Double.POSITIVE_INFINITY : (sz > 0 ? (z + 1 - z0) : (z0 - z)) * tDz;
        int steps = Math.abs(ex - x) + Math.abs(ey - y) + Math.abs(ez - z);
        int found = 0;
        for (int i = 0; i < steps; i++) {
            if (tMx <= tMy && tMx <= tMz) {
                x += sx;
                tMx += tDx;
            } else if (tMy <= tMz) {
                y += sy;
                tMy += tDy;
            } else {
                z += sz;
                tMz += tDz;
            }
            if (i < steps - 1 && solids.blocksSound(x, y, z) && ++found >= limit) {
                return found;
            }
        }
        return found;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    /**
     * Occlusion amount in {@code [0, 1]} for a number of blocking cells: 0 for none, 0.6 for one wall, up to 1 for three
     * or more.
     */
    public static float amountFor(int blockingCells) {
        if (blockingCells <= 0) {
            return 0f;
        }
        return Math.min(1f, 0.6f + 0.2f * (blockingCells - 1));
    }

    /** Gain factor for an occlusion amount: 1 when clear, 0.5 (-6 dB) when fully occluded. */
    public static float gainFactor(float amount) {
        return 1f - 0.5f * amount;
    }

    /** One step of smoothing {@code current} toward {@code target}, at most {@code maxStep} per call. */
    public static float approach(float current, float target, float maxStep) {
        float d = target - current;
        if (d > maxStep) {
            return current + maxStep;
        }
        if (d < -maxStep) {
            return current - maxStep;
        }
        return target;
    }
}
