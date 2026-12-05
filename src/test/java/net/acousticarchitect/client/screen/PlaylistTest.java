package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import org.junit.jupiter.api.Test;

class PlaylistTest {
    @Test
    void onlyPlaylistAndLayeredCuesAreClipLists() {
        for (PlaybackMode mode : PlaybackMode.values()) {
            boolean list = mode == PlaybackMode.SHUFFLE_PLAYLIST || mode == PlaybackMode.LAYERED
                    || mode == PlaybackMode.SCATTER || mode == PlaybackMode.SEQUENCE;
            assertEquals(list, Playlist.multiClip(mode), mode.name());
            assertEquals(list, Playlist.canAdd(mode, 1), mode.name());
            assertEquals(mode == PlaybackMode.LAYERED ? SoundCueProfile.MAX_LAYERS : SoundCueProfile.MAX_CLIPS,
                    Playlist.clipCap(mode), mode.name());
        }
    }

    @Test
    void aLayeredCueTakesFourClipsAndAPlaylistThirtyTwo() {
        assertTrue(Playlist.canAdd(PlaybackMode.LAYERED, SoundCueProfile.MAX_LAYERS - 1));
        assertFalse(Playlist.canAdd(PlaybackMode.LAYERED, SoundCueProfile.MAX_LAYERS));
        assertFalse(Playlist.canAdd(PlaybackMode.LAYERED, SoundCueProfile.MAX_LAYERS + 3));
        assertTrue(Playlist.canAdd(PlaybackMode.SHUFFLE_PLAYLIST, SoundCueProfile.MAX_LAYERS));
        assertTrue(Playlist.canAdd(PlaybackMode.SHUFFLE_PLAYLIST, SoundCueProfile.MAX_CLIPS - 1));
        assertFalse(Playlist.canAdd(PlaybackMode.SHUFFLE_PLAYLIST, SoundCueProfile.MAX_CLIPS));
    }

    @Test
    void clipsPastTheFourthAreLeftOutOfALayeredCue() {
        assertEquals(0, Playlist.ignoredClips(PlaybackMode.LAYERED, 1));
        assertEquals(0, Playlist.ignoredClips(PlaybackMode.LAYERED, SoundCueProfile.MAX_LAYERS));
        assertEquals(1, Playlist.ignoredClips(PlaybackMode.LAYERED, SoundCueProfile.MAX_LAYERS + 1));
        assertEquals(3, Playlist.ignoredClips(PlaybackMode.LAYERED, 7));
        assertEquals(0, Playlist.ignoredClips(PlaybackMode.SHUFFLE_PLAYLIST, 7));
        assertEquals(0, Playlist.ignoredClips(PlaybackMode.SHUFFLE_PLAYLIST, SoundCueProfile.MAX_CLIPS));
        assertTrue(Playlist.plays(PlaybackMode.LAYERED, 0));
        assertTrue(Playlist.plays(PlaybackMode.LAYERED, SoundCueProfile.MAX_LAYERS - 1));
        assertFalse(Playlist.plays(PlaybackMode.LAYERED, SoundCueProfile.MAX_LAYERS));
        assertFalse(Playlist.plays(PlaybackMode.LAYERED, -1));
        assertTrue(Playlist.plays(PlaybackMode.SHUFFLE_PLAYLIST, SoundCueProfile.MAX_LAYERS));
    }

