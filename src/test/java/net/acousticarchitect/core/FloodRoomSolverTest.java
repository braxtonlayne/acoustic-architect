package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.acousticarchitect.core.spatial.BlockProbe;
import net.acousticarchitect.core.spatial.FloodResult;
import net.acousticarchitect.core.spatial.FloodRoomSolver;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class FloodRoomSolverTest {
    /** World that is open air everywhere except the listed solid blocks; build height 0..127. */
    private static final class SolidWorld implements BlockProbe {
        private final LongOpenHashSet solid = new LongOpenHashSet();

        void set(int x, int y, int z) {
            solid.add(BlockPos.asLong(x, y, z));
        }

        void clear(int x, int y, int z) {
            solid.remove(BlockPos.asLong(x, y, z));
        }

        /** Solid shell around the interior box [x0..x1] x [y0..y1] x [z0..z1]. */
        void shell(int x0, int y0, int z0, int x1, int y1, int z1) {
            for (int x = x0 - 1; x <= x1 + 1; x++) {
                for (int y = y0 - 1; y <= y1 + 1; y++) {
                    for (int z = z0 - 1; z <= z1 + 1; z++) {
                        boolean inside = x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
                        if (!inside) {
                            set(x, y, z);
                        }
                    }
                }
            }
        }

        @Override
        public boolean isPassable(int x, int y, int z) {
            return !solid.contains(BlockPos.asLong(x, y, z));
        }

        @Override
        public boolean inWorld(int y) {
            return y >= 0 && y < 128;
        }
    }

    /** World that is solid everywhere except the listed open blocks. */
    private static final class CaveWorld implements BlockProbe {
        private final LongOpenHashSet open = new LongOpenHashSet();

        void open(int x, int y, int z) {
            open.add(BlockPos.asLong(x, y, z));
        }

        @Override
        public boolean isPassable(int x, int y, int z) {
            return open.contains(BlockPos.asLong(x, y, z));
        }

        @Override
        public boolean inWorld(int y) {
            return y >= -64 && y < 320;
        }
    }

    private static SolidWorld closedRoom() {
        SolidWorld w = new SolidWorld();
        w.shell(11, 21, 31, 15, 23, 34); // 5 x 3 x 4 interior
        return w;
    }

    @Test
    void enclosedRoomIsOkWithExactCount() {
        SolidWorld w = closedRoom();
        FloodResult result = FloodRoomSolver.solve(13, 22, 32, 4096, w);
        ZoneShape.FloodRoom room = assertInstanceOf(FloodResult.Ok.class, result).room();
        assertEquals(60, room.blockCount());
        assertEquals(11, room.minX());
        assertEquals(21, room.minY());
        assertEquals(31, room.minZ());
        assertEquals(5, room.sizeX());
        assertEquals(3, room.sizeY());
        assertEquals(4, room.sizeZ());
        assertEquals(new BlockPos(13, 22, 32), room.origin());
        for (int x = 11; x <= 15; x++) {
            for (int y = 21; y <= 23; y++) {
                for (int z = 31; z <= 34; z++) {
                    assertTrue(room.contains(x + 0.5, y + 0.5, z + 0.5), "inside " + x + "," + y + "," + z);
                }
            }
        }
        assertFalse(room.contains(10.5, 22.5, 32.5), "west wall");
        assertFalse(room.contains(16.5, 22.5, 32.5), "east wall");
        assertFalse(room.contains(13.5, 20.5, 32.5), "floor");
        assertFalse(room.contains(13.5, 24.5, 32.5), "ceiling");
        assertFalse(room.contains(13.5, 22.5, 35.5), "north wall");
        assertFalse(room.contains(100, 22, 100), "far outside");
    }

    @Test
    void roomWithHoleLeaks() {
        SolidWorld w = closedRoom();
        w.clear(15, 22, 33);
        w.clear(16, 22, 33); // a window straight into the open world
        FloodResult result = FloodRoomSolver.solve(13, 22, 32, 4096, w);
        FloodResult.Leaked leaked = assertInstanceOf(FloodResult.Leaked.class, result);
        assertEquals(4096, leaked.visited());
    }

    @Test
    void lShapedCave() {
        CaveWorld w = new CaveWorld();
        for (int x = 0; x <= 5; x++) {
            w.open(x, 10, 0);
        }
        for (int z = 1; z <= 4; z++) {
            w.open(0, 10, z);
        }
        w.open(0, 11, 4); // a step up at the end
        FloodResult result = FloodRoomSolver.solve(5, 10, 0, 100, w);
        ZoneShape.FloodRoom room = assertInstanceOf(FloodResult.Ok.class, result).room();
        assertEquals(11, room.blockCount());
        assertEquals(6, room.sizeX());
        assertEquals(2, room.sizeY());
        assertEquals(5, room.sizeZ());
        assertTrue(room.contains(2.5, 10.5, 0.5));
        assertTrue(room.contains(0.5, 11.5, 4.5));
        assertFalse(room.contains(5.5, 10.5, 4.5), "inside the bounding box but solid");
        assertFalse(room.contains(2.5, 11.5, 0.5), "above the corridor");
    }

    @Test
    void originInWallIsBlocked() {
        SolidWorld w = closedRoom();
        assertSame(FloodResult.Blocked.INSTANCE, FloodRoomSolver.solve(10, 22, 32, 4096, w));
        assertInstanceOf(FloodResult.Blocked.class, FloodRoomSolver.solve(13, 500, 32, 4096, w), "outside the world");
    }

    @Test
    void capBehaviour() {
        SolidWorld w = closedRoom();
        assertInstanceOf(FloodResult.Ok.class, FloodRoomSolver.solve(13, 22, 32, 60, w), "exactly the cap");
        FloodResult.Leaked leaked = assertInstanceOf(FloodResult.Leaked.class, FloodRoomSolver.solve(13, 22, 32, 59, w));
        assertEquals(59, leaked.visited());
        assertInstanceOf(FloodResult.Leaked.class, FloodRoomSolver.solve(13, 22, 32, 0, w));
        // Caller asks for more than the hard cap: still limited to 4096.
        SolidWorld open = new SolidWorld();
        assertEquals(4096, assertInstanceOf(FloodResult.Leaked.class, FloodRoomSolver.solve(0, 64, 0, 1_000_000, open))
                .visited());
    }

    @Test
    void roomOfExactlyTheHardCapFits() {
        SolidWorld w = new SolidWorld();
        w.shell(0, 10, 0, 15, 25, 15); // 16 x 16 x 16 = 4096
        ZoneShape.FloodRoom room = assertInstanceOf(FloodResult.Ok.class,
                FloodRoomSolver.solve(8, 18, 8, 100_000, w)).room();
        assertEquals(4096, room.blockCount());
        assertEquals(4096, room.volumeBlocks());
    }

    @Test
    void tooSparseBoundingBoxIsRejected() {
        CaveWorld w = new CaveWorld();
        for (int i = 0; i < 100; i++) {
            w.open(i, 10 + i, 0);
            w.open(i + 1, 10 + i, 0);
        }
        // A 101 x 100 staircase has a 10100-bit box: fits. Make it 3D-diagonal to blow the 65536 limit.
        CaveWorld diagonal = new CaveWorld();
        for (int i = 0; i < 60; i++) {
            diagonal.open(i, 10 + i, i);
            diagonal.open(i + 1, 10 + i, i);
            diagonal.open(i + 1, 10 + i, i + 1);
            diagonal.open(i + 1, 11 + i, i + 1);
        }
        assertInstanceOf(FloodResult.Ok.class, FloodRoomSolver.solve(0, 10, 0, 4096, w));
        assertInstanceOf(FloodResult.Leaked.class, FloodRoomSolver.solve(0, 10, 0, 4096, diagonal));
    }
}
