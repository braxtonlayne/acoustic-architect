package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.core.spatial.ChunkSpatialIndex;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class SpatialIndexTest {
    private static ChunkSpatialIndex<AcousticZone> newIndex() {
        return new ChunkSpatialIndex<>(AcousticZone::id, AcousticZone::shape, AcousticZone.PRIORITY_ORDER);
    }

    private static AcousticZone box(int priority, int size) {
        return AcousticZone.create(Fixtures.OWNER, "o", new ZoneShape.Box(new BlockPos(0, 0, 0),
                new BlockPos(size - 1, size - 1, size - 1))).withPriority(priority);
    }

    @Test
    void priorityOrderComparator() {
        AcousticZone highBig = box(80, 10);
        AcousticZone highSmall = box(80, 2);
        AcousticZone low = box(10, 1);
        AcousticZone lowTwin = low.withLabel("twin");
        List<AcousticZone> list = new ArrayList<>(List.of(low, highBig, highSmall));
        list.sort(AcousticZone.PRIORITY_ORDER);
        assertEquals(List.of(highSmall, highBig, low), list);
        assertSame(AcousticZone.PRIORITY_ORDER, AcousticZone.PRIORITY_ORDER);
        assertEquals(0, AcousticZone.PRIORITY_ORDER.compare(low, lowTwin), "same id compares equal");
    }

    @Test
    void collectAtReturnsSortedResults() {
        ChunkSpatialIndex<AcousticZone> index = newIndex();
        List<AcousticZone> zones = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            zones.add(box((i * 37) % 100, 3 + (i % 4)));
        }
        AcousticZone far = AcousticZone.create(Fixtures.OWNER, "o",
                new ZoneShape.Box(new BlockPos(500, 0, 500), new BlockPos(510, 5, 510)));
        zones.forEach(index::put);
        index.put(far);
        ObjectArrayList<AcousticZone> out = new ObjectArrayList<>();
        int n = index.collectAt(1.5, 1.5, 1.5, out);
        assertEquals(12, n);
        List<AcousticZone> expected = new ArrayList<>(zones);
        expected.sort(AcousticZone.PRIORITY_ORDER);
        assertEquals(expected, new ArrayList<>(out));
        assertEquals(1, index.collectAt(505, 2, 505, out));
        assertSame(far, out.get(0));
        assertEquals(0, index.collectAt(-300, 2, -300, out));
        assertTrue(out.isEmpty(), "out is cleared");
        // Only zones actually containing the point (box sizes 3..6 -> x=4.5 excludes size 3 and 4).
        int inside = index.collectAt(4.5, 1, 1, out);
        assertEquals((int) zones.stream().filter(z -> z.shape().contains(4.5, 1, 1)).count(), inside);
    }

    @Test
    void putReplacesAndRebucketsRemoveCleans() {
        ChunkSpatialIndex<AcousticZone> index = newIndex();
        AcousticZone z = AcousticZone.create(Fixtures.OWNER, "o",
                new ZoneShape.Box(new BlockPos(0, 0, 0), new BlockPos(40, 5, 40)));
        index.put(z);
        assertEquals(1, index.size());
        assertTrue(index.hasAnyInChunk(ChunkPos.asLong(0, 0)));
        assertTrue(index.hasAnyInChunk(ChunkPos.asLong(2, 2)));
        assertEquals(1, index.countInChunk(ChunkPos.asLong(1, 1)));
        AcousticZone moved = z.withShape(new ZoneShape.Box(new BlockPos(100, 0, 100), new BlockPos(101, 5, 101)));
        index.put(moved);
        assertEquals(1, index.size());
        assertFalse(index.hasAnyInChunk(ChunkPos.asLong(0, 0)));
        assertTrue(index.hasAnyInChunk(ChunkPos.asLong(6, 6)));
        assertSame(moved, index.get(z.id()));
        LongArrayList keys = new LongArrayList();
        index.forEachChunkKey(moved, keys::add);
        assertEquals(1, keys.size());
        assertEquals(ChunkPos.asLong(6, 6), keys.getLong(0));
        assertSame(moved, index.remove(z.id()));
        assertNull(index.remove(z.id()));
        assertEquals(0, index.size());
        assertFalse(index.hasAnyInChunk(ChunkPos.asLong(6, 6)));
        assertTrue(index.bucket(ChunkPos.asLong(6, 6)).isEmpty());
        assertEquals(0, index.countInChunk(ChunkPos.asLong(6, 6)));
    }

    @Test
    void negativeCoordinatesBucketCorrectly() {
        ChunkSpatialIndex<AcousticZone> index = newIndex();
        AcousticZone z = AcousticZone.create(Fixtures.OWNER, "o", new ZoneShape.Sphere(new Vec3(-1, 64, -1), 3f));
        index.put(z);
        ObjectArrayList<AcousticZone> out = new ObjectArrayList<>();
        assertEquals(1, index.collectAt(-0.5, 64, -0.5, out));
        assertEquals(1, index.collectAt(-3.5, 64, -1, out));
        assertEquals(0, index.collectAt(2.5, 64, 2.5, out));
        assertTrue(index.hasAnyInChunk(ChunkPos.asLong(-1, -1)));
        assertTrue(index.hasAnyInChunk(ChunkPos.asLong(0, 0)));
    }

    @Test
    void collectNearDeduplicatesAndUsesRadius() {
        ChunkSpatialIndex<AcousticZone> index = newIndex();
        AcousticZone wide = AcousticZone.create(Fixtures.OWNER, "o",
                new ZoneShape.Box(new BlockPos(0, 0, 0), new BlockPos(47, 3, 47))).withPriority(10);
        AcousticZone near = AcousticZone.create(Fixtures.OWNER, "o",
                new ZoneShape.Sphere(new Vec3(60, 2, 8), 2f)).withPriority(90);
        AcousticZone far = AcousticZone.create(Fixtures.OWNER, "o",
                new ZoneShape.Sphere(new Vec3(400, 2, 8), 2f));
        index.put(wide);
        index.put(near);
        index.put(far);
        ObjectArrayList<AcousticZone> out = new ObjectArrayList<>();
        index.collectNear(30, 1, 30, 40, out);
        assertEquals(2, out.size(), "wide is listed in 9 chunks but returned once");
        assertSame(near, out.get(0), "sorted by priority");
        assertSame(wide, out.get(1));
        index.collectNear(30, 1, 30, 5, out);
        assertEquals(1, out.size());
        assertSame(wide, out.get(0));
        index.collectNear(30, 1, 30, 1000, out);
        assertEquals(3, out.size(), "far entry is about 370 blocks away, inside the 1000 radius");
    }

    @Test
    void rejectsShapesSpanningTooManyChunks() {
        ChunkSpatialIndex<AcousticZone> index = newIndex();
        AcousticZone huge = AcousticZone.create(Fixtures.OWNER, "o",
                new ZoneShape.Box(new BlockPos(0, 0, 0), new BlockPos(100_000, 5, 100_000)));
        assertThrows(IllegalArgumentException.class, () -> index.put(huge));
        assertEquals(0, index.size());
    }

    @Test
    void unsortedIndexKeepsInsertionOrder() {
        ChunkSpatialIndex<AcousticZone> index = new ChunkSpatialIndex<>(AcousticZone::id, AcousticZone::shape, null);
        AcousticZone a = box(1, 3);
        AcousticZone b = box(99, 3);
        index.put(a);
        index.put(b);
        ObjectArrayList<AcousticZone> out = new ObjectArrayList<>();
        index.collectAt(1, 1, 1, out);
        assertSame(a, out.get(0));
        assertSame(b, out.get(1));
    }

    @Test
    void bindingIndexBlockEntityAndRules() {
        BindingIndex index = new BindingIndex();
        long pos = BlockPos.asLong(-33, 70, 100);
        long chunk = ChunkPos.asLong(-33 >> 4, 100 >> 4);
        AcousticBinding b1 = Fixtures.richBinding(new BindingTarget.Block(pos));
        AcousticBinding b2 = Fixtures.richBinding(new BindingTarget.Block(pos)).withLabel("second");
        AcousticBinding other = Fixtures.richBinding(new BindingTarget.Block(BlockPos.asLong(-33, 71, 100)));
        UUID entity = new UUID(5, 5);
        AcousticBinding e1 = Fixtures.richBinding(new BindingTarget.Entity(entity));
        AcousticBinding rule = Fixtures.richBinding(new BindingTarget.EntityRule(null, "Boss"));
        for (AcousticBinding b : List.of(b1, b2, other, e1, rule)) {
            index.put(b);
        }
        assertEquals(5, index.size());
        assertTrue(index.hasAnyInChunk(chunk));
        assertFalse(index.hasAnyInChunk(ChunkPos.asLong(50, 50)));
        AcousticBinding[] at = index.at(pos);
        assertNotNull(at);
        assertEquals(2, at.length);
        assertNull(index.at(BlockPos.asLong(0, 0, 0)));
        assertEquals(1, index.forEntity(entity).length);
        assertNull(index.forEntity(new UUID(0, 0)));
        assertEquals(1, index.entityRules().size());
        assertTrue(index.hasEntityBindings());
        List<AcousticBinding> seen = new ArrayList<>();
        index.forEachInChunk(chunk, seen::add);
        assertEquals(3, seen.size());
        assertSame(b1, index.get(b1.id()));
        assertEquals(5, index.values().size());

        AcousticBinding replaced = b1.withLabel("replaced");
        index.put(replaced);
        assertEquals(5, index.size());
        assertEquals(2, index.at(pos).length);
        assertTrue(java.util.Arrays.asList(index.at(pos)).contains(replaced));

        assertSame(replaced, index.remove(b1.id()));
        assertEquals(1, index.at(pos).length);
        index.remove(b2.id());
        assertNull(index.at(pos));
        index.remove(other.id());
        assertFalse(index.hasAnyInChunk(chunk));
        index.remove(e1.id());
        index.remove(rule.id());
        assertEquals(0, index.size());
        assertFalse(index.hasEntityBindings());
        assertNull(index.remove(rule.id()));
        assertTrue(b1.hasTrigger(BindingTrigger.BLOCK_OPEN));
    }
}
