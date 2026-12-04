package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OcclusionRayTest {
    private static OcclusionRay.Solids solids(int... xyz) {
        Set<Long> set = new HashSet<>();
        for (int i = 0; i < xyz.length; i += 3) {
            set.add(key(xyz[i], xyz[i + 1], xyz[i + 2]));
        }
        return (x, y, z) -> set.contains(key(x, y, z));
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0xFFFFF) << 40 | ((long) y & 0xFFFFF) << 20 | ((long) z & 0xFFFFF);
    }

    @Test
    void countsWallsBetweenListenerAndSource() {
        OcclusionRay.Solids wall = solids(3, 0, 0);
        assertEquals(1, OcclusionRay.count(wall, 0.5, 0.5, 0.5, 6.5, 0.5, 0.5, 3));
        assertEquals(0, OcclusionRay.count(wall, 0.5, 0.5, 0.5, 6.5, 2.5, 0.5, 3), "ray passes above the block");
        OcclusionRay.Solids thick = solids(2, 0, 0, 3, 0, 0, 4, 0, 0, 5, 0, 0);
        assertEquals(3, OcclusionRay.count(thick, 0.5, 0.5, 0.5, 8.5, 0.5, 0.5, 3), "stops at the limit");
        assertEquals(4, OcclusionRay.count(thick, 0.5, 0.5, 0.5, 8.5, 0.5, 0.5, 10));
    }

    @Test
    void theListenersAndTheSourcesOwnCellsDoNotCount() {
        OcclusionRay.Solids ends = solids(0, 0, 0, 6, 0, 0);
        assertEquals(0, OcclusionRay.count(ends, 0.5, 0.5, 0.5, 6.5, 0.5, 0.5, 3));
    }

    @Test
    void worksInAllDirectionsAndDiagonally() {
        OcclusionRay.Solids s = solids(-2, 0, 0);
        assertEquals(1, OcclusionRay.count(s, 0.5, 0.5, 0.5, -5.5, 0.5, 0.5, 3));
        OcclusionRay.Solids up = solids(0, 3, 0);
        assertEquals(1, OcclusionRay.count(up, 0.5, 0.5, 0.5, 0.5, 6.5, 0.5, 3));
        OcclusionRay.Solids diag = solids(1, 1, 1);
        assertEquals(1, OcclusionRay.count(diag, 0.5, 0.5, 0.5, 3.5, 3.5, 3.5, 3));
        assertEquals(0, OcclusionRay.count(diag, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 3), "zero-length ray");
    }

    @Test
    void amountAndGainFollowTheSpec() {
        assertEquals(0f, OcclusionRay.amountFor(0));
        assertEquals(0.6f, OcclusionRay.amountFor(1), 1e-6f);
        assertEquals(1f, OcclusionRay.amountFor(3), 1e-6f);
        assertEquals(1f, OcclusionRay.amountFor(9), 1e-6f);
        assertEquals(1f, OcclusionRay.gainFactor(0f));
        assertEquals(0.5f, OcclusionRay.gainFactor(1f), 1e-6f, "about -6 dB when fully occluded");
    }

    @Test
    void smoothingMovesAtMostOneStepAndLands() {
        float v = 0f;
        for (int i = 0; i < 4; i++) {
            float next = OcclusionRay.approach(v, 1f, 0.1f);
            assertEquals(0.1f, next - v, 1e-6f);
            v = next;
        }
        assertEquals(1f, OcclusionRay.approach(0.95f, 1f, 0.1f));
        assertEquals(0f, OcclusionRay.approach(0.05f, 0f, 0.1f));
        assertTrue(OcclusionRay.approach(1f, 0f, 0.1f) < 1f);
    }
}
