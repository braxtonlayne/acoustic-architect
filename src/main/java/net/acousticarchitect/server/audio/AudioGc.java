package net.acousticarchitect.server.audio;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.SoundCueProfile;

/** Pure bookkeeping for {@code /acoustic audio list} and {@code /acoustic audio gc}: who references which clip. */
public final class AudioGc {
    private AudioGc() {
    }

    /** Adds the hash of every custom clip in {@code cue} to {@code out}. */
    public static void collectHashes(SoundCueProfile cue, Set<String> out) {
        for (CueClip clip : cue.clips()) {
            if (clip.source() instanceof AudioSourceRef.Custom custom) {
                out.add(custom.sha256());
            }
        }
    }

    /** Every custom hash used by any of the cues. */
    public static Set<String> referencedHashes(Collection<SoundCueProfile> cues) {
        Set<String> out = new HashSet<>();
        for (SoundCueProfile cue : cues) {
            collectHashes(cue, out);
        }
        return out;
    }

    /** {@code referenced} plus the hashes burned onto discs, which are kept because discs cannot be enumerated. */
    public static Set<String> withDiscs(Set<String> referenced, Set<String> discHashes) {
        Set<String> out = new HashSet<>(referenced);
        out.addAll(discHashes);
        return out;
    }

    /** For each custom hash, how many cues (zones or bindings) use it; a cue using a clip twice counts once. */
    public static Map<String, Integer> referenceCounts(Collection<SoundCueProfile> cues) {
        Map<String, Integer> counts = new HashMap<>();
        Set<String> perCue = new HashSet<>();
        for (SoundCueProfile cue : cues) {
            perCue.clear();
            collectHashes(cue, perCue);
            for (String sha : perCue) {
                counts.merge(sha, 1, Integer::sum);
            }
        }
        return counts;
    }

    /**
     * Stored hashes that no cue references and no upload is writing, sorted so the preview and the deletion agree.
     */
    public static List<String> unreferenced(Collection<String> stored, Set<String> referenced,
                                            Set<String> activeUploads) {
        List<String> out = new ArrayList<>();
        for (String sha : stored) {
            if (!referenced.contains(sha) && !activeUploads.contains(sha)) {
                out.add(sha);
            }
        }
        Collections.sort(out);
        return out;
    }
}
