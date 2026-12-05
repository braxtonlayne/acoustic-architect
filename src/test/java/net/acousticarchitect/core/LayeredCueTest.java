package net.acousticarchitect.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

/** LAYERED cues: the per-clip layer rule through every serializer, and the stem cap. */
class LayeredCueTest {
    private static CueClip clip(int i, LayerRule layer) {
        return new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:music.stem" + i)),
                new ClipRange(0L, 96000L, 0L, 0f, 5), layer);
    }

    private static SoundCueProfile cue(PlaybackMode mode, int stems) {
        List<CueClip> clips = new ArrayList<>();
        for (int i = 0; i < stems; i++) {
            clips.add(clip(i, LayerRule.values()[i % LayerRule.values().length]));
        }
        return new SoundCueProfile("Stems", clips, mode, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
    }

    @Test
    void everyLayerRuleRoundTripsOnTheWireAndOnDisk() {
        for (LayerRule rule : LayerRule.values()) {
            CueClip c = clip(1, rule);
            assertEquals(c, Fixtures.wireRoundTrip(c, CueClip::write, CueClip::read));
            assertEquals(c, CueClip.load(c.save()));
            assertEquals(rule, c.sanitized().layer());
        }
    }

    @Test
    void aMissingOrUnknownLayerLoadsAsAlways() {
        CompoundTag tag = clip(1, LayerRule.NIGHT).save();
        tag.remove("layer");
        assertEquals(LayerRule.ALWAYS, CueClip.load(tag).layer(), "saves from before layers");
        tag.putString("layer", "BLOOD_MOON");
        assertEquals(LayerRule.ALWAYS, CueClip.load(tag).layer(), "a rule from a newer version");
        assertFalse(clip(1, LayerRule.ALWAYS).save().contains("layer"), "the default is not written");
        assertEquals(LayerRule.ALWAYS, new CueClip(clip(1, LayerRule.DAY).source(), ClipRange.FULL).layer());
    }

    @Test
    void layeredIsAppendedAndRoundTrips() {
        PlaybackMode[] modes = PlaybackMode.values();
        assertEquals(PlaybackMode.SEQUENCE, modes[modes.length - 1], "ordinals are serialized: append only");
        assertEquals(modes.length - 3, PlaybackMode.LAYERED.ordinal());
        assertEquals(PlaybackMode.SCATTER, modes[modes.length - 2]);
        assertFalse(PlaybackMode.SCATTER.loops());
        assertFalse(PlaybackMode.SEQUENCE.loops());
        assertEquals(3, PlaybackMode.SHUFFLE_PLAYLIST.ordinal());
        assertTrue(PlaybackMode.LAYERED.loops());
        assertTrue(PlaybackMode.LOOP.loops());
        assertFalse(PlaybackMode.ONE_SHOT.loops());
        SoundCueProfile layered = cue(PlaybackMode.LAYERED, 4);
        assertEquals(layered, Fixtures.wireRoundTrip(layered, SoundCueProfile::write, SoundCueProfile::read));
        assertEquals(layered, SoundCueProfile.load(layered.save()));
    }

    @Test
    void sanitizedCapsOnlyLayeredCuesAtFourStems() {
        SoundCueProfile layered = cue(PlaybackMode.LAYERED, 7).sanitized();
        assertEquals(SoundCueProfile.MAX_LAYERS, layered.clips().size());
        assertEquals(LayerRule.COMBAT, layered.clips().get(1).layer(), "layers survive sanitizing");
        assertEquals(7, cue(PlaybackMode.LOOP, 7).sanitized().clips().size());
        assertEquals(7, cue(PlaybackMode.SHUFFLE_PLAYLIST, 7).sanitized().clips().size());
    }

    @Test
    void byNameFindsEveryRule() {
        for (LayerRule rule : LayerRule.values()) {
            assertEquals(rule, LayerRule.byName(rule.name()));
        }
        assertEquals(LayerRule.ALWAYS, LayerRule.byName(""));
    }
}
