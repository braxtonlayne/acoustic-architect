package net.acousticarchitect.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.UUID;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** Mandate check: the per-frame zone lookup and colour selection allocate nothing once warm. */
class OverlayAllocationTest {
    private static final int ITERATIONS = 10_000;
    /** Allowed slack for the measurement itself; a per-call allocation would be hundreds of kilobytes. */
    private static final long SLACK_BYTES = 4_096L;

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    @Test
    void floodRoomMeshLookupAndStyleAllocateNothingWhenWarm() {
        ZoneShape.FloodRoom room = OverlayGeometryTest.room(3, 2, 2,
                0, 0, 0, 1, 0, 0, 2, 1, 1, 0, 1, 0);
        AcousticZone zone = AcousticZone.create(new UUID(3L, 4L), "tester", room);
        long revision = 7L;
        ZoneMeshCache cache = new ZoneMeshCache();

        // warm up: builds the mesh once and lets the JIT compile both paths
        int sink = 0;
        for (int i = 0; i < 1_000; i++) {
            sink += cache.meshFor(zone, revision).faces().vertexCount();
            sink += OverlayStyle.colourFor(zone, (i & 1) == 0);
        }
        assertTrue(sink != 0);

        long before = allocated();
        for (int i = 0; i < ITERATIONS; i++) {
            ZoneMesh mesh = cache.meshFor(zone, revision);
            sink += mesh.faces().vertexCount();
            sink += OverlayStyle.colourFor(zone, (i & 1) == 0);
        }
        long after = allocated();

        assertTrue(after - before < SLACK_BYTES,
                "allocated " + (after - before) + " bytes over " + ITERATIONS + " iterations");
        assertTrue(sink != 0);
        assertEquals(1, cache.size(), "one mesh per zone, no duplicates");
    }

    @Test
    void boxZoneMeshLookupAllocatesNothingWhenWarm() {
        AcousticZone zone = AcousticZone.create(new UUID(5L, 6L), "tester",
                new ZoneShape.Box(BlockPos.ZERO, new BlockPos(4, 4, 4)));
        ZoneMeshCache cache = new ZoneMeshCache();
        int sink = 0;
        for (int i = 0; i < 1_000; i++) {
            sink += cache.meshFor(zone, 1L).lines().vertexCount();
        }
        long before = allocated();
        for (int i = 0; i < ITERATIONS; i++) {
            sink += cache.meshFor(zone, 1L).lines().vertexCount();
        }
        long after = allocated();
        assertTrue(after - before < SLACK_BYTES, "allocated " + (after - before) + " bytes");
        assertTrue(sink != 0);
    }

    @Test
    void revisionChangeRebuildsTheMesh() {
        ZoneShape.FloodRoom room = OverlayGeometryTest.room(1, 1, 1, 0, 0, 0);
        AcousticZone zone = AcousticZone.create(new UUID(7L, 8L), "tester", room);
        ZoneMeshCache cache = new ZoneMeshCache();
        ZoneMesh first = cache.meshFor(zone, 1L);
        assertEquals(24, first.faces().vertexCount());
        ZoneMesh again = cache.meshFor(zone, 2L);
        assertTrue(first == again, "the same mesh object is reused and refreshed in place");
        assertEquals(1, cache.size());
        assertEquals(24, again.faces().vertexCount(), "rebuilt geometry is the same size for the same zone");
    }

    @Test
    void replacedZoneObjectRebuildsEvenAtSameRevision() {
        ZoneShape.FloodRoom small = OverlayGeometryTest.room(1, 1, 1, 0, 0, 0);
        ZoneShape.FloodRoom wide = OverlayGeometryTest.room(2, 1, 1, 0, 0, 0, 1, 0, 0);
        UUID id = new UUID(9L, 10L);
        AcousticZone before = AcousticZone.create(id, "tester", small);
        AcousticZone after = before.withShape(wide);
        ZoneMeshCache cache = new ZoneMeshCache();
        assertEquals(24, cache.meshFor(before, 1L).faces().vertexCount());
        assertEquals(40, cache.meshFor(after, 1L).faces().vertexCount());
    }
}
