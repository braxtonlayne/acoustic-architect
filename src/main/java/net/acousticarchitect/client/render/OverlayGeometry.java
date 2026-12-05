package net.acousticarchitect.client.render;

import java.util.List;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.PathPoint;
import net.acousticarchitect.core.zone.ZoneShape;

/**
 * Pure geometry for the world overlay: no rendering calls, no Minecraft client classes. Every method appends to a
 * caller-owned {@link OverlayVertices}, so a reused list allocates nothing once warm. Lines are emitted as vertex pairs
 * (one segment per pair); faces as quads of four vertices.
 */
public final class OverlayGeometry {
    /** Segments per circle (sphere great circles, cylinder rings). */
    public static final int CIRCLE_SEGMENTS = 32;
    /** Vertical lines joining the cylinder rings. */
    public static final int CYLINDER_VERTICAL_LINES = 8;

    /** Plane of a ring: the circle lies in the XY plane (Z constant). */
    public static final int PLANE_XY = 0;
    /** Plane of a ring: the circle lies in the XZ plane (Y constant). */
    public static final int PLANE_XZ = 1;
    /** Plane of a ring: the circle lies in the YZ plane (X constant). */
    public static final int PLANE_YZ = 2;

    private static final double TAU = Math.PI * 2.0;

    private OverlayGeometry() {
    }

    /** Twelve box edges (24 line vertices) for the box spanning the given corners. */
    public static void boxEdges(OverlayVertices out, float x0, float y0, float z0, float x1, float y1, float z1) {
        edge(out, x0, y0, z0, x1, y0, z0);
        edge(out, x1, y0, z0, x1, y0, z1);
        edge(out, x1, y0, z1, x0, y0, z1);
        edge(out, x0, y0, z1, x0, y0, z0);
        edge(out, x0, y1, z0, x1, y1, z0);
        edge(out, x1, y1, z0, x1, y1, z1);
        edge(out, x1, y1, z1, x0, y1, z1);
        edge(out, x0, y1, z1, x0, y1, z0);
        edge(out, x0, y0, z0, x0, y1, z0);
        edge(out, x1, y0, z0, x1, y1, z0);
        edge(out, x1, y0, z1, x1, y1, z1);
        edge(out, x0, y0, z1, x0, y1, z1);
    }

