package net.acousticarchitect.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class ZonePackTest {
    private static final BlockPos ORIGIN = new BlockPos(1200, 64, -3400);

    private static List<AcousticZone> worldZones() {
        List<AcousticZone> zones = new ArrayList<>();
        for (ZoneShape shape : Fixtures.allShapes()) {
            // Move every shape near the origin so the pack's relative positions are small.
            zones.add(Fixtures.richZone(PackTransform.shift(shape, ORIGIN.getX(), ORIGIN.getY(), ORIGIN.getZ())));
        }
        return zones;
    }

    private static List<AcousticBinding> worldBindings() {
        List<AcousticBinding> bindings = new ArrayList<>();
        for (BindingTarget target : Fixtures.allTargets()) {
            bindings.add(PackTransform.shift(Fixtures.richBinding(target), ORIGIN.getX(), ORIGIN.getY(), ORIGIN.getZ()));
        }
        return bindings;
    }

    @Test
    void exportStoresRelativePositionsAndSkipsEntityUuidBindings() {
        ZonePack pack = ZonePack.fromWorld(ORIGIN, worldZones(), worldBindings());
        assertEquals(4, pack.zones().size());
        assertEquals(4, pack.bindings().size(), "block + three rules, not the single-entity binding");
        assertEquals(ORIGIN, pack.origin());
        for (int i = 0; i < 4; i++) {
            assertEquals(Fixtures.allShapes().get(i), pack.zones().get(i).shape());
        }
        assertEquals(List.of(Fixtures.SHA, "f".repeat(64)), pack.audio(), "sorted, every custom hash once");
        assertEquals("My Song", pack.audioNames().get(Fixtures.SHA));
    }

    @Test
    void jsonRoundTripKeepsEverything() throws PackException {
        ZonePack pack = ZonePack.fromWorld(ORIGIN, worldZones(), worldBindings());
        ZonePack back = ZonePack.fromJson(pack.toJson().toString());
        assertEquals(pack, back);
    }

    @Test
    void placingAtTheOriginRebuildsTheWorldAndFreshIdsNeverCollide() {
        List<AcousticZone> zones = worldZones();
        ZonePack pack = ZonePack.fromWorld(ORIGIN, zones, worldBindings());
        UUID owner = new UUID(5, 5);
        ZonePack.Placed first = pack.place(ORIGIN, ZonePack.RANDOM_IDS, owner, "Importer");
        ZonePack.Placed second = pack.place(ORIGIN, ZonePack.RANDOM_IDS, owner, "Importer");
        Set<UUID> ids = new HashSet<>();
        for (AcousticZone z : first.zones()) {
            assertTrue(ids.add(z.id()));
        }
        for (AcousticZone z : second.zones()) {
            assertTrue(ids.add(z.id()), "second import must not reuse an id");
        }
        for (AcousticBinding b : first.bindings()) {
            assertTrue(ids.add(b.id()));
        }
        for (AcousticBinding b : second.bindings()) {
            assertTrue(ids.add(b.id()));
        }
        for (UUID id : ids) {
            for (AcousticZone original : zones) {
                assertNotEquals(original.id(), id);
            }
        }
        for (int i = 0; i < zones.size(); i++) {
            AcousticZone placed = first.zones().get(i);
            assertEquals(owner, placed.ownerUuid());
            assertEquals("Importer", placed.ownerName());
            assertEquals(zones.get(i).shape(), placed.shape());
            assertEquals(zones.get(i).cue(), placed.cue());
            assertEquals(zones.get(i).acoustics(), placed.acoustics());
        }
    }

    @Test
    void placingElsewhereShiftsEverything() {
        ZonePack pack = ZonePack.fromWorld(ORIGIN, worldZones(), worldBindings());
        BlockPos dest = new BlockPos(-50, 10, 80);
        ZonePack.Placed placed = pack.place(dest, ZonePack.RANDOM_IDS, Fixtures.OWNER, "X");
        for (int i = 0; i < placed.zones().size(); i++) {
            ZoneShape expected = Fixtures.allShapes().get(i);
            ZoneShape shape = placed.zones().get(i).shape();
            assertEquals(expected.minX() + dest.getX(), shape.minX());
            assertEquals(expected.minY() + dest.getY(), shape.minY());
            assertEquals(expected.maxZ() + dest.getZ(), shape.maxZ());
        }
        BindingTarget.Block block = (BindingTarget.Block) placed.bindings().get(0).target();
        BindingTarget.Block original = (BindingTarget.Block) Fixtures.allTargets().get(0);
        assertEquals(original.x() + dest.getX(), block.x());
        assertEquals(original.y() + dest.getY(), block.y());
        assertEquals(original.z() + dest.getZ(), block.z());
    }

    @Test
    void deterministicIdsAreStableAndDistinct() {
        ZonePack.IdSource a = ZonePack.deterministicIds("ns:cave/music");
        ZonePack.IdSource again = ZonePack.deterministicIds("ns:cave/music");
        ZonePack.IdSource other = ZonePack.deterministicIds("ns:cave/other");
        assertEquals(a.zone(0), again.zone(0));
        assertEquals(a.binding(3), again.binding(3));
        assertNotEquals(a.zone(0), a.zone(1));
        assertNotEquals(a.zone(0), a.binding(0));
        assertNotEquals(a.zone(0), other.zone(0));
        assertEquals(UUID.nameUUIDFromBytes("ns:cave/music#0".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                a.zone(0));
    }

    @Test
    void malformedJsonIsRefusedWithAMessage() {
        JsonObject good = ZonePack.fromWorld(ORIGIN, worldZones(), List.of()).toJson();
        assertThrows(PackException.class, () -> ZonePack.fromJson("not json"));
        assertThrows(PackException.class, () -> ZonePack.fromJson("[1,2]"));
        JsonObject wrongVersion = good.deepCopy();
        wrongVersion.addProperty("version", 99);
        assertThrows(PackException.class, () -> ZonePack.fromJson(wrongVersion.toString()));
        JsonObject badSnbt = good.deepCopy();
        badSnbt.getAsJsonArray("zones").set(0, new com.google.gson.JsonPrimitive("{id:"));
        assertThrows(PackException.class, () -> ZonePack.fromJson(badSnbt.toString()));
        JsonObject badZone = good.deepCopy();
        badZone.getAsJsonArray("zones").set(0, new com.google.gson.JsonPrimitive("{}"));
        assertThrows(PackException.class, () -> ZonePack.fromJson(badZone.toString()));
        JsonObject badAudio = good.deepCopy();
        badAudio.getAsJsonArray("audio").add("../../etc/passwd");
        assertThrows(PackException.class, () -> ZonePack.fromJson(badAudio.toString()));
        JsonObject badDimension = good.deepCopy();
        badDimension.addProperty("dimension", "NOT VALID");
        assertThrows(PackException.class, () -> ZonePack.fromJson(badDimension.toString()));
    }

    @Test
    void tooManyEntriesAreRefused() {
        JsonObject root = ZonePack.fromWorld(ORIGIN, worldZones(), List.of()).toJson();
        com.google.gson.JsonArray zones = new com.google.gson.JsonArray();
        for (int i = 0; i <= ZonePack.MAX_ENTRIES; i++) {
            zones.add("{}");
        }
        root.add("zones", zones);
        assertThrows(PackException.class, () -> ZonePack.fromJson(root.toString()));
    }

    @Test
    void entityUuidBindingsInAFileAreDropped() throws PackException {
        ZonePack withEntity = new ZonePack(ZonePack.VERSION, BlockPos.ZERO, null, List.of(),
                List.of(Fixtures.richBinding(new BindingTarget.Entity(new UUID(3, 3))),
                        Fixtures.richBinding(Fixtures.allTargets().get(2))), List.of());
        ZonePack back = ZonePack.fromJson(withEntity.toJson().toString());
        assertEquals(1, back.bindings().size());
        assertFalse(back.bindings().get(0).target() instanceof BindingTarget.Entity);
    }
}
