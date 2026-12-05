package net.acousticarchitect.client.screen;

import java.util.ArrayList;
import java.util.List;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.PathPoint;

/**
 * Edits of a sound's route ({@link MotionPath}) as the Studio's inspector makes them. A path is immutable, so every
 * edit returns the path to store (the same object when nothing changed). No client classes.
 */
public final class RouteEdits {
    /** Points picked from the player's position land on this grid, so the number fields show what was stored. */
    public static final float GRID = 0.5f;

    private RouteEdits() {
    }

    public static boolean canAdd(MotionPath path) {
        return path.points().size() < MotionPath.MAX_POINTS;
    }

    /** {@code index} kept inside the path's points; 0 for a path without points. */
    public static int clampIndex(MotionPath path, int index) {
        return Math.max(0, Math.min(path.points().size() - 1, index));
    }

    /**
     * Inserts {@code point} after the point at {@code after} (at the end when {@code after} is outside the path).
     * A full path is returned unchanged.
     */
    public static MotionPath add(MotionPath path, int after, PathPoint point) {
        if (!canAdd(path)) {
            return path;
        }
        List<PathPoint> points = new ArrayList<>(path.points());
        int at = after >= 0 && after < points.size() ? after + 1 : points.size();
        points.add(at, clamped(point));
        return new MotionPath(points, path.speed(), path.mode());
    }

    /** Where {@link #add} put (or would put) a point added after {@code after}. */
    public static int indexAfterAdd(MotionPath before, int after) {
        int n = before.points().size();
        return after >= 0 && after < n ? after + 1 : n;
    }

    /** Removes one point. Removing the last one left gives {@link MotionPath#NONE}: the sound stands still again. */
    public static MotionPath remove(MotionPath path, int index) {
        if (index < 0 || index >= path.points().size()) {
            return path;
        }
        if (path.points().size() == 1) {
            return MotionPath.NONE;
        }
        List<PathPoint> points = new ArrayList<>(path.points());
        points.remove(index);
        return new MotionPath(points, path.speed(), path.mode());
    }

    /** Sets one coordinate ({@code axis} 0 = x, 1 = y, 2 = z) of one point, kept within the path's limits. */
    public static MotionPath set(MotionPath path, int index, int axis, float value) {
        if (index < 0 || index >= path.points().size() || axis < 0 || axis > 2) {
            return path;
        }
        PathPoint old = path.points().get(index);
        float v = coord(value);
        PathPoint next = new PathPoint(axis == 0 ? v : old.x(), axis == 1 ? v : old.y(), axis == 2 ? v : old.z());
        if (next.equals(old)) {
            return path;
        }
        List<PathPoint> points = new ArrayList<>(path.points());
        points.set(index, next);
        return new MotionPath(points, path.speed(), path.mode());
    }

    /** One coordinate of a point ({@code axis} 0 = x, 1 = y, 2 = z). */
    public static float get(PathPoint point, int axis) {
        return axis == 0 ? point.x() : axis == 1 ? point.y() : point.z();
    }

    /**
     * A coordinate after its whole-block part was typed into a number field: the fraction it had (the half block of a
     * point picked on the {@link #GRID}) is kept.
     */
    public static float withWhole(float current, int whole) {
        return coord(whole + (current - (float) Math.floor(current)));
    }

    public static MotionPath withSpeed(MotionPath path, float speed) {
        float s = Float.isNaN(speed) ? MotionPath.DEFAULT_SPEED
                : Math.max(MotionPath.MIN_SPEED, Math.min(MotionPath.MAX_SPEED, speed));
        return s == path.speed() ? path : new MotionPath(path.points(), s, path.mode());
    }

    public static MotionPath withMode(MotionPath path, MotionPath.Mode mode) {
        return mode == path.mode() ? path : new MotionPath(path.points(), path.speed(), mode);
    }

    /**
     * A world position as a route point: relative to the owner's anchor, rounded to the {@link #GRID} and kept
     * within the path's limits.
     */
    public static PathPoint relative(double x, double y, double z, double anchorX, double anchorY, double anchorZ) {
        return new PathPoint(snap(x - anchorX), snap(y - anchorY), snap(z - anchorZ));
    }

    private static float snap(double v) {
        return coord((float) (Math.round(v / GRID) * (double) GRID));
    }

    private static PathPoint clamped(PathPoint p) {
        float x = coord(p.x()), y = coord(p.y()), z = coord(p.z());
        return x == p.x() && y == p.y() && z == p.z() ? p : new PathPoint(x, y, z);
    }

    private static float coord(float v) {
        // Adding 0 turns -0.0 into 0.0, so a point that rounds to the anchor equals one typed as 0.
        return Float.isNaN(v) ? 0f : Math.max(-MotionPath.MAX_COORD, Math.min(MotionPath.MAX_COORD, v)) + 0f;
    }

    /** A point as the point picker shows it: {@code "1.5, 0, -3"}. */
    public static String describe(PathPoint point) {
        return number(point.x()) + ", " + number(point.y()) + ", " + number(point.z());
    }

    /** A coordinate without a needless fraction: 2 is {@code "2"}, 2.5 is {@code "2.5"}, 0.25 is {@code "0.25"}. */
    static String number(float v) {
        if (v == Math.rint(v)) {
            return Integer.toString((int) v);
        }
        float tenths = v * 10f;
        return tenths == Math.rint(tenths) ? String.format(java.util.Locale.ROOT, "%.1f", v)
                : String.format(java.util.Locale.ROOT, "%.2f", v);
    }
}
