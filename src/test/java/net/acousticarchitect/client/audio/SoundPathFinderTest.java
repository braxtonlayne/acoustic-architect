package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SoundPathFinderTest {
    /**
     * A wall in the plane z = 3 spanning x in [-10, 10] and y in [-1, 9] (the floor at y = -1 is solid too), with a
     * doorway at x = 2, y in [0, 1] that is open or filled.
     */
    private static OcclusionRay.Solids wall(boolean doorOpen) {
        return (x, y, z) -> {
            if (y < 0) {
                return true;
            }
            if (z == 3 && x >= -10 && x <= 10 && y <= 9) {
                boolean doorway = x == 2 && y <= 1;
                return !(doorway && doorOpen);
            }
            return false;
        };
    }

    private static double dist(int ax, int ay, int az, int bx, int by, int bz) {
        return Math.sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by) + (az - bz) * (az - bz));
    }

    @Test
    void findsThePathThroughAnOpenDoorway() {
        SoundPathFinder finder = new SoundPathFinder();
        assertTrue(finder.find(wall(true), 0, 1, 6, 0, 1, 0, dist(0, 1, 6, 0, 1, 0)));
        // 2 across, 6 along, 2 back: the shortest way through the doorway
        assertEquals(10, finder.length());
        assertTrue(finder.turns() >= 2 && finder.turns() <= 3, "across, along through the doorway, back across: " + finder.turns());
    }

    @Test
    void findsNothingThroughAClosedDoor() {
        SoundPathFinder finder = new SoundPathFinder();
        assertFalse(finder.find(wall(false), 0, 1, 6, 0, 1, 0, 6.0));
    }

    @Test
    void aStraightOpenLineIsAStraightPathWithNoTurns() {
        SoundPathFinder finder = new SoundPathFinder();
        assertTrue(finder.find((x, y, z) -> false, 0, 0, 0, 5, 0, 0, 5.0));
        assertEquals(5, finder.length());
        assertEquals(0, finder.turns());
        assertTrue(finder.find((x, y, z) -> true, 2, 2, 2, 2, 2, 2, 0.0), "same cell");
        assertEquals(0, finder.length());
    }

    @Test
    void theEndCellsThemselvesNeverBlock() {
        SoundPathFinder finder = new SoundPathFinder();
        OcclusionRay.Solids ends = (x, y, z) -> (x == 0 && y == 0 && z == 0) || (x == 4 && y == 0 && z == 0);
        assertTrue(finder.find(ends, 0, 0, 0, 4, 0, 0, 4.0));
        assertEquals(4, finder.length());
    }

    @Test
    void aSourceInsideASolidBlockIsReachedThroughAnOpenNeighbour() {
        SoundPathFinder finder = new SoundPathFinder();
        OcclusionRay.Solids block = (x, y, z) -> x == 3 && y == 0 && z == 0;
        assertTrue(finder.find(block, 0, 0, 0, 3, 0, 0, 3.0));
        assertEquals(3, finder.length());
    }

    @Test
    void aPathLongerThanTwiceTheStraightDistancePlusEightIsRefused() {
        SoundPathFinder finder = new SoundPathFinder();
        // Source and listener 1 apart on either side of a wall that is 40 wide: the way around is far longer than 2 + 8.
        OcclusionRay.Solids longWall = (x, y, z) -> x == 1 && z >= -20 && z <= 20;
        assertFalse(finder.find(longWall, 0, 0, 0, 2, 0, 0, 2.0));
        // A short wall: the detour fits.
        OcclusionRay.Solids shortWall = (x, y, z) -> x == 1 && z >= -2 && z <= 2;
        assertTrue(finder.find(shortWall, 0, 0, 0, 2, 0, 0, 2.0));
        assertEquals(8, finder.length(), "up 3, across 2, down 3");
        assertTrue(finder.length() <= 2.0 * 2.0 + SoundPathFinder.EXTRA_LENGTH);
    }

    @Test
    void theExpansionBudgetStopsAnEnclosedSearch() {
        SoundPathFinder finder = new SoundPathFinder();
        // The source is sealed in a thin shell; the listener is in a big open space: the search must end by itself.
        OcclusionRay.Solids sealed = (x, y, z) -> Math.max(Math.abs(x - 12), Math.max(Math.abs(y), Math.abs(z))) == 1;
        assertFalse(finder.find(sealed, 0, 0, 0, 12, 0, 0, 12.0));
        assertTrue(finder.expansions() <= SoundPathFinder.MAX_EXPANSIONS + 1, "expanded " + finder.expansions());
        // An open cave much bigger than the budget cannot be explored fully either, and the cap holds.
        OcclusionRay.Solids sealedFar = (x, y, z) -> x == 20 && Math.abs(y) <= 8 && Math.abs(z) <= 8;
        assertFalse(finder.find(sealedFar, 0, 0, 0, 22, 0, 0, 22.0));
        assertTrue(finder.expansions() <= SoundPathFinder.MAX_EXPANSIONS + 1);
    }

    @Test
    void endsTooFarApartForTheWindowAreSkipped() {
        SoundPathFinder finder = new SoundPathFinder();
        assertFalse(finder.find((x, y, z) -> false, 0, 0, 0, 40, 0, 0, 40.0));
    }

    @Test
    void repeatedSearchesDoNotLeakStateBetweenGenerations() {
        SoundPathFinder finder = new SoundPathFinder();
        for (int i = 0; i < 50; i++) {
            assertTrue(finder.find(wall(true), 0, 1, 6, 0, 1, 0, 6.0));
            assertEquals(10, finder.length());
            assertFalse(finder.find(wall(false), 0, 1, 6, 0, 1, 0, 6.0));
        }
    }

    @Test
    void pathAmountGrowsWithLengthAndTurnsButStaysUnderOneWall() {
        float straight = PathOcclusion.pathAmount(6, 0, 6.0);
        assertEquals(PathOcclusion.BASE, straight, 1e-6f);
        assertTrue(PathOcclusion.pathAmount(10, 3, 6.0) > PathOcclusion.pathAmount(8, 1, 6.0));
        assertTrue(PathOcclusion.pathAmount(10, 3, 6.0) < OcclusionRay.amountFor(1), "lighter than one wall");
        assertEquals(PathOcclusion.MAX_PATH, PathOcclusion.pathAmount(100, 50, 6.0), 1e-6f);
        assertTrue(PathOcclusion.MAX_PATH < OcclusionRay.amountFor(1));
        assertEquals(PathOcclusion.BASE, PathOcclusion.pathAmount(4, 0, 6.0), 1e-6f, "never below the base");
    }

    @Test
    void targetNeverExceedsTheRayAmountAndFallsBackWithoutAPath() {
        assertEquals(0.6f, PathOcclusion.target(0.6f, false, 0, 0, 6.0), 1e-6f);
        float lighter = PathOcclusion.target(0.6f, true, 10, 3, 6.0);
        assertTrue(lighter < 0.6f && lighter > 0f);
        assertEquals(0.3f, PathOcclusion.target(0.3f, true, 30, 9, 6.0), 1e-6f, "a path is never worse than the wall");
    }

    @Test
    void stateCachesByCellsAndRefreshesWithAge() {
        PathOcclusion.State s = new PathOcclusion.State();
        assertFalse(s.fresh(1L, 2L, 1));
        s.store(1L, 2L, 1, true, 10, 3);
        assertTrue(s.fresh(1L, 2L, 1));
        assertFalse(s.fresh(9L, 2L, 1), "listener moved to a new block");
        assertFalse(s.fresh(1L, 9L, 1), "source moved");
        assertFalse(s.fresh(1L, 2L, 2), "the ray result changed");
        assertTrue(s.matches(1L, 2L));
        for (int i = 0; i < PathOcclusion.REFRESH_CYCLES; i++) {
            s.tick();
        }
        assertFalse(s.fresh(1L, 2L, 1), "stale: the world may have changed");
        assertTrue(s.matches(1L, 2L) && s.found());
        s.clear();
        assertFalse(s.matches(1L, 2L));
        assertFalse(s.found());
    }
}