    @Test
    void theInspectorStopsAddingAtTheModesCap() {
        AudioSourceRef sound = new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:music.game"));
        InspectorState state = new InspectorState();
        state.mode = PlaybackMode.LAYERED;
        state.setSelectedLayer(LayerRule.NIGHT);
        for (int i = state.clips.size(); i < SoundCueProfile.MAX_LAYERS; i++) {
            assertTrue(state.addClip(sound), "layer " + (i + 1));
            assertEquals(LayerRule.ALWAYS, state.clip().layer(), "a new layer starts as ALWAYS");
        }
        assertFalse(state.addClip(sound), "a fifth layer is refused");
        assertEquals(SoundCueProfile.MAX_LAYERS, state.clips.size());
        assertEquals(LayerRule.NIGHT, state.clips.get(0).layer());

        // The same cue as a playlist has room again, and switching back to LAYERED keeps the extra clips for the
        // warning (the server trims them).
        state.mode = PlaybackMode.SHUFFLE_PLAYLIST;
        assertTrue(state.addClip(sound));
        state.mode = PlaybackMode.LAYERED;
        assertEquals(1, Playlist.ignoredClips(state.mode, state.clips.size()));
        assertFalse(state.addClip(sound));
        assertEquals(SoundCueProfile.MAX_LAYERS, state.toCue().sanitized().clips().size());
    }

    private static List<String> abcd() {
        return new ArrayList<>(List.of("a", "b", "c", "d"));
    }

    @Test
    void movingEarlierAndLater() {
        List<String> list = abcd();
        assertEquals(1, Playlist.move(list, 2, -1));
        assertEquals(List.of("a", "c", "b", "d"), list);
        assertEquals(2, Playlist.move(list, 1, 1));
        assertEquals(List.of("a", "b", "c", "d"), list);
        assertEquals(3, Playlist.move(list, 0, 3));
        assertEquals(List.of("b", "c", "d", "a"), list);
    }

    @Test
    void movingStopsAtTheEnds() {
        List<String> list = abcd();
        assertEquals(0, Playlist.move(list, 0, -1));
        assertEquals(3, Playlist.move(list, 3, 1));
        assertEquals(List.of("a", "b", "c", "d"), list);
        assertEquals(0, Playlist.move(list, 2, -10));
        assertEquals(List.of("c", "a", "b", "d"), list);
        assertEquals(3, Playlist.move(list, 1, 10));
        assertEquals(List.of("c", "b", "d", "a"), list);
    }

    @Test
    void movingABadIndexDoesNothing() {
        List<String> list = abcd();
        assertEquals(-1, Playlist.move(list, -1, 1));
        assertEquals(4, Playlist.move(list, 4, -1));
        assertEquals(List.of("a", "b", "c", "d"), list);
    }

    @Test
    void removingSelectsWhatTookItsPlace() {
        List<String> list = abcd();
        assertEquals(1, Playlist.remove(list, 1));
        assertEquals(List.of("a", "c", "d"), list);
        assertEquals(1, Playlist.remove(list, 2));
        assertEquals(List.of("a", "c"), list);
        assertEquals(0, Playlist.remove(list, 0));
        assertEquals(List.of("c"), list);
    }

    @Test
    void theLastItemIsNeverRemoved() {
        List<String> list = new ArrayList<>(List.of("only"));
        assertEquals(0, Playlist.remove(list, 0));
        assertEquals(List.of("only"), list);
    }

    @Test
    void removingABadIndexDoesNothing() {
        List<String> list = abcd();
        assertEquals(3, Playlist.remove(list, 9));
        assertEquals(0, Playlist.remove(list, -2));
        assertEquals(4, list.size());
    }

    @Test
    void insertingGoesRightAfterTheSelection() {
        List<String> list = abcd();
        assertEquals(2, Playlist.insertAfter(list, 1, "x", 8));
        assertEquals(List.of("a", "b", "x", "c", "d"), list);
        assertEquals(5, Playlist.insertAfter(list, 4, "y", 8));
        assertEquals(List.of("a", "b", "x", "c", "d", "y"), list);
        assertEquals(0, Playlist.insertAfter(list, -1, "z", 8));
        assertEquals("z", list.get(0));
    }

    @Test
    void aFullListRefuses() {
        List<String> list = abcd();
        assertEquals(-1, Playlist.insertAfter(list, 0, "x", 4));
        assertEquals(List.of("a", "b", "c", "d"), list);
    }
}
