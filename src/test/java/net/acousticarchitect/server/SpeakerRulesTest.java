package net.acousticarchitect.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.item.ReelData;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class SpeakerRulesTest {
    private static final UUID OWNER = new UUID(1, 2);
    private static final long POS = BlockPos.asLong(10, 64, -5);

    private static SoundCueProfile cue(String name, String sound) {
        return new SoundCueProfile(name, List.of(new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId(sound)),
                ClipRange.FULL)), PlaybackMode.ONE_SHOT, 0.8f, 1.2f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
    }

    @Test
    void defaultBindingHasTheSpeakerDefaults() {
        AcousticBinding b = SpeakerRules.defaultBinding(OWNER, "Steve", POS, null);
        assertEquals(new BindingTarget.Block(POS), b.target());
        assertEquals(BindingTrigger.REDSTONE_RISING.bit(), b.triggersMask());
        assertEquals(SpatialMode.POSITIONAL_3D, b.spatialMode());
        assertEquals(Channel.SFX, b.channel());
        assertEquals("Speaker", b.label());
        assertEquals(OWNER, b.ownerUuid());
        assertEquals("Steve", b.ownerName());
        assertEquals(SpeakerRules.DEFAULT_CUE, b.cue());
        assertEquals(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:block.note_block.chime")),
                b.cue().clips().get(0).source());
        assertEquals(new Directivity(true, true, 0f, 0f, 90f, 180f, 0.3f), b.directivity());
        assertTrue(b.directivity().followFacing());
    }

    @Test
    void defaultBindingSurvivesSanitizingAndSaving() {
        AcousticBinding b = SpeakerRules.defaultBinding(OWNER, "Steve", POS, null);
        assertEquals(b, b.sanitized());
        assertEquals(b, AcousticBinding.load(b.save()));
    }

    @Test
    void eachSpeakerGetsItsOwnId() {
        assertNotEquals(SpeakerRules.defaultBinding(OWNER, "Steve", POS, null).id(),
                SpeakerRules.defaultBinding(OWNER, "Steve", POS, null).id());
    }

    @Test
    void reelCueReplacesTheDefaultCue() {
        SoundCueProfile copied = cue("Bell", "minecraft:block.bell.use");
        ReelData reel = new ReelData(copied, Conditions.ALWAYS, true,
                BindingTrigger.REDSTONE_FALLING.bit() | BindingTrigger.BLOCK_INTERACT.bit(), false);
        AcousticBinding b = SpeakerRules.defaultBinding(OWNER, "Steve", POS, reel);
        assertEquals(copied, b.cue());
        assertTrue(b.muteVanillaSound());
        assertEquals(BindingTrigger.REDSTONE_FALLING.bit() | BindingTrigger.BLOCK_INTERACT.bit(), b.triggersMask());
        // Everything else about the speaker stays.
        assertEquals("Speaker", b.label());
        assertEquals(SpatialMode.POSITIONAL_3D, b.spatialMode());
        assertEquals(SpeakerRules.CONE, b.directivity());
        assertEquals(new BindingTarget.Block(POS), b.target());
    }

    @Test
    void reelCopiedFromAZoneKeepsTheRedstoneTrigger() {
        ReelData reel = new ReelData(cue("Zone cue", "minecraft:ambient.cave"), Conditions.ALWAYS, false, 0b111, true);
        AcousticBinding b = SpeakerRules.defaultBinding(OWNER, "Steve", POS, reel);
        assertEquals("Zone cue", b.cue().cueName());
        assertEquals(BindingTrigger.REDSTONE_RISING.bit(), b.triggersMask());
    }

    @Test
    void reelWithOnlyEntityTriggersFallsBackToTheRedstoneTrigger() {
        ReelData reel = new ReelData(cue("Boss", "minecraft:entity.wither.spawn"), Conditions.ALWAYS, false,
                BindingTrigger.ENTITY_AGGRO.bit(), false);
        assertEquals(BindingTrigger.REDSTONE_RISING.bit(),
                SpeakerRules.defaultBinding(OWNER, "Steve", POS, reel).triggersMask());
    }

    @Test
    void grantedPlacementIsBound() {
        SpeakerRules.Outcome o = SpeakerRules.outcome(ZoneService.Result.ok("message.acoustic_architect.binding_saved",
                "Speaker"));
        assertTrue(o.bound());
        assertEquals(SpeakerRules.KEY_BOUND, o.key());
    }

    @Test
    void deniedPlacementIsUnboundAndCarriesTheReason() {
        SpeakerRules.Outcome claimed = SpeakerRules.outcome(ZoneService.Result.fail("error.acoustic_architect.claimed"));
        assertFalse(claimed.bound());
        assertEquals(SpeakerRules.KEY_UNBOUND, claimed.key());
        assertEquals("error.acoustic_architect.claimed", claimed.reasonKey());
        SpeakerRules.Outcome full = SpeakerRules.outcome(ZoneService.Result.fail("error.acoustic_architect.limit", "16"));
        assertEquals(List.of("16"), full.reasonArgs());
        SpeakerRules.Outcome denial = SpeakerRules.outcome(ZoneService.Result.denied(ZoneRules.Denial.NOT_OWNER));
        assertFalse(denial.bound());
        assertEquals(ZoneRules.Denial.NOT_OWNER.key(), denial.reasonKey());
    }

    @Test
    void removalMatchesOnlyBindingsOnThatBlock() {
        AcousticBinding here = SpeakerRules.defaultBinding(OWNER, "Steve", POS, null);
        AcousticBinding elsewhere = SpeakerRules.defaultBinding(OWNER, "Steve", POS + 1, null);
        AcousticBinding entity = AcousticBinding.create(OWNER, "Steve", new BindingTarget.Entity(new UUID(3, 4)),
                BindingTrigger.ENTITY_HURT.bit());
        assertTrue(SpeakerRules.attachedTo(here, POS));
        assertFalse(SpeakerRules.attachedTo(elsewhere, POS));
        assertFalse(SpeakerRules.attachedTo(entity, POS));
    }
}
