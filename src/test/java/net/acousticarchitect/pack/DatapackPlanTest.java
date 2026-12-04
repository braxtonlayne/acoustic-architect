package net.acousticarchitect.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class DatapackPlanTest {
    private static final UUID NIL = new UUID(0, 0);

    private static ZonePack file(String dimension, BlockPos origin, int zones) {
        List<AcousticZone> list = new java.util.ArrayList<>();
        for (int i = 0; i < zones; i++) {
            list.add(Fixtures.richZone(new ZoneShape.Box(new BlockPos(i * 20, 0, 0), new BlockPos(i * 20 + 5, 5, 5)))
                    .withLabel("Z" + i));
        }
        return new ZonePack(ZonePack.VERSION, origin, dimension == null ? null : CoreCodec.parseId(dimension), list,
                List.of(Fixtures.richBinding(new net.acousticarchitect.core.binding.BindingTarget.Block(
                        BlockPos.asLong(1, 2, 3)))), List.of());
    }

    @Test
    void idsAreDeterministicAndZonesLandAtTheFileOrigin() {
        Map<ResourceLocation, ZonePack> files = new HashMap<>();
        files.put(CoreCodec.parseId("ns:cave/music"), file(null, new BlockPos(1000, 60, 2000), 2));
        Map<ResourceLocation, DatapackPlan.Desired> a = DatapackPlan.compute(files, NIL, "datapack");
        Map<ResourceLocation, DatapackPlan.Desired> b = DatapackPlan.compute(files, NIL, "datapack");
        assertEquals(a, b);
        DatapackPlan.Desired overworld = a.get(DatapackPlan.DEFAULT_DIMENSION);
        assertEquals(2, overworld.zones().size());
        UUID first = UUID.nameUUIDFromBytes("ns:cave/music#0".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        AcousticZone zone = overworld.zones().get(first);
        assertEquals(NIL, zone.ownerUuid());
        assertEquals("datapack", zone.ownerName());
        assertEquals(1000, zone.shape().minX());
        assertEquals(60, zone.shape().minY());
        assertEquals(2000, zone.shape().minZ());
        assertEquals(1, overworld.bindings().size());
        assertTrue(overworld.bindings().containsKey(
                UUID.nameUUIDFromBytes("ns:cave/music#b0".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    }

    @Test
    void filesAreGroupedByDimension() {
        Map<ResourceLocation, ZonePack> files = new HashMap<>();
        files.put(CoreCodec.parseId("ns:a"), file("minecraft:the_nether", BlockPos.ZERO, 1));
        files.put(CoreCodec.parseId("ns:b"), file(null, BlockPos.ZERO, 3));
        Map<ResourceLocation, DatapackPlan.Desired> plan = DatapackPlan.compute(files, NIL, "datapack");
        assertEquals(1, plan.get(CoreCodec.parseId("minecraft:the_nether")).zones().size());
        assertEquals(3, plan.get(DatapackPlan.DEFAULT_DIMENSION).zones().size());
    }

    @Test
    void reloadingTheSameFilesChangesNothing() {
        Map<ResourceLocation, ZonePack> files = Map.of(CoreCodec.parseId("ns:a"), file(null, BlockPos.ZERO, 3));
        DatapackPlan.Desired now = DatapackPlan.compute(files, NIL, "datapack").get(DatapackPlan.DEFAULT_DIMENSION);
        DatapackPlan.Desired again = DatapackPlan.compute(files, NIL, "datapack").get(DatapackPlan.DEFAULT_DIMENSION);
        assertTrue(DatapackPlan.diff(now.zones(), again.zones()).isEmpty());
        assertTrue(DatapackPlan.diff(now.bindings(), again.bindings()).isEmpty());
    }

    @Test
    void diffReportsAddedUpdatedAndRemoved() {
        ResourceLocation a = CoreCodec.parseId("ns:a");
        ResourceLocation b = CoreCodec.parseId("ns:b");
        Map<UUID, AcousticZone> existing = DatapackPlan.compute(Map.of(a, file(null, BlockPos.ZERO, 3)), NIL,
                "datapack").get(DatapackPlan.DEFAULT_DIMENSION).zones();

        // Datapack edited: a#0 relabelled, a#1 unchanged, a#2 deleted, and a new file b adds b#0.
        ZonePack shrunk = file(null, BlockPos.ZERO, 2);
        List<AcousticZone> zones = new java.util.ArrayList<>(shrunk.zones());
        zones.set(0, zones.get(0).withLabel("Renamed"));
        ZonePack changed = new ZonePack(ZonePack.VERSION, BlockPos.ZERO, null, zones, shrunk.bindings(), List.of());
        Map<UUID, AcousticZone> desired = DatapackPlan.compute(Map.of(a, changed, b, file(null, BlockPos.ZERO, 1)),
                NIL, "datapack").get(DatapackPlan.DEFAULT_DIMENSION).zones();

        DatapackPlan.Diff<AcousticZone> diff = DatapackPlan.diff(existing, desired);
        assertEquals(1, diff.added().size());
        assertEquals(UUID.nameUUIDFromBytes("ns:b#0".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                diff.added().get(0).id());
        assertEquals(1, diff.updated().size());
        assertEquals("Renamed", diff.updated().get(0).label());
        assertEquals(List.of(UUID.nameUUIDFromBytes("ns:a#2".getBytes(java.nio.charset.StandardCharsets.UTF_8))),
                diff.removed());
    }

    @Test
    void diffOnPlainMaps() {
        UUID a = new UUID(1, 1);
        UUID b = new UUID(1, 2);
        UUID c = new UUID(1, 3);
        Map<UUID, String> existing = Map.of(a, "same", b, "old", c, "gone");
        Map<UUID, String> desired = Map.of(a, "same", b, "new", new UUID(1, 4), "fresh");
        DatapackPlan.Diff<String> diff = DatapackPlan.diff(existing, desired);
        assertEquals(List.of("fresh"), diff.added());
        assertEquals(List.of("new"), diff.updated());
        assertEquals(List.of(c), diff.removed());
        assertTrue(DatapackPlan.diff(Map.of(), Map.<UUID, String>of()).isEmpty());
    }

    @Test
    void bindingsOfAFileAreSanitizedLikeEditedOnes() {
        ZonePack pack = file(null, BlockPos.ZERO, 0);
        AcousticBinding raw = pack.bindings().get(0);
        DatapackPlan.Desired desired = DatapackPlan.compute(Map.of(CoreCodec.parseId("ns:a"), pack), NIL, "datapack")
                .get(DatapackPlan.DEFAULT_DIMENSION);
        assertEquals(raw.sanitized().label(), desired.bindings().values().iterator().next().label());
    }
}
