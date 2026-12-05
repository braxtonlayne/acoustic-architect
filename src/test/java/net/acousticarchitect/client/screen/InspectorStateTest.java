package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.core.zone.ZoneTrigger;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class InspectorStateTest {
    private static AudioSourceRef vanilla(String path) {
        return new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:" + path));
    }

    @Test
    void zoneSurvivesTheRoundTripForEveryShape() {
        for (ZoneShape shape : Fixtures.allShapes()) {
            AcousticZone zone = Fixtures.richZone(shape);
            InspectorState state = new InspectorState();
            state.load(zone);
            assertEquals(InspectorState.Kind.ZONE, state.kind);
            assertEquals(shape.type(), state.shapeType);
            assertEquals(zone, state.toZone(), "shape " + shape.type());
            assertFalse(state.needsFloodSolve(), "an unchanged zone never needs the flood fill");
        }
    }

    @Test
    void loadingASecondRecordLeavesNothingOfTheFirst() {
        InspectorState state = new InspectorState();
        state.load(Fixtures.richZone(Fixtures.allShapes().get(3)));
        AcousticZone plain = AcousticZone.create(Fixtures.OWNER, "Steve", Fixtures.allShapes().get(0));
        state.load(plain);
        assertEquals(plain, state.toZone());
        assertNull(state.floodRoom);
    }

    @Test
    void bindingSurvivesTheRoundTripForEveryTarget() {
        for (BindingTarget target : Fixtures.allTargets()) {
            AcousticBinding binding = Fixtures.richBinding(target);
            InspectorState state = new InspectorState();
            state.load(binding);
            assertEquals(target instanceof BindingTarget.Block ? InspectorState.Kind.BLOCK
                    : InspectorState.Kind.ENTITY, state.kind);
            assertEquals(binding, state.toBinding(), "target " + target);
        }
    }

    @Test
    void aZoneDraftIsNotABinding() {
        InspectorState state = new InspectorState();
        state.load(Fixtures.richZone(Fixtures.allShapes().get(0)));
        assertThrows(IllegalStateException.class, state::toBinding);
    }

    @Test
    void editedFieldsReachTheRecord() {
        InspectorState state = new InspectorState();
        state.load(Fixtures.richZone(Fixtures.allShapes().get(0)));
        state.label = "Hall";
        state.priority = 3;
        state.volume = 0.25f;
        state.setTrigger(ZoneTrigger.ON_EXIT.bit(), true);
        state.setTrigger(ZoneTrigger.ON_ENTER.bit(), false);
        AcousticZone zone = state.toZone();
        assertEquals("Hall", zone.label());
        assertEquals(3, zone.priority());
        assertEquals(0.25f, zone.cue().volume());
        assertEquals(ZoneTrigger.ON_EXIT.bit() | ZoneTrigger.WHILE_INSIDE.bit(), zone.triggersMask());
        assertTrue(state.hasZoneTrigger(ZoneTrigger.ON_EXIT));
        assertFalse(state.hasZoneTrigger(ZoneTrigger.ON_ENTER));
    }

    @Test
    void reverbChoiceReachesTheRecord() {
        InspectorState state = new InspectorState();
        state.load(AcousticZone.create(Fixtures.OWNER, "Steve", Fixtures.allShapes().get(0)));
        assertEquals(ReverbPreset.NONE, state.reverbPreset);
        assertEquals(0f, state.reverbMix);
        state.setReverbPreset(ReverbPreset.AUTO);
        assertEquals(ZoneAcoustics.DEFAULT_MIX, state.reverbMix, "picking a reverb makes it audible");
        state.reverbMix = 0.8f;
        state.setReverbPreset(ReverbPreset.CAVE);
        assertEquals(0.8f, state.reverbMix, "a chosen level is kept");
        assertEquals(new ZoneAcoustics(ReverbPreset.CAVE, 0.8f), state.toZone().acoustics());
    }

    @Test
    void aBoxBecomesTheRoundShapeThatFillsIt() {
        InspectorState state = new InspectorState();
        state.load(AcousticZone.create(Fixtures.OWNER, "Steve",
                new ZoneShape.Box(new BlockPos(0, 60, 0), new BlockPos(9, 63, 19))));
        state.setShapeType(ShapeType.CYLINDER);
        ZoneShape.Cylinder cylinder = assertInstanceOf(ZoneShape.Cylinder.class, state.shape());
        assertEquals(5.0, cylinder.center().x);
        assertEquals(10.0, cylinder.center().z);
        assertEquals(10f, cylinder.radius());
        assertEquals(60f, cylinder.bottomY());
        assertEquals(64f, cylinder.topY());

        state.setShapeType(ShapeType.BOX);
        ZoneShape box = state.shape();
        assertEquals(ShapeType.BOX, box.type());
        assertEquals(60, box.minY());
        assertTrue(box.minX() <= 0 && box.maxX() >= 9 && box.minZ() <= 0 && box.maxZ() >= 19,
                "the box around the cylinder holds the original box");
    }

    @Test
    void aNewFloodRoomGoesThroughTheServersFill() {
        InspectorState state = new InspectorState();
        state.load(AcousticZone.create(Fixtures.OWNER, "Steve",
                new ZoneShape.Box(new BlockPos(0, 60, 0), new BlockPos(4, 62, 4))));
        state.floodOrigin = new BlockPos(2, 61, 2);
        state.setShapeType(ShapeType.FLOOD_ROOM);
        assertTrue(state.needsFloodSolve());
        ZoneShape template = state.shape();
        assertEquals(ShapeType.BOX, template.type(), "the template shape is a placeholder the server ignores");
        assertEquals(2, template.minX());
        assertEquals(61, template.minY());
    }

    @Test
    void aSolvedFloodRoomIsKeptUntilARefillIsAsked() {
        ZoneShape room = Fixtures.allShapes().get(3);
        InspectorState state = new InspectorState();
        state.load(Fixtures.richZone(room));
        state.setShapeType(ShapeType.BOX);
        state.setShapeType(ShapeType.FLOOD_ROOM);
        assertSame(room, state.shape());
        assertFalse(state.needsFloodSolve());
        state.reflood = true;
        assertTrue(state.needsFloodSolve());
    }

    @Test
    void entityScopeSwitchesBetweenTheMobAndTheTwoRules() {
        UUID mob = new UUID(9, 8);
        InspectorState state = new InspectorState();
        state.load(Fixtures.richBinding(new BindingTarget.Entity(mob)));
        assertEquals(InspectorState.EntityScope.THIS_MOB, state.entityScope());
        assertFalse(state.canUseScope(InspectorState.EntityScope.EVERY_OF_TYPE));
        state.setEntityScope(InspectorState.EntityScope.EVERY_OF_TYPE);
        assertEquals(InspectorState.EntityScope.THIS_MOB, state.entityScope(), "no type known: nothing changes");

        state.entityType = CoreCodec.parseId("minecraft:cow");
        state.entityName = "Bessie";
        state.setEntityScope(InspectorState.EntityScope.EVERY_OF_TYPE);
        assertEquals(new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:cow"), null), state.target);
        assertEquals(InspectorState.EntityScope.EVERY_OF_TYPE, state.entityScope());
        state.setEntityScope(InspectorState.EntityScope.CUSTOM_NAME);
        assertEquals(new BindingTarget.EntityRule(null, "Bessie"), state.target);
        assertEquals(InspectorState.EntityScope.CUSTOM_NAME, state.entityScope());
        state.setEntityScope(InspectorState.EntityScope.THIS_MOB);
        assertEquals(new BindingTarget.Entity(mob), state.target);
    }

    @Test
    void blockAndEntityTriggersDoNotOverlap() {
        int block = InspectorState.allowedBindingTriggers(InspectorState.Kind.BLOCK);
        int entity = InspectorState.allowedBindingTriggers(InspectorState.Kind.ENTITY);
        int world = InspectorState.allowedBindingTriggers(InspectorState.Kind.WORLD);
        assertEquals(0, block & entity);
        assertEquals(0, (block | entity) & world);
        assertEquals(0, InspectorState.allowedBindingTriggers(InspectorState.Kind.ZONE));
        int all = 0;
        for (BindingTrigger trigger : BindingTrigger.values()) {
            all |= trigger.bit();
        }
        assertEquals(all, block | entity | world, "every trigger belongs to blocks, entities or world events");
    }

    @Test
    void theClipperEditsOnlyTheSelectedClip() {
        InspectorState state = new InspectorState();
        state.loadCue(Fixtures.richCue());
        SoundCueProfile before = state.toCue();
        state.selectedClip = 1;
        ClipRange range = new ClipRange(10L, 2000L, 500L, 1.5f, 5);
        state.setSelectedRange(range);
        SoundCueProfile after = state.toCue();
        assertEquals(range, after.clips().get(1).range());
        assertEquals(before.clips().get(1).source(), after.clips().get(1).source());
        assertEquals(before.clips().get(0), after.clips().get(0));
        assertEquals(before.clips().get(2), after.clips().get(2));

        state.setSelectedSource(vanilla("block.note_block.harp"));
        assertEquals(ClipRange.FULL, state.clip().range(), "a new sound starts from the whole file");
    }

    @Test
    void playlistEditsKeepTheSelectionOnTheMovedClip() {
        InspectorState state = new InspectorState();
        state.loadCue(Fixtures.richCue());
        state.selectedClip = 0;
        AudioSourceRef harp = vanilla("block.note_block.harp");
        assertTrue(state.addClip(harp));
        assertEquals(1, state.selectedClip);
        assertEquals(harp, state.clip().source());
        assertEquals(4, state.clips.size());

        state.moveSelectedClip(2);
        assertEquals(3, state.selectedClip);
        assertEquals(harp, state.clip().source());
        state.moveSelectedClip(1);
        assertEquals(3, state.selectedClip, "already last");

        state.removeSelectedClip();
        assertEquals(2, state.selectedClip);
        assertEquals(Fixtures.richCue().clips(), state.toCue().clips());
    }

    @Test
    void aFullCueTakesNoMoreClips() {
        InspectorState state = new InspectorState();
        AudioSourceRef harp = vanilla("block.note_block.harp");
        while (state.clips.size() < SoundCueProfile.MAX_CLIPS) {
            assertTrue(state.addClip(harp));
        }
        int selected = state.selectedClip;
        assertFalse(state.addClip(harp));
        assertEquals(SoundCueProfile.MAX_CLIPS, state.clips.size());
        assertEquals(selected, state.selectedClip);
    }
}
