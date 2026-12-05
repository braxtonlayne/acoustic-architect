package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.acousticarchitect.client.studio.AudioImporter;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ZoneTrigger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The Studio builds some translation keys at run time; these make sure each one has English text. */
class StudioLangTest {
    private static JsonObject lang;

    @BeforeAll
    static void readLang() throws IOException {
        InputStream in = StudioLangTest.class.getResourceAsStream("/assets/acoustic_architect/lang/en_us.json");
        assertNotNull(in, "en_us.json is on the classpath");
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            lang = JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void assertTranslated(String key) {
        assertTrue(lang.has(key), "missing translation: " + key);
        assertFalse(lang.get(key).getAsString().isBlank(), "empty translation: " + key);
    }

    @Test
    void enumKeysAreSnakeCase() {
        assertEquals("screen.acoustic_architect.enum.playback_mode.one_shot",
                StudioKeys.enumKey(PlaybackMode.ONE_SHOT));
        assertEquals("screen.acoustic_architect.enum.channel.music", StudioKeys.enumKey(Channel.MUSIC));
        assertEquals("screen.acoustic_architect.enum.entity_scope.every_of_type",
                StudioKeys.enumKey(InspectorState.EntityScope.EVERY_OF_TYPE));
        assertEquals("screen.acoustic_architect.enum.stage.done", StudioKeys.enumKey(AudioImporter.Stage.DONE));
    }

    @Test
    void everyEnumShownInTheStudioHasAName() {
        List<Enum<?>> shown = new ArrayList<>();
        shown.addAll(List.of(Channel.values()));
        shown.addAll(List.of(ShapeType.values()));
        shown.addAll(List.of(SpatialMode.values()));
        shown.addAll(List.of(ReverbPreset.values()));
        shown.addAll(List.of(PlaybackMode.values()));
        shown.addAll(List.of(LayerRule.values()));
        shown.addAll(List.of(TimeOfDay.values()));
        shown.addAll(List.of(Weather.values()));
        shown.addAll(List.of(AnalogMapping.values()));
        shown.addAll(List.of(ZoneTrigger.values()));
        shown.addAll(List.of(BindingTrigger.values()));
        shown.addAll(List.of(InspectorState.EntityScope.values()));
        shown.addAll(List.of(AudioImporter.Stage.values()));
        shown.addAll(List.of(Falloff.values()));
        shown.addAll(List.of(Tempo.Quantize.values()));
        for (Enum<?> value : shown) {
            assertTranslated(StudioKeys.enumKey(value));
        }
    }

    @Test
    void reverbControlsAreNamedAndExplained() {
        for (String key : List.of("inspector.section.acoustics", "inspector.reverb", "inspector.reverb.auto",
                "inspector.reverb_mix")) {
            assertTranslated(StudioKeys.SCREEN + key);
        }
        for (String key : List.of("inspector.reverb", "inspector.reverb_mix")) {
            assertTranslated(StudioKeys.TOOLTIP + key);
            assertTrue(lang.get(StudioKeys.TOOLTIP + key).getAsString().contains("EFX"),
                    key + " says that reverb needs EFX");
        }
        String auto = lang.get(StudioKeys.enumKey(ReverbPreset.AUTO)).getAsString();
        String shortAuto = lang.get(StudioKeys.SCREEN + "inspector.reverb.auto").getAsString();
        assertTrue(auto.toLowerCase(Locale.ROOT).contains("room"), "AUTO says that it sizes from the room");
        assertTrue(auto.startsWith(shortAuto) && shortAuto.length() < auto.length(),
                "the short name for narrow columns is the start of the full one");
    }

    @Test
    void layerControlsAreNamedAndExplained() {
        for (String key : List.of("inspector.layer", "inspector.layer_overflow", "playlist.layer_unused")) {
            assertTranslated(StudioKeys.SCREEN + key);
        }
        for (String key : List.of("inspector.layer", "playlist.layer", "playlist.layers_full", "playlist.full")) {
            assertTranslated(StudioKeys.TOOLTIP + key);
        }
        assertEquals("Up to 4 layers", String.format(Locale.ROOT,
                lang.get(StudioKeys.TOOLTIP + "playlist.layers_full").getAsString(), SoundCueProfile.MAX_LAYERS));
        assertTrue(lang.get(StudioKeys.SCREEN + "inspector.layer_overflow").getAsString().contains("%s"),
                "the warning says how many clips play");
        String explained = lang.get(StudioKeys.TOOLTIP + "inspector.layer").getAsString();
        assertTrue(explained.contains("fades in") && explained.indexOf('.') < 0, "one plain sentence: " + explained);
    }

    @Test
    void waveOneControlsAreNamedAndExplained() {
        // Every control added for scatter, sequences, tempo, falloff, sound cones and the new conditions has a
        // name and a tooltip under the same key.
        for (String key : List.of("undo", "redo", "inspector.scatter_radius", "inspector.clip_delay",
                "inspector.tempo", "inspector.beats_per_bar", "inspector.quantize", "inspector.falloff",
                "inspector.falloff_graph", "inspector.directivity", "inspector.follow_facing",
                "inspector.cone_diagram", "inspector.cone_yaw", "inspector.cone_pitch", "inspector.cone_inner",
                "inspector.cone_outer", "inspector.cone_outer_gain", "inspector.biomes", "inspector.score",
                "inspector.score_objective", "inspector.score_holder", "inspector.score_min",
                "inspector.score_max", "inspector.advancement", "inspector.advancement_state")) {
            assertTranslated(StudioKeys.SCREEN + key);
            assertTranslated(StudioKeys.TOOLTIP + key);
        }
        for (String key : List.of("toast.undone", "toast.redone", "toast.undo_failed", "toast.redo_failed",
                "playlist.delay_none", "inspector.tempo.off", "unit.bpm", "unit.degrees",
                "inspector.section.directivity", "inspector.cone_diagram.north", "inspector.biomes.hint",
                "inspector.biomes.any", "inspector.score_holder.hint", "inspector.score.no_limit",
                "inspector.advancement.hint", "inspector.advancement.done", "inspector.advancement.not_done")) {
            assertTranslated(StudioKeys.SCREEN + key);
        }
        for (String key : List.of("playlist.step", "inspector.gap.playlist", "inspector.gap.scatter",
                "inspector.rolloff")) {
            assertTranslated(StudioKeys.TOOLTIP + key);
        }
    }

    @Test
    void messagesWithAPlaceholderHaveOne() {
        for (String key : List.of("history.removed", "history.created", "history.restored", "history.deleted",
                "history.reverted", "history.reapplied", "history.refilled", "playlist.delay_tag",
                "inspector.biomes.invalid", "inspector.biomes.too_many", "inspector.biomes.unknown")) {
            assertTranslated(StudioKeys.SCREEN + key);
            String text = lang.get(StudioKeys.SCREEN + key).getAsString();
            assertEquals(text.indexOf("%s"), text.lastIndexOf("%s"), key + " takes one value");
            assertTrue(text.contains("%s"), key + " says what it is about");
        }
        String count = lang.get(StudioKeys.SCREEN + "inspector.biomes.count").getAsString();
        assertEquals("3 of 8 biomes or tags; any one of them is enough", String.format(Locale.ROOT, count, 3, 8));
        assertEquals("after 1.5 s", String.format(Locale.ROOT,
                lang.get(StudioKeys.SCREEN + "playlist.delay_tag").getAsString(), StudioFormat.seconds(30)));
    }

    @Test
    void everyTriggerHasATooltip() {
        for (ZoneTrigger trigger : ZoneTrigger.values()) {
            assertTranslated(StudioKeys.TOOLTIP + "trigger." + trigger.name().toLowerCase(Locale.ROOT));
        }
        for (BindingTrigger trigger : BindingTrigger.values()) {
            assertTranslated(StudioKeys.TOOLTIP + "trigger." + trigger.name().toLowerCase(Locale.ROOT));
        }
    }

    @Test
    void keysAreSortedAndInTheStudiosNamespaces() {
        String previous = "";
        for (String key : lang.keySet()) {
            assertTrue(previous.compareTo(key) < 0, key + " is out of order");
            previous = key;
            assertTrue(key.startsWith(StudioKeys.SCREEN) || key.startsWith(StudioKeys.TOOLTIP)
                    || key.startsWith("key.acoustic_architect.") || key.startsWith("item.acoustic_architect.")
                    || key.startsWith("block.acoustic_architect.")
                    || key.startsWith("message.acoustic_architect.") || key.startsWith("error.acoustic_architect.")
                    || key.startsWith("commands.acoustic_architect.") || key.startsWith("hud.acoustic_architect.")
                    || key.startsWith("tutorial.acoustic_architect."),
                    "unexpected key " + key);
        }
    }
}
