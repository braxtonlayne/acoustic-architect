package net.acousticarchitect.core.spatial;

import java.util.function.LongSupplier;
import net.acousticarchitect.core.zone.ZoneShape;

/**
 * Picks random points for SCATTER cues. Everything is allocation-free: the point is written into a caller-supplied
 * {@code double[3]}, randomness comes from a {@link LongSupplier} (a cached instance, not a lambda per call), and
 * rejection sampling is bounded, falling back to the shape's center.
 */
public final class ScatterPoint {
    /** Rejection-sampling attempts before falling back to the center. */
    public static final int MAX_ATTEMPTS = 24;

    private ScatterPoint() {
    }

    /** A uniform double in [0, 1) from the supplier's next long. */
    public static double unit(LongSupplier rng) {
        return (rng.getAsLong() >>> 11) * 0x1.0p-53;
    }

    /** Writes a uniformly distributed point inside {@code shape} into {@code out[0..2]}. */
    public static void inShape(ZoneShape shape, LongSupplier rng, double[] out) {
        if (shape instanceof ZoneShape.Box b) {
            double x0 = b.min().getX();
            double y0 = b.min().getY();
            double z0 = b.min().getZ();
            out[0] = x0 + unit(rng) * (b.max().getX() + 1.0 - x0);
            out[1] = y0 + unit(rng) * (b.max().getY() + 1.0 - y0);
            out[2] = z0 + unit(rng) * (b.max().getZ() + 1.0 - z0);
        } else if (shape instanceof ZoneShape.Sphere s) {
            inBall(s.center().x, s.center().y, s.center().z, s.radius(), rng, out);
        } else if (shape instanceof ZoneShape.Cylinder c) {
            double r = c.radius();
            double cx = c.center().x;
            double cz = c.center().z;
            double y = c.bottomY() + unit(rng) * ((double) c.topY() - c.bottomY());
            out[0] = cx;
            out[1] = (c.bottomY() + (double) c.topY()) * 0.5;
            out[2] = cz;
            for (int i = 0; i < MAX_ATTEMPTS; i++) {
                double dx = (unit(rng) * 2.0 - 1.0) * r;
                double dz = (unit(rng) * 2.0 - 1.0) * r;
                if (dx * dx + dz * dz <= r * r) {
                    out[0] = cx + dx;
                    out[1] = y;
                    out[2] = cz + dz;
                    return;
                }
            }
        } else if (shape instanceof ZoneShape.FloodRoom f) {
            inRoom(f, rng, out);
        }
    }

    /** Writes a uniformly distributed point within {@code radius} of (cx, cy, cz) into {@code out[0..2]}. */
    public static void aroundPoint(double cx, double cy, double cz, double radius, LongSupplier rng, double[] out) {
        inBall(cx, cy, cz, radius, rng, out);
    }

    private static void inBall(double cx, double cy, double cz, double r, LongSupplier rng, double[] out) {
        out[0] = cx;
        out[1] = cy;
        out[2] = cz;
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            double dx = (unit(rng) * 2.0 - 1.0) * r;
            double dy = (unit(rng) * 2.0 - 1.0) * r;
            double dz = (unit(rng) * 2.0 - 1.0) * r;
            if (dx * dx + dy * dy + dz * dz <= r * r) {
                out[0] = cx + dx;
                out[1] = cy + dy;
                out[2] = cz + dz;
                return;
            }
        }
    }

    /** A uniformly random filled block of the room, then a uniform point inside that block. */
    private static void inRoom(ZoneShape.FloodRoom f, LongSupplier rng, double[] out) {
        int k = (int) (unit(rng) * f.blockCount());
        int index = -1;
        for (int w = 0; w < f.bitWords(); w++) {
            long word = f.bitWord(w);
            int n = Long.bitCount(word);
            if (k < n) {
                for (int i = 0; i < k; i++) {
                    word &= word - 1L;
                }
                index = (w << 6) + Long.numberOfTrailingZeros(word);
                break;
            }
            k -= n;
        }
        if (index < 0) {
            out[0] = f.minX() + f.sizeX() * 0.5;
            out[1] = f.minY() + f.sizeY() * 0.5;
            out[2] = f.minZ() + f.sizeZ() * 0.5;
            return;
        }
        int x = index % f.sizeX();
        int rest = index / f.sizeX();
        int z = rest % f.sizeZ();
        int y = rest / f.sizeZ();
        out[0] = f.minX() + x + unit(rng);
        out[1] = f.minY() + y + unit(rng);
        out[2] = f.minZ() + z + unit(rng);
    }
}
