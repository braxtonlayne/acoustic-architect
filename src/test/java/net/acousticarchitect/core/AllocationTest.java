package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.management.ManagementFactory;
import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.ConditionContext;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.core.spatial.ChunkSpatialIndex;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** Mandate check: the hot-path lookups allocate nothing once warm. */
class AllocationTest {
    private static final int ZONES = 2000;
    private static final int ITERATIONS = 100_000;

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    private static final class Ctx implements ConditionContext {
        private final ResourceLocation dim = CoreCodec.parseId("minecraft:overworld");
        long time;

        @Override
        public long dayTime() {
            return time;
        }

        @Override
        public boolean raining() {
            return true;
        }

        @Override
        public boolean thundering() {
            return false;
        }

        @Override
        public int skyLight() {
            return 3;
        }

        @Override
        public int blockLight() {
            return 2;
        }

        @Override
        public ResourceLocation dimension() {
            return dim;
        }

        @Override
        public double y() {
            return 64.5;
        }

        @Override
        public boolean scoreMatches(net.acousticarchitect.core.predicate.ScoreCondition score) {
            return true;
        }

        @Override
        public boolean advancementMatches(net.minecraft.resources.ResourceLocation advancement, boolean done) {
            return true;
        }

        @Override
        public boolean biomeMatches(java.util.List<String> biomesOrTags) {
            return true;
        }
    }

    @Test
    void hotPathsAllocateNothing() {
        ChunkSpatialIndex<AcousticZone> zones =
                new ChunkSpatialIndex<>(AcousticZone::id, AcousticZone::shape, AcousticZone.PRIORITY_ORDER);
        for (int i = 0; i < ZONES; i++) {
            int x = (i % 50) * 24;
            int z = (i / 50) * 24;
            ZoneShape shape = switch (i % 3) {
                case 0 -> new ZoneShape.Box(new BlockPos(x, 60, z), new BlockPos(x + 18, 70, z + 18));
                case 1 -> new ZoneShape.Sphere(new Vec3(x + 9, 65, z + 9), 9f);
                default -> new ZoneShape.Cylinder(new Vec3(x + 9, 0, z + 9), 9f, 60f, 70f);
            };
            zones.put(AcousticZone.create(new UUID(i, 1), "o", shape).withPriority(i % 100));
        }
        assertEquals(ZONES, zones.size());

        BindingIndex bindings = new BindingIndex();
        for (int i = 0; i < 500; i++) {
            bindings.put(AcousticBinding.create(Fixtures.OWNER, "o", new BindingTarget.Block(BlockPos.asLong(i * 7, 64, i * 3)),
                    BindingTrigger.BLOCK_OPEN.bit()));
        }
        long hitPos = BlockPos.asLong(70, 64, 30);
        long missPos = BlockPos.asLong(71, 64, 30);
        long hitChunk = ChunkPos.asLong(70 >> 4, 30 >> 4);
        long missChunk = ChunkPos.asLong(9999, 9999);
        assertTrue(bindings.at(hitPos) != null);

        Conditions conditions = new Conditions(TimeOfDay.NIGHT, Weather.RAIN, 7, 4, CoreCodec.parseId("minecraft:overworld"),
                0, 200);
        Ctx ctx = new Ctx();
        ObjectArrayList<AcousticZone> out = new ObjectArrayList<>(64);

        long sink = run(zones, bindings, conditions, ctx, out, 30_000, hitPos, missPos, hitChunk, missChunk);
        for (int i = 0; i < 10; i++) {
            allocated();
        }
        long probe = allocated();
        long overhead = allocated() - probe;
        long before = allocated();
        sink += run(zones, bindings, conditions, ctx, out, ITERATIONS, hitPos, missPos, hitChunk, missChunk);
        long bytes = allocated() - before - overhead;
        System.out.println("hot paths allocated " + bytes + " bytes over " + ITERATIONS + " iterations (sink " + sink + ")");
        assertTrue(bytes < 1024, "allocated " + bytes + " bytes");

        // Mini benchmark for collectAt alone.
        long checksum = 0;
        for (int i = 0; i < 50_000; i++) {
            checksum += zones.collectAt(10 + (i % 1000), 65, 10 + (i % 900), out);
        }
        long start = System.nanoTime();
        for (int i = 0; i < ITERATIONS; i++) {
            checksum += zones.collectAt(10 + (i % 1000), 65, 10 + (i % 900), out);
        }
        long elapsed = System.nanoTime() - start;
        System.out.printf("collectAt: %.1f ns/op (%d zones, checksum %d)%n", (double) elapsed / ITERATIONS, ZONES, checksum);
    }

    private static long run(ChunkSpatialIndex<AcousticZone> zones, BindingIndex bindings, Conditions conditions, Ctx ctx,
                            ObjectArrayList<AcousticZone> out, int iterations, long hitPos, long missPos, long hitChunk,
                            long missChunk) {
        long sink = 0;
        for (int i = 0; i < iterations; i++) {
            sink += zones.collectAt(10 + (i % 1000), 65, 10 + (i % 900), out);
            sink += zones.hasAnyInChunk(hitChunk) ? 1 : 0;
            sink += zones.countInChunk(hitChunk);
            sink += bindings.at(hitPos) != null ? 1 : 0;
            sink += bindings.at(missPos) != null ? 1 : 0;
            sink += bindings.hasAnyInChunk(hitChunk) ? 1 : 0;
            sink += bindings.hasAnyInChunk(missChunk) ? 1 : 0;
            ctx.time = 13000 + (i % 9000);
            sink += conditions.test(ctx) ? 1 : 0;
        }
        return sink;
    }
}
