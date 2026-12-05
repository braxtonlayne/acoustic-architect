package net.acousticarchitect.server.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.AnalogMapping;
import org.junit.jupiter.api.Test;

class AudioGcTest {
    private static final String A = "a".repeat(64);
    private static final String B = "b".repeat(64);
    private static final String C = "c".repeat(64);

    private static CueClip custom(String sha) {
        return new CueClip(new AudioSourceRef.Custom(sha, "clip", AudioFormat.values()[0], 44100, 2, 1000L),
                ClipRange.FULL);
    }

    private static SoundCueProfile cue(CueClip... clips) {
        return new SoundCueProfile("cue", List.of(clips), PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 0, 0, 0,
                AnalogMapping.NONE);
    }

    @Test
    void vanillaClipsAreNotReferencedHashes() {
        assertTrue(AudioGc.referencedHashes(List.of(SoundCueProfile.DEFAULT)).isEmpty());
    }

    @Test
    void referencedHashesCollectAcrossCues() {
        Set<String> refs = AudioGc.referencedHashes(List.of(cue(custom(A)), cue(custom(B), custom(A))));
        assertEquals(Set.of(A, B), refs);
    }

    @Test
    void referenceCountsCountEachCueOnce() {
        Map<String, Integer> counts = AudioGc.referenceCounts(
                List.of(cue(custom(A), custom(A)), cue(custom(A), custom(B)), SoundCueProfile.DEFAULT));
        assertEquals(2, counts.get(A));
        assertEquals(1, counts.get(B));
        assertEquals(2, counts.size());
    }

    @Test
    void unreferencedSkipsReferencedAndActiveUploadsAndIsSorted() {
        List<String> out = AudioGc.unreferenced(Set.of(C, A, B), Set.of(A), Set.of());
        assertEquals(List.of(B, C), out);
        assertEquals(List.of(C), AudioGc.unreferenced(Set.of(C, A, B), Set.of(A), Set.of(B)));
        assertTrue(AudioGc.unreferenced(Set.of(), Set.of(A), Set.of()).isEmpty());
        assertTrue(AudioGc.unreferenced(Set.of(A), Set.of(A), Set.of()).isEmpty());
    }

    @Test
    void discHashesCountAsReferencedSoGcKeepsThem() {
        Set<String> refs = AudioGc.withDiscs(AudioGc.referencedHashes(List.of(cue(custom(A)))), Set.of(B));
        assertEquals(Set.of(A, B), refs);
        assertEquals(List.of(C), AudioGc.unreferenced(Set.of(A, B, C), refs, Set.of()));
        assertTrue(AudioGc.unreferenced(Set.of(B), AudioGc.withDiscs(Set.of(), Set.of(B)), Set.of()).isEmpty());
    }

    @Test
    void withDiscsDoesNotChangeItsInputs() {
        Set<String> refs = new java.util.HashSet<>(Set.of(A));
        AudioGc.withDiscs(refs, Set.of(B));
        assertEquals(Set.of(A), refs);
    }
}
