package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ShapeContainmentTest {
    @Test
    void boxEdges() {
        ZoneShape.Box box = new ZoneShape.Box(new BlockPos(0, 10, 0), new BlockPos(3, 12, 5));
        assertTrue(box.contains(0.0, 10.0, 0.0), "min corner inside");
        assertTrue(box.contains(3.999, 12.999, 5.999), "just below max+1 inside");
        assertFalse(box.contains(4.0, 11, 1), "max+1 on x outside");
        assertFalse(box.contains(1, 13.0, 1), "max+1 on y outside");
        assertFalse(box.contains(1, 11, 6.0), "max+1 on z outside");
        assertFalse(box.contains(-0.001, 11, 1));
        assertEquals(4 * 3 * 6, box.volumeBlocks());
        assertEquals(0, box.minX());
        assertEquals(3, box.maxX());
        assertEquals(12, box.maxY());
        assertEquals(5, box.maxZ());
    }

    @Test
    void boxNormalizesCorners() {
        ZoneShape.Box box = new ZoneShape.Box(new BlockPos(5, 20, 7), new BlockPos(-1, 10, 2));
        assertEquals(new BlockPos(-1, 10, 2), box.min());
        assertEquals(new BlockPos(5, 20, 7), box.max());
        assertEquals(box, new ZoneShape.Box(new BlockPos(-1, 10, 2), new BlockPos(5, 20, 7)));
    }

    @Test
    void sphere() {
        ZoneShape.Sphere s = new ZoneShape.Sphere(new Vec3(10, 64, 10), 5f);
        assertTrue(s.contains(10, 64, 10));
        assertTrue(s.contains(15, 64, 10), "on the surface");
        assertFalse(s.contains(15.01, 64, 10));
        assertFalse(s.contains(13.6, 67.6, 10), "outside the diagonal");
        assertTrue(s.contains(13, 67, 10));
        assertEquals(5, s.minX());
        assertEquals(15, s.maxX());
        assertEquals(59, s.minY());
        assertEquals(69, s.maxY());
        assertEquals(524L, s.volumeBlocks());
    }

    @Test
    void cylinderYBounds() {
        ZoneShape.Cylinder c = new ZoneShape.Cylinder(new Vec3(0, 0, 0), 4f, 60f, 70f);
        assertTrue(c.contains(0, 65, 0));
        assertTrue(c.contains(4, 60, 0), "bottom rim");
        assertTrue(c.contains(0, 70, -4), "top rim");
        assertFalse(c.contains(0, 59.99, 0));
        assertFalse(c.contains(0, 70.01, 0));
        assertFalse(c.contains(3, 65, 3), "radius 4.24 outside");
        assertTrue(c.contains(2.8, 65, 2.8));
        assertEquals(60, c.minY());
        assertEquals(70, c.maxY());
        assertEquals(-4, c.minX());
        assertEquals(4, c.maxZ());
    }

    @Test
    void floodRoom() {
        // 2x2x2 bounds at (10,20,30); fill (0,0,0), (1,0,0), (1,1,1) -> bits 0, 1, 7.
        long bits = (1L << 0) | (1L << 1) | (1L << 7);
        ZoneShape.FloodRoom r = new ZoneShape.FloodRoom(new BlockPos(10, 20, 30), 10, 20, 30, 2, 2, 2,
                new long[] {bits}, 3);
        assertTrue(r.contains(10.5, 20.5, 30.5));
        assertTrue(r.contains(11.9, 20.1, 30.1));
        assertTrue(r.contains(11.0, 21.0, 31.0));
        assertFalse(r.contains(10.5, 21.5, 30.5), "empty cell inside bounds");
        assertFalse(r.contains(9.99, 20, 30), "below bounds");
        assertFalse(r.contains(12.0, 20, 30), "above bounds");
        assertFalse(r.contains(-5, 20, 30));
        assertEquals(3, r.volumeBlocks());
        assertEquals(11, r.maxX());
        assertEquals(31, r.maxZ());
    }

    @Test
    void floodRoomEqualityComparesBitsByContent() {
        ZoneShape.FloodRoom a = new ZoneShape.FloodRoom(BlockPos.ZERO, 0, 0, 0, 2, 1, 1, new long[] {3L}, 2);
        ZoneShape.FloodRoom b = new ZoneShape.FloodRoom(BlockPos.ZERO, 0, 0, 0, 2, 1, 1, new long[] {3L}, 2);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        long[] copy = a.bits();
        copy[0] = 0L;
        assertTrue(a.contains(0, 0, 0), "bits accessor returns a defensive copy");
    }

    @Test
    void floodRoomRejectsInconsistentData() {
        assertThrows(IllegalArgumentException.class,
                () -> new ZoneShape.FloodRoom(BlockPos.ZERO, 0, 0, 0, 2, 1, 1, new long[] {3L}, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new ZoneShape.FloodRoom(BlockPos.ZERO, 0, 0, 0, 2, 1, 1, new long[] {3L, 0L}, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new ZoneShape.FloodRoom(BlockPos.ZERO, 0, 0, 0, 2, 1, 1, new long[] {7L}, 3), "bit outside bounds");
        assertThrows(IllegalArgumentException.class,
                () -> new ZoneShape.FloodRoom(BlockPos.ZERO, 0, 0, 0, 100, 100, 100, new long[15625], 1));
    }
}