    /** Six quads (24 face vertices) for the box spanning the given corners. */
    public static void boxFaces(OverlayVertices out, float x0, float y0, float z0, float x1, float y1, float z1) {
        quad(out, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        quad(out, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(out, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1);
        quad(out, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        quad(out, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(out, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
    }

    /**
     * One circle of {@link #CIRCLE_SEGMENTS} segments (2 * segments line vertices) of the given radius around the
     * centre, in the given plane ({@link #PLANE_XY}, {@link #PLANE_XZ} or {@link #PLANE_YZ}).
     */
    public static void ring(OverlayVertices out, float cx, float cy, float cz, float radius, int plane) {
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            point(out, cx, cy, cz, radius, plane, TAU * i / CIRCLE_SEGMENTS);
            point(out, cx, cy, cz, radius, plane, TAU * (i + 1) / CIRCLE_SEGMENTS);
        }
    }

    /** Half the size of the cross drawn at each point of a route, in blocks. */
    public static final float ROUTE_MARK = 0.2f;

    /**
     * A sound's route, relative to its anchor: one segment between each two points in order, the closing segment
     * back to the first point for a LOOP, and a small three-axis cross at every point. Nothing for a path without
     * points. Reads the path's points by index, so it allocates nothing.
     */
    public static void route(OverlayVertices out, MotionPath path) {
        List<PathPoint> points = path.points();
        int n = points.size();
        for (int i = 0; i < n; i++) {
            PathPoint p = points.get(i);
            edge(out, p.x() - ROUTE_MARK, p.y(), p.z(), p.x() + ROUTE_MARK, p.y(), p.z());
            edge(out, p.x(), p.y() - ROUTE_MARK, p.z(), p.x(), p.y() + ROUTE_MARK, p.z());
            edge(out, p.x(), p.y(), p.z() - ROUTE_MARK, p.x(), p.y(), p.z() + ROUTE_MARK);
            if (i + 1 < n) {
                PathPoint q = points.get(i + 1);
                edge(out, p.x(), p.y(), p.z(), q.x(), q.y(), q.z());
            } else if (n > 2 && path.mode() == MotionPath.Mode.LOOP) {
                PathPoint q = points.get(0);
                edge(out, p.x(), p.y(), p.z(), q.x(), q.y(), q.z());
            }
        }
    }

    /** Three great circles centred on the origin: 3 * {@link #CIRCLE_SEGMENTS} segments. */
    public static void sphereLines(OverlayVertices out, float radius) {
        ring(out, 0F, 0F, 0F, radius, PLANE_XY);
        ring(out, 0F, 0F, 0F, radius, PLANE_XZ);
        ring(out, 0F, 0F, 0F, radius, PLANE_YZ);
    }

    /**
     * Top and bottom circles at {@code bottomY} and {@code topY} around the Y axis through the origin, plus
     * {@link #CYLINDER_VERTICAL_LINES} vertical lines joining them: 2 * CIRCLE_SEGMENTS + 8 segments.
     */
    public static void cylinderLines(OverlayVertices out, float radius, float bottomY, float topY) {
        ring(out, 0F, bottomY, 0F, radius, PLANE_XZ);
        ring(out, 0F, topY, 0F, radius, PLANE_XZ);
        for (int i = 0; i < CYLINDER_VERTICAL_LINES; i++) {
            double a = TAU * i / CYLINDER_VERTICAL_LINES;
            float x = (float) (radius * Math.cos(a));
            float z = (float) (radius * Math.sin(a));
            edge(out, x, bottomY, z, x, topY, z);
        }
    }

    /**
     * Outer boundary of a flood room: a face is emitted for every side of a filled block whose neighbour is empty or
     * outside the bounds. Coordinates are relative to the room's minimum corner. Faces between two filled blocks are
     * never emitted. Walks the set bits of the room's bitset word by word.
     */
    public static void floodFaces(OverlayVertices out, ZoneShape.FloodRoom room) {
        long[] bits = room.bits();
        int sx = room.sizeX();
        int sy = room.sizeY();
        int sz = room.sizeZ();
        for (int w = 0; w < bits.length; w++) {
            long word = bits[w];
            while (word != 0L) {
                int index = (w << 6) + Long.numberOfTrailingZeros(word);
                word &= word - 1L;
                int rx = index % sx;
                int t = index / sx;
                int rz = t % sz;
                int ry = t / sz;
                emitExposedFaces(out, bits, sx, sy, sz, rx, ry, rz);
            }
        }
    }

    private static void emitExposedFaces(OverlayVertices out, long[] bits, int sx, int sy, int sz,
                                         int rx, int ry, int rz) {
        float x0 = rx;
        float x1 = rx + 1F;
        float y0 = ry;
        float y1 = ry + 1F;
        float z0 = rz;
        float z1 = rz + 1F;
        if (!filled(bits, sx, sy, sz, rx - 1, ry, rz)) {
            quad(out, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1);
        }
        if (!filled(bits, sx, sy, sz, rx + 1, ry, rz)) {
            quad(out, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        }
        if (!filled(bits, sx, sy, sz, rx, ry - 1, rz)) {
            quad(out, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        }
        if (!filled(bits, sx, sy, sz, rx, ry + 1, rz)) {
            quad(out, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
        }
        if (!filled(bits, sx, sy, sz, rx, ry, rz - 1)) {
            quad(out, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        }
        if (!filled(bits, sx, sy, sz, rx, ry, rz + 1)) {
            quad(out, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        }
    }

    private static boolean filled(long[] bits, int sx, int sy, int sz, int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) {
            return false;
        }
        int index = (y * sz + z) * sx + x;
        return (bits[index >>> 6] & (1L << (index & 63))) != 0L;
    }

    private static void point(OverlayVertices out, float cx, float cy, float cz, float radius, int plane,
                              double angle) {
        float u = (float) (radius * Math.cos(angle));
        float v = (float) (radius * Math.sin(angle));
        switch (plane) {
            case PLANE_XY -> out.add(cx + u, cy + v, cz);
            case PLANE_XZ -> out.add(cx + u, cy, cz + v);
            case PLANE_YZ -> out.add(cx, cy + u, cz + v);
            default -> throw new IllegalArgumentException("Unknown ring plane " + plane);
        }
    }

    private static void edge(OverlayVertices out, float ax, float ay, float az, float bx, float by, float bz) {
        out.add(ax, ay, az);
        out.add(bx, by, bz);
    }

    private static void quad(OverlayVertices out, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        out.add(ax, ay, az);
        out.add(bx, by, bz);
        out.add(cx, cy, cz);
        out.add(dx, dy, dz);
    }
}
