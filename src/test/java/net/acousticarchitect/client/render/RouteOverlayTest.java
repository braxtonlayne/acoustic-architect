package net.acousticarchitect.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.List;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.PathPoint;
import org.junit.jupiter.api.Test;

/** The selected zone's route in the world overlay: its segments, and no allocation when it is rebuilt. */
class RouteOverlayTest {
    private static final List<PathPoint> TRIANGLE = List.of(new PathPoint(0f, 0f, 0f), new PathPoint(4f, 0f, 0f),
            new PathPoint(4f, 2f, 6f));

    private static MotionPath path(MotionPath.Mode mode) {
        return new MotionPath(TRIANGLE, 2f, mode);
    }

    /** True if some segment of {@code out} joins a and b, in that order. */
    private static boolean hasSegment(OverlayVertices out, PathPoint a, PathPoint b) {
        for (int i = 0; i + 1 < out.vertexCount(); i += 2) {
            if (out.x(i) == a.x() && out.y(i) == a.y() && out.z(i) == a.z()
                    && out.x(i + 1) == b.x() && out.y(i + 1) == b.y() && out.z(i + 1) == b.z()) {
                return true;
            }
        }
        return false;
    }

    @Test
    void aStationaryPathDrawsNothing() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.route(out, MotionPath.NONE);
        assertEquals(0, out.vertexCount());
    }

    @Test
    void anOpenRouteJoinsThePointsInOrderWithAMarkAtEach() {
        for (MotionPath.Mode mode : List.of(MotionPath.Mode.ONCE, MotionPath.Mode.PING_PONG)) {
            OverlayVertices out = new OverlayVertices();
            OverlayGeometry.route(out, path(mode));
            // 3 points x 3 mark segments + 2 route segments, two vertices each.
            assertEquals((3 * 3 + 2) * 2, out.vertexCount(), mode.name());
            assertTrue(hasSegment(out, TRIANGLE.get(0), TRIANGLE.get(1)));
            assertTrue(hasSegment(out, TRIANGLE.get(1), TRIANGLE.get(2)));
            assertTrue(!hasSegment(out, TRIANGLE.get(2), TRIANGLE.get(0)), mode + " does not close the route");
        }
    }

    @Test
    void aLoopClosesBackToTheFirstPoint() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.route(out, path(MotionPath.Mode.LOOP));
        assertEquals((3 * 3 + 3) * 2, out.vertexCount());
        assertTrue(hasSegment(out, TRIANGLE.get(2), TRIANGLE.get(0)));
    }

    @Test
    void marksAreCentredOnTheirPoint() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.route(out, new MotionPath(List.of(new PathPoint(1f, 2f, 3f)), 2f, MotionPath.Mode.LOOP));
        assertEquals(6, out.vertexCount(), "one point: its mark and no segment");
        float m = OverlayGeometry.ROUTE_MARK;
        assertEquals(1f - m, out.x(0));
        assertEquals(1f + m, out.x(1));
        assertEquals(2f - m, out.y(2));
        assertEquals(2f + m, out.y(3));
        assertEquals(3f - m, out.z(4));
        assertEquals(3f + m, out.z(5));
    }

    @Test
    void rebuildingARouteAllocatesNothingWhenWarm() {
        MotionPath path = path(MotionPath.Mode.LOOP);
        OverlayVertices out = new OverlayVertices();
        int sink = 0;
        for (int i = 0; i < 2_000; i++) {
            out.clear();
            OverlayGeometry.route(out, path);
            sink += out.vertexCount();
        }
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long before = bean.getThreadAllocatedBytes(id);
        for (int i = 0; i < 10_000; i++) {
            out.clear();
            OverlayGeometry.route(out, path);
            sink += out.vertexCount();
        }
        long allocated = bean.getThreadAllocatedBytes(id) - before;
        assertTrue(allocated < 4_096L, "allocated " + allocated + " bytes over 10000 rebuilds");
        assertTrue(sink != 0);
    }
}
