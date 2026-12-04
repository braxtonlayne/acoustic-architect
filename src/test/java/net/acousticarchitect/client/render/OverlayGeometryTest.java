package net.acousticarchitect.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class OverlayGeometryTest {

    /** Builds a flood room with its minimum corner at the origin from local block coordinates. */
    static ZoneShape.FloodRoom room(int sx, int sy, int sz, int... cells) {
        int volume = sx * sy * sz;
        long[] bits = new long[(volume + 63) / 64];
        for (int i = 0; i < cells.length; i += 3) {
            int index = (cells[i + 1] * sz + cells[i + 2]) * sx + cells[i];
            bits[index >>> 6] |= 1L << (index & 63);
        }
        return new ZoneShape.FloodRoom(BlockPos.ZERO, 0, 0, 0, sx, sy, sz, bits, cells.length / 3);
    }

    @Test
    void boxEdgesFormTwelveCubeEdges() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.boxEdges(out, 0F, 0F, 0F, 2F, 3F, 4F);

        assertEquals(24, out.vertexCount(), "12 edges = 24 vertices");
        for (int seg = 0; seg < 12; seg++) {
            int a = seg * 2;
            int b = a + 1;
            int differing = 0;
            differing += out.x(a) != out.x(b) ? 1 : 0;
            differing += out.y(a) != out.y(b) ? 1 : 0;
            differing += out.z(a) != out.z(b) ? 1 : 0;
            assertEquals(1, differing, "each edge changes exactly one axis");
            assertCorner(out.x(a), out.y(a), out.z(a));
            assertCorner(out.x(b), out.y(b), out.z(b));
        }
        // every corner of the 2x3x4 box is used by three edges
        int[] uses = new int[8];
        for (int v = 0; v < out.vertexCount(); v++) {
            int corner = (out.x(v) > 0 ? 1 : 0) | (out.y(v) > 0 ? 2 : 0) | (out.z(v) > 0 ? 4 : 0);
            uses[corner]++;
        }
        for (int corner = 0; corner < 8; corner++) {
            assertEquals(3, uses[corner], "corner " + corner + " has three edges");
        }
    }

    private static void assertCorner(float x, float y, float z) {
        assertTrue(x == 0F || x == 2F, "x on a box face");
        assertTrue(y == 0F || y == 3F, "y on a box face");
        assertTrue(z == 0F || z == 4F, "z on a box face");
    }

    @Test
    void boxFacesAreSixQuads() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.boxFaces(out, 0F, 0F, 0F, 1F, 1F, 1F);
        assertEquals(24, out.vertexCount());
    }

    @Test
    void circlePointsLieOnTheRadius() {
        OverlayVertices out = new OverlayVertices();
        float radius = 2.5F;
        OverlayGeometry.ring(out, 1F, 2F, 3F, radius, OverlayGeometry.PLANE_XZ);

        assertEquals(OverlayGeometry.CIRCLE_SEGMENTS * 2, out.vertexCount());
        for (int i = 0; i < out.vertexCount(); i++) {
            assertEquals(2F, out.y(i), 1e-6F, "XZ ring stays at the centre height");
            double d = Math.hypot(out.x(i) - 1F, out.z(i) - 3F);
            assertEquals(radius, d, 1e-5, "point on the radius");
        }
    }

    @Test
    void sphereHasThreeGreatCircles() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.sphereLines(out, 4F);
        assertEquals(3 * OverlayGeometry.CIRCLE_SEGMENTS * 2, out.vertexCount());
        for (int i = 0; i < out.vertexCount(); i++) {
            double d = Math.sqrt(out.x(i) * out.x(i) + out.y(i) * out.y(i) + out.z(i) * out.z(i));
            assertEquals(4.0, d, 1e-5);
        }
    }

    @Test
    void cylinderLineCount() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.cylinderLines(out, 3F, 0F, 6F);
        int segments = out.vertexCount() / 2;
        assertEquals(2 * OverlayGeometry.CIRCLE_SEGMENTS + OverlayGeometry.CYLINDER_VERTICAL_LINES, segments);
        assertEquals(144, out.vertexCount());
    }

    @Test
    void floodRoomSingleBlockHasSixFaces() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.floodFaces(out, room(1, 1, 1, 0, 0, 0));
        assertEquals(6 * 4, out.vertexCount());
    }

    @Test
    void floodRoomTwoByOneByOneHasTenFacesAndNoInteriorWall() {
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.floodFaces(out, room(2, 1, 1, 0, 0, 0, 1, 0, 0));
        assertEquals(10 * 4, out.vertexCount());
        for (int q = 0; q < out.vertexCount() / 4; q++) {
            boolean interior = true;
            for (int k = 0; k < 4; k++) {
                interior &= out.x(q * 4 + k) == 1F;
            }
            assertFalse(interior, "no face on the plane shared by the two blocks");
        }
    }

    @Test
    void floodRoomLShapeHasExactFaceCount() {
        // (0,0,0), (1,0,0) and (0,0,1): 18 faces minus the two shared pairs = 14
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.floodFaces(out, room(2, 1, 2, 0, 0, 0, 1, 0, 0, 0, 0, 1));
        assertEquals(14 * 4, out.vertexCount());
    }

    @Test
    void floodRoomSolidCubeHasOnlyOuterFaces() {
        // a 2x2x2 solid cube: 6 sides of 2x2 = 24 faces, nothing inside
        int[] cells = new int[8 * 3];
        int n = 0;
        for (int x = 0; x < 2; x++) {
            for (int y = 0; y < 2; y++) {
                for (int z = 0; z < 2; z++) {
                    cells[n++] = x;
                    cells[n++] = y;
                    cells[n++] = z;
                }
            }
        }
        OverlayVertices out = new OverlayVertices();
        OverlayGeometry.floodFaces(out, room(2, 2, 2, cells));
        assertEquals(24 * 4, out.vertexCount());
    }
}
