package net.acousticarchitect.core.spatial;

import io.netty.handler.codec.DecoderException;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * A route a sound travels along, so it can move through the world (a train, a patrolling ghost, a drifting hum).
 *
 * <p>Points are <b>relative</b> to the owner's anchor: a zone's anchor is its shape's minimum corner, a block
 * binding's anchor is the block position, an entity binding's anchor is the entity's position. Because nothing
 * absolute is stored, a zone pack placed at an offset needs no change here (the owner moves, the path follows).
 *
 * <p>The sound moves at {@code speed} blocks per second along the polyline through {@code points}:
 * <ul>
 *   <li>{@link Mode#ONCE}: from the first to the last point, then stays at the last (velocity 0).</li>
 *   <li>{@link Mode#LOOP}: a closed circuit; after the last point it travels the closing segment back to the first
 *       point and starts over, so it never jumps.</li>
 *   <li>{@link Mode#PING_PONG}: first to last, then back to first, forever.</li>
 * </ul>
 * No points ({@link #NONE}) means stationary (position and velocity are zero). One point, or points all at one spot,
 * is a fixed offset (velocity zero).
 *
 * <p><b>Precomputed lengths.</b> The compact constructor stores the points in a private immutable {@link List}
 * implementation ({@code Route}) that also holds the cumulative segment lengths, including the closing segment. A
 * record cannot declare extra instance fields, but its list component can carry them: the work happens once per
 * construction (an edit or a decode, never a playback tick), and {@link #positionAt}/{@link #velocityAt} then only
 * read two arrays: no square roots, no allocation. {@code Route} is an {@link AbstractList}, so {@code equals} and
 * {@code hashCode} still match any other list of the same points.
 *
 * @param points up to {@link #MAX_POINTS}
 * @param speed  blocks per second, {@link #MIN_SPEED}..{@link #MAX_SPEED}
 * @param mode   what happens at the end of the route
 */
public record MotionPath(List<PathPoint> points, float speed, Mode mode) {
    public static final int MAX_POINTS = 16;
    public static final float MIN_SPEED = 0.1f;
    public static final float MAX_SPEED = 40f;
    public static final float DEFAULT_SPEED = 2f;
    /** Largest absolute coordinate of a point, in blocks. */
    public static final float MAX_COORD = 512f;

    /** What happens at the end of the route. Sent by ordinal: append only. */
    public enum Mode { ONCE, LOOP, PING_PONG }

    /** Stationary: today's behavior. */
    public static final MotionPath NONE = new MotionPath(List.of(), DEFAULT_SPEED, Mode.ONCE);

    public MotionPath {
        Objects.requireNonNull(points, "points");
        Objects.requireNonNull(mode, "mode");
        points = Route.of(points);
    }

    /** True when there is nothing to move along. */
    public boolean isStationary() {
        return points.isEmpty();
    }

    /** Length of the route in blocks (for LOOP including the closing segment; one way for PING_PONG). */
    public double totalLength() {
        Route r = (Route) points;
        return r.length(mode == Mode.LOOP);
    }

    /**
     * Writes the position {@code seconds} after the start, relative to the anchor, into {@code out[0..2]}.
     * Allocation-free. Negative or NaN time counts as 0; for ONCE, any time past the end gives the last point.
     */
    public void positionAt(double seconds, double[] out) {
        eval(seconds, out, false);
    }

    /**
     * Writes the velocity (blocks per second) at that time into {@code out[0..2]}; zero when stationary, when the
     * route has no length, or once a ONCE route has arrived. Allocation-free.
     */
    public void velocityAt(double seconds, double[] out) {
        eval(seconds, out, true);
    }

    private void eval(double seconds, double[] out, boolean velocity) {
        Route r = (Route) points;
        int n = r.pts.length;
        out[0] = 0;
        out[1] = 0;
        out[2] = 0;
        if (n == 0) {
            return;
        }
        if (!velocity) {
            PathPoint first = r.pts[0];
            out[0] = first.x();
            out[1] = first.y();
            out[2] = first.z();
        }
        boolean loop = mode == Mode.LOOP;
        double total = r.length(loop);
        if (n == 1 || !(total > 1e-9)) {
            return;
        }
        double d = seconds > 0 ? seconds * speed : 0;
        if (!Double.isFinite(d)) {
            d = mode == Mode.ONCE ? total : 0;
        }
        double s;
        boolean reverse = false;
        boolean finished = false;
        switch (mode) {
            case ONCE -> {
                if (d >= total) {
                    s = total;
                    finished = true;
                } else {
                    s = d;
                }
            }
            case LOOP -> s = d % total;
            default -> {
                double m = d % (2 * total);
                if (m > total) {
                    s = 2 * total - m;
                    reverse = true;
                } else {
                    s = m;
                }
            }
        }
        double[] cum = r.cum;
        int segs = loop ? n : n - 1;
        int seg = -1;
        for (int i = 0; i < segs; i++) {
            if (cum[i + 1] - cum[i] <= 0) {
                continue;
            }
            seg = i;
            if (s < cum[i + 1]) {
                break;
            }
        }
        if (seg < 0) {
            return;
        }
        PathPoint a = r.pts[seg];
        PathPoint b = r.pts[seg + 1 == n ? 0 : seg + 1];
        double len = cum[seg + 1] - cum[seg];
        if (velocity) {
            if (finished) {
                return;
            }
            double k = speed / len * (reverse ? -1 : 1);
            out[0] = ((double) b.x() - a.x()) * k;
            out[1] = ((double) b.y() - a.y()) * k;
            out[2] = ((double) b.z() - a.z()) * k;
        } else {
            double t = (s - cum[seg]) / len;
            t = t < 0 ? 0 : Math.min(t, 1);
            out[0] = a.x() + ((double) b.x() - a.x()) * t;
            out[1] = a.y() + ((double) b.y() - a.y()) * t;
            out[2] = a.z() + ((double) b.z() - a.z()) * t;
        }
    }

    /**
     * Copy with at most {@link #MAX_POINTS} points, every coordinate finite and within +-{@link #MAX_COORD} (NaN
     * becomes 0), speed in range (NaN becomes the default). A path without points is {@link #NONE}.
     */
    public MotionPath sanitized() {
        if (points.isEmpty()) {
            return NONE;
        }
        int n = Math.min(points.size(), MAX_POINTS);
        boolean clean = n == points.size();
        for (int i = 0; clean && i < n; i++) {
            PathPoint p = points.get(i);
            clean = coord(p.x()) == p.x() && coord(p.y()) == p.y() && coord(p.z()) == p.z();
        }
        float sp = Float.isNaN(speed) ? DEFAULT_SPEED : CoreCodec.clamp(speed, MIN_SPEED, MAX_SPEED);
        if (clean && sp == speed) {
            return this;
        }
        List<PathPoint> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            PathPoint p = points.get(i);
            out.add(new PathPoint(coord(p.x()), coord(p.y()), coord(p.z())));
        }
        return new MotionPath(out, sp, mode);
    }

    private static float coord(float v) {
        return Float.isNaN(v) ? 0f : CoreCodec.clamp(v, -MAX_COORD, MAX_COORD);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(points.size());
        for (int i = 0; i < points.size(); i++) {
            PathPoint p = points.get(i);
            buf.writeFloat(p.x());
            buf.writeFloat(p.y());
            buf.writeFloat(p.z());
        }
        buf.writeFloat(speed);
        CoreCodec.writeEnum(buf, mode);
    }

    public static MotionPath read(FriendlyByteBuf buf) {
        int n = CoreCodec.readCount(buf, 0, MAX_POINTS);
        List<PathPoint> pts = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            pts.add(new PathPoint(buf.readFloat(), buf.readFloat(), buf.readFloat()));
        }
        float sp = buf.readFloat();
        Mode m = CoreCodec.readEnum(buf, Mode.values());
        try {
            return new MotionPath(pts, sp, m);
        } catch (RuntimeException e) {
            throw new DecoderException(e.getMessage(), e);
        }
    }

    /** Points are a flat float list (x, y, z, x, y, z, ...); mode by name. */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (int i = 0; i < points.size(); i++) {
            PathPoint p = points.get(i);
            list.add(FloatTag.valueOf(p.x()));
            list.add(FloatTag.valueOf(p.y()));
            list.add(FloatTag.valueOf(p.z()));
        }
        tag.put("points", list);
        tag.putFloat("speed", speed);
        CoreCodec.saveEnum(tag, "mode", mode);
        return tag;
    }

    /** Loads a saved tag; a missing speed is the default, an unknown mode is ONCE, extra points are dropped. */
    public static MotionPath load(CompoundTag tag) {
        ListTag list = tag.getList("points", Tag.TAG_FLOAT);
        int n = Math.min(list.size() / 3, MAX_POINTS);
        List<PathPoint> pts = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            pts.add(new PathPoint(list.getFloat(3 * i), list.getFloat(3 * i + 1), list.getFloat(3 * i + 2)));
        }
        float sp = tag.contains("speed") ? tag.getFloat("speed") : DEFAULT_SPEED;
        Mode mode = Mode.ONCE;
        String name = tag.getString("mode");
        for (Mode m : Mode.values()) {
            if (m.name().equals(name)) {
                mode = m;
            }
        }
        return new MotionPath(pts, sp, mode).sanitized();
    }

    /**
     * The immutable point list of a path with its cumulative segment lengths: {@code cum[i]} is the distance from
     * the first point to point {@code i}, and {@code cum[n]} adds the closing segment back to the first point.
     */
    private static final class Route extends AbstractList<PathPoint> implements RandomAccess {
        private static final Route EMPTY = new Route(new PathPoint[0]);

        final PathPoint[] pts;
        final double[] cum;

        private Route(PathPoint[] pts) {
            this.pts = pts;
            int n = pts.length;
            cum = new double[n + 1];
            for (int i = 0; i < n; i++) {
                PathPoint a = pts[i];
                PathPoint b = pts[i + 1 == n ? 0 : i + 1];
                double dx = (double) b.x() - a.x();
                double dy = (double) b.y() - a.y();
                double dz = (double) b.z() - a.z();
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                cum[i + 1] = cum[i] + (Double.isFinite(len) ? len : 0);
            }
        }

        static Route of(List<PathPoint> list) {
            if (list instanceof Route r) {
                return r;
            }
            if (list.isEmpty()) {
                return EMPTY;
            }
            PathPoint[] arr = new PathPoint[list.size()];
            for (int i = 0; i < arr.length; i++) {
                arr[i] = Objects.requireNonNull(list.get(i), "point");
            }
            return new Route(arr);
        }

        /** Open length (first to last point), or closed length when {@code loop}. */
        double length(boolean loop) {
            int n = pts.length;
            if (n < 2) {
                return 0;
            }
            return loop ? cum[n] : cum[n - 1];
        }

        /** Allocation-free when both sides are routes (the usual case: records comparing their paths). */
        @Override
        public boolean equals(Object o) {
            if (o == this) {
                return true;
            }
            if (o instanceof Route r) {
                if (r.pts.length != pts.length) {
                    return false;
                }
                for (int i = 0; i < pts.length; i++) {
                    if (!pts[i].equals(r.pts[i])) {
                        return false;
                    }
                }
                return true;
            }
            return super.equals(o);
        }

        @Override
        public int hashCode() {
            return super.hashCode();
        }

        @Override
        public PathPoint get(int index) {
            return pts[index];
        }

        @Override
        public int size() {
            return pts.length;
        }
    }
}
