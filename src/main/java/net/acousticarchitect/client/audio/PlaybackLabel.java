package net.acousticarchitect.client.audio;

import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;

/**
 * The cue name as the Now Playing drawer and the debug HUD show it: SCATTER voices say they are scattered one-shots
 * and SEQUENCE steps say which step of how many they are ("Footsteps (2/3)"); other modes show the plain name. Pure.
 * Only used when a panel rebuilds, never per frame.
 */
public final class PlaybackLabel {
    private PlaybackLabel() {
    }

    /** {@code clip} is the clip the sound plays (matched by identity first, since clips may be equal, among the cue's clips). */
    public static String describe(SoundCueProfile cue, CueClip clip) {
        PlaybackMode mode = cue.mode();
        if (mode == PlaybackMode.SCATTER) {
            return cue.cueName() + " (scatter)";
        }
        if (mode == PlaybackMode.SEQUENCE) {
            int n = cue.clips().size();
            for (int i = 0; i < n; i++) {
                if (cue.clips().get(i) == clip) {
                    return cue.cueName() + " (" + (i + 1) + "/" + n + ")";
                }
            }
            int index = cue.clips().indexOf(clip);
            if (index >= 0) {
                return cue.cueName() + " (" + (index + 1) + "/" + n + ")";
            }
        }
        return cue.cueName();
    }
}
