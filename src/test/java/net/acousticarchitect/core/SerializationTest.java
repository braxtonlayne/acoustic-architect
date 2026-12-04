package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.core.zone.ZoneTrigger;
import net.acousticarchitect.server.AcousticSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class SerializationTest {
    @Test
    void audioFormatExtensions() {
        assertEquals("ogg", AudioFormat.OGG.extension());
        assertEquals("wav", AudioFormat.WAV.extension());
    }

    @Test
    void clipRangeRoundTrip() {
        ClipRange r = new ClipRange(5L, 99999L, 1234L, -7.25f, 12);
        assertEquals(r, Fixtures.wireRoundTrip(r, ClipRange::write, ClipRange::read));
        assertEquals(r, ClipRange.load(r.save()));
        assertEquals(ClipRange.FULL, Fixtures.wireRoundTrip(ClipRange.FULL, ClipRange::write, ClipRange::read));
    }

    @Test
    void audioSourceAndClipRoundTrip() {
        for (CueClip clip : Fixtures.richCue().clips()) {
            assertEquals(clip, Fixtures.wireRoundTrip(clip, CueClip::write, CueClip::read));
            assertEquals(clip, CueClip.load(clip.save()));
            AudioSourceRef s = clip.source();
            assertEquals(s, Fixtures.wireRoundTrip(s, AudioSourceRef::write, AudioSourceRef::read));
            assertEquals(s, AudioSourceRef.load(s.save()));
        }
    }

    @Test
    void cueRoundTrip() {
        for (SoundCueProfile cue : List.of(SoundCueProfile.DEFAULT, Fixtures.richCue())) {
            assertEquals(cue, Fixtures.wireRoundTrip(cue, SoundCueProfile::write, SoundCueProfile::read));
            assertEquals(cue, SoundCueProfile.load(cue.save()));
        }
    }

    @Test
    void conditionsRoundTrip() {
        for (Conditions c : List.of(Conditions.ALWAYS, Fixtures.richConditions())) {
            assertEquals(c, Fixtures.wireRoundTrip(c, Conditions::write, Conditions::read));
            assertEquals(c, Conditions.load(c.save()));
        }
    }

    @Test
    void everyShapeRoundTrips() {
        for (ZoneShape shape : Fixtures.allShapes()) {
            ZoneShape wire = Fixtures.wireRoundTrip(shape, ZoneShape::write, ZoneShape::read);
            assertEquals(shape, wire);
            assertEquals(shape.type(), wire.type());
            assertEquals(shape, ZoneShape.load(ZoneShape.save(shape)));
            assertEquals(shape, ZoneShape.load(shape.save()));
            assertEquals(shape, shape.sanitized());
        }
    }

    @Test
    void floodRoomBitsUseLongArrayTag() {
        ZoneShape.FloodRoom room = (ZoneShape.FloodRoom) Fixtures.allShapes().get(3);
        CompoundTag tag = room.save();
        assertTrue(tag.contains("bits", Tag.TAG_LONG_ARRAY));
        assertTrue(tag.get("bits") instanceof LongArrayTag);
    }

    @Test
    void everyZoneRoundTrips() {
        for (ZoneShape shape : Fixtures.allShapes()) {
            AcousticZone zone = Fixtures.richZone(shape);
            assertEquals(zone, Fixtures.wireRoundTrip(zone, AcousticZone::write, AcousticZone::read));
            assertEquals(zone, AcousticZone.load(zone.save()));
            assertEquals(zone, zone.sanitized(), "valid zones are unchanged by sanitizing");
        }
        AcousticZone plain = AcousticZone.create(Fixtures.OWNER, "Steve", Fixtures.allShapes().get(0));
        assertEquals(plain, Fixtures.wireRoundTrip(plain, AcousticZone::write, AcousticZone::read));
        assertEquals(plain, AcousticZone.load(plain.save()));
    }

    @Test
    void everyBindingTargetRoundTrips() {
        for (BindingTarget t : Fixtures.allTargets()) {
            assertEquals(t, Fixtures.wireRoundTrip(t, BindingTarget::write, BindingTarget::read));
            assertEquals(t, BindingTarget.load(t.save()));
            AcousticBinding b = Fixtures.richBinding(t);
            assertEquals(b, Fixtures.wireRoundTrip(b, AcousticBinding::write, AcousticBinding::read));
            assertEquals(b, AcousticBinding.load(b.save()));
            assertEquals(b, b.sanitized());
        }
    }

    @Test
    void zoneDefaultsAndHelpers() {
        AcousticZone z = AcousticZone.create(Fixtures.OWNER, "Steve", Fixtures.allShapes().get(0));
        assertTrue(z.suppressVanillaMusic());
        assertTrue(z.hasTrigger(ZoneTrigger.WHILE_INSIDE));
        assertFalse(z.hasTrigger(ZoneTrigger.ON_ENTER));
        assertFalse(z.isEventDriven());
        assertTrue(z.withTriggersMask(ZoneTrigger.ON_ENTER.bit()).isEventDriven());
        assertTrue(z.withTriggersMask(ZoneTrigger.WHILE_INSIDE.bit() | ZoneTrigger.ON_EXIT.bit()).isEventDriven());
        assertTrue(z.withConditions(Fixtures.richConditions()).isEventDriven());
        assertNotNull(z.id());
        assertTrue(SoundCueProfile.DEFAULT.clips().get(0).source() instanceof AudioSourceRef.Vanilla);
    }

    @Test
    void triggerHelpers() {
        assertTrue(BindingTrigger.BLOCK_OPEN.isBlockTrigger());
        assertTrue(BindingTrigger.REDSTONE_ANALOG.isBlockTrigger());
        assertTrue(BindingTrigger.ENTITY_AGGRO.isEntityTrigger());
        assertTrue(BindingTrigger.ENTITY_PROXIMITY.isEntityTrigger());
        assertFalse(BindingTrigger.ENTITY_DEATH.isBlockTrigger());
        BindingTarget.Block b = new BindingTarget.Block(net.minecraft.core.BlockPos.asLong(-17, 90, 33));
        assertEquals(-17, b.x());
        assertEquals(90, b.y());
        assertEquals(33, b.z());
    }

    @Test
    void savedDataRoundTrip() {
        AcousticSavedData data = new AcousticSavedData();
        List<AcousticZone> zones = Fixtures.allShapes().stream().map(Fixtures::richZone).toList();
        zones.forEach(data::putZone);
        List<AcousticBinding> bindings = Fixtures.allTargets().stream().map(Fixtures::richBinding).toList();
        bindings.forEach(data::putBinding);
        assertTrue(data.isDirty());

        CompoundTag tag = data.save(new CompoundTag());
        assertEquals(AcousticSavedData.SCHEMA_VERSION, tag.getInt("version"));
        AcousticSavedData loaded = AcousticSavedData.load(tag);

        assertEquals(zones.size(), loaded.zones().size());
        for (AcousticZone z : zones) {
            assertEquals(z, loaded.getZone(z.id()));
        }
        assertEquals(bindings.size(), loaded.bindings().size());
        for (AcousticBinding b : bindings) {
            assertEquals(b, loaded.getBinding(b.id()));
        }
        // Indexes are rebuilt, not just the id maps.
        AcousticBinding[] at = loaded.bindings().at(((BindingTarget.Block) Fixtures.allTargets().get(0)).pos());
        assertNotNull(at);
        assertEquals(1, at.length);
        it.unimi.dsi.fastutil.objects.ObjectArrayList<AcousticZone> out = new it.unimi.dsi.fastutil.objects.ObjectArrayList<>();
        assertEquals(1, loaded.zones().collectAt(0.0, 66.0, 0.0, out));
        assertEquals(zones.get(0), out.get(0));
    }

    @Test
    void savedDataMutatorsMarkDirtyAndRemove() {
        AcousticSavedData data = new AcousticSavedData();
        assertFalse(data.isDirty());
        AcousticZone z = Fixtures.richZone(Fixtures.allShapes().get(1));
        data.putZone(z);
        assertTrue(data.isDirty());
        data.setDirty(false);
        assertNull(data.removeZone(UUID.randomUUID()));
        assertFalse(data.isDirty(), "removing nothing does not dirty");
        assertSame(z, data.removeZone(z.id()));
        assertTrue(data.isDirty());
        data.setDirty(false);
        AcousticBinding b = Fixtures.richBinding(Fixtures.allTargets().get(1));
        data.putBinding(b);
        assertTrue(data.isDirty());
        data.setDirty(false);
        assertSame(b, data.removeBinding(b.id()));
        assertTrue(data.isDirty());
        assertEquals(0, data.bindings().size());
    }

    @Test
    void savedDataSkipsCorruptEntries() {
        AcousticSavedData data = new AcousticSavedData();
        AcousticZone good = Fixtures.richZone(Fixtures.allShapes().get(0));
        data.putZone(good);
        CompoundTag tag = data.save(new CompoundTag());
        tag.getList("zones", Tag.TAG_COMPOUND).add(new CompoundTag());
        tag.getList("bindings", Tag.TAG_COMPOUND).add(new CompoundTag());
        AcousticSavedData loaded = AcousticSavedData.load(tag);
        assertEquals(1, loaded.zones().size());
        assertEquals(good, loaded.getZone(good.id()));
        assertEquals(0, loaded.bindings().size());
    }
}
