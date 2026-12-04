package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import org.junit.jupiter.api.Test;

/** The Studio's inspector keeps LAYERED mode and every clip's layer rule through load, edits and save. */
class InspectorLayerTest {
    private static AudioSourceRef vanilla(String path) {
        return new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:" + path));
    }

    @Test
    void layeredCueRoundTripsAndClipEditsKeepTheLayer() {
        SoundCueProfile cue = new SoundCueProfile("Adaptive", List.of(
                new CueClip(vanilla("music.base"), ClipRange.FULL, LayerRule.ALWAYS),
                new CueClip(vanilla("music.drums"), ClipRange.FULL, LayerRule.COMBAT),
                new CueClip(vanilla("music.pads"), ClipRange.FULL, LayerRule.NIGHT)),
                PlaybackMode.LAYERED, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
        InspectorState state = new InspectorState();
        state.loadCue(cue);
        assertEquals(PlaybackMode.LAYERED, state.mode);
        assertEquals(cue.clips(), state.toCue().clips());
        assertEquals(PlaybackMode.LAYERED, state.toCue().mode());

        state.selectedClip = 1;
        ClipRange range = new ClipRange(10L, 2000L, 500L, 0f, 5);
        state.setSelectedRange(range);
        assertEquals(LayerRule.COMBAT, state.clip().layer(), "trimming keeps the layer");
        assertEquals(range, state.clip().range());
        state.setSelectedSource(vanilla("music.drums2"));
        assertEquals(LayerRule.COMBAT, state.clip().layer(), "swapping the sound keeps the layer");
        state.setSelectedLayer(LayerRule.RAIN);
        assertEquals(LayerRule.RAIN, state.toCue().clips().get(1).layer());
        assertEquals(LayerRule.NIGHT, state.toCue().clips().get(2).layer());
    }
}
