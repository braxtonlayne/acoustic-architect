package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.PathPoint;
import org.junit.jupiter.api.Test;

class RouteEditsTest {
    private static final PathPoint A = new PathPoint(0f, 0f, 0f);
    private static final PathPoint B = new PathPoint(4f, 0f, 0f);
    private static final PathPoint C = new PathPoint(4f, 2f, 6f);

    private static MotionPath path(PathPoint... points) {
        return new MotionPath(List.of(points), 3f, MotionPath.Mode.PING_PONG);
    }

    @Test
    void addPutsThePointAfterTheSelectedOneAndKeepsSpeedAndMode() {
        MotionPath before = path(A, C);
        MotionPath after = RouteEdits.add(before, 0, B);
        assertEquals(List.of(A, B, C), after.points());
        assertEquals(1, RouteEdits.indexAfterAdd(before, 0));
        assertEquals(3f, after.speed());
        assertEquals(MotionPath.Mode.PING_PONG, after.mode());

        MotionPath atEnd = RouteEdits.add(before, -1, B);
        assertEquals(List.of(A, C, B), atEnd.points());
        assertEquals(2, RouteEdits.indexAfterAdd(before, -1));
        assertEquals(2, RouteEdits.indexAfterAdd(before, 9), "an index outside the path means the end");
    }

    @Test
    void theFirstPointOfANewRouteUsesTheDefaults() {
        MotionPath first = RouteEdits.add(MotionPath.NONE, -1, B);
        assertEquals(List.of(B), first.points());
        assertEquals(MotionPath.DEFAULT_SPEED, first.speed());
        assertEquals(MotionPath.Mode.ONCE, first.mode());
        assertEquals(0, RouteEdits.indexAfterAdd(MotionPath.NONE, -1));
        assertEquals(first, first.sanitized(), "what the Studio builds is what the server keeps");
    }

    @Test
    void aFullRouteTakesNoMorePoints() {
        MotionPath path = MotionPath.NONE;
        for (int i = 0; i < MotionPath.MAX_POINTS; i++) {
            assertTrue(RouteEdits.canAdd(path));
            path = RouteEdits.add(path, i - 1, new PathPoint(i, 0f, 0f));
        }
        assertEquals(MotionPath.MAX_POINTS, path.points().size());
        assertFalse(RouteEdits.canAdd(path));
        assertSame(path, RouteEdits.add(path, 0, B));
        for (int i = 0; i < MotionPath.MAX_POINTS; i++) {
            assertEquals(i, path.points().get(i).x(), "points stay in the order they were added");
        }
    }

    @Test
    void removingTheLastPointMakesTheSoundStationary() {
        MotionPath two = path(A, B);
        MotionPath one = RouteEdits.remove(two, 0);
        assertEquals(List.of(B), one.points());
        assertEquals(3f, one.speed());
        assertSame(MotionPath.NONE, RouteEdits.remove(one, 0));
        assertSame(two, RouteEdits.remove(two, 2), "no such point");
        assertSame(two, RouteEdits.remove(two, -1));
    }

    @Test
    void setChangesOneCoordinateAndClampsIt() {
        MotionPath before = path(A, B);
        MotionPath y = RouteEdits.set(before, 1, 1, 7.5f);
        assertEquals(new PathPoint(4f, 7.5f, 0f), y.points().get(1));
        assertEquals(A, y.points().get(0));
        assertEquals(MotionPath.MAX_COORD, RouteEdits.set(before, 0, 0, 9999f).points().get(0).x());
        assertEquals(-MotionPath.MAX_COORD, RouteEdits.set(before, 0, 2, -9999f).points().get(0).z());
        assertEquals(0f, RouteEdits.set(y, 1, 1, Float.NaN).points().get(1).y());
        assertSame(before, RouteEdits.set(before, 1, 0, 4f), "the same value changes nothing");
        assertSame(before, RouteEdits.set(before, 5, 0, 1f));
        assertSame(before, RouteEdits.set(before, 0, 3, 1f));
        assertEquals(4f, RouteEdits.get(B, 0));
        assertEquals(2f, RouteEdits.get(C, 1));
        assertEquals(6f, RouteEdits.get(C, 2));
    }

    @Test
    void typingWholeBlocksKeepsTheHalfBlock() {
        assertEquals(7.5f, RouteEdits.withWhole(2.5f, 7));
        assertEquals(-2.5f, RouteEdits.withWhole(-0.5f, -3), "-0.5 is whole -1 plus a half");
        assertEquals(3f, RouteEdits.withWhole(1f, 3));
        assertEquals(MotionPath.MAX_COORD, RouteEdits.withWhole(0.5f, 512), "never past the limit");
    }

    @Test
    void speedAndModeAreKeptInRange() {
        MotionPath p = path(A, B);
        assertEquals(MotionPath.MAX_SPEED, RouteEdits.withSpeed(p, 100f).speed());
        assertEquals(MotionPath.MIN_SPEED, RouteEdits.withSpeed(p, 0f).speed());
        assertEquals(MotionPath.DEFAULT_SPEED, RouteEdits.withSpeed(p, Float.NaN).speed());
        assertSame(p, RouteEdits.withSpeed(p, 3f));
        assertEquals(MotionPath.Mode.LOOP, RouteEdits.withMode(p, MotionPath.Mode.LOOP).mode());
        assertEquals(p.points(), RouteEdits.withMode(p, MotionPath.Mode.LOOP).points());
        assertSame(p, RouteEdits.withMode(p, MotionPath.Mode.PING_PONG));
    }

    @Test
    void aPlayerPositionBecomesAnOffsetFromTheAnchorOnTheHalfBlockGrid() {
        // Standing at 10.3, 65, -4.7 in a zone whose lowest corner is 8, 64, -10.
        assertEquals(new PathPoint(2.5f, 1f, 5.5f), RouteEdits.relative(10.3, 65.0, -4.7, 8, 64, -10));
        assertEquals(new PathPoint(-2f, 0f, 0f), RouteEdits.relative(5.9, 64.1, -10.2, 8, 64, -10));
        PathPoint far = RouteEdits.relative(5000, -5000, 0, 0, 0, 0);
        assertEquals(new PathPoint(MotionPath.MAX_COORD, -MotionPath.MAX_COORD, 0f), far);
        MotionPath one = RouteEdits.add(MotionPath.NONE, -1, RouteEdits.relative(10.3, 65.0, -4.7, 8, 64, -10));
        assertEquals(one, one.sanitized());
    }

    @Test
    void clampIndexStaysInsideThePath() {
        assertEquals(0, RouteEdits.clampIndex(MotionPath.NONE, 3));
        assertEquals(1, RouteEdits.clampIndex(path(A, B), 3));
        assertEquals(0, RouteEdits.clampIndex(path(A, B), -1));
        assertEquals(1, RouteEdits.clampIndex(path(A, B, C), 1));
    }

    @Test
    void pointsAreShownWithoutNeedlessFractions() {
        assertEquals("1.5, 0, -3", RouteEdits.describe(new PathPoint(1.5f, 0f, -3f)));
        assertEquals("0.25, 512, -0.5", RouteEdits.describe(new PathPoint(0.25f, 512f, -0.5f)));
    }
}
