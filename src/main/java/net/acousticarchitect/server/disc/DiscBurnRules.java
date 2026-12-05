package net.acousticarchitect.server.disc;

import javax.annotation.Nullable;
import net.acousticarchitect.server.ZoneRules;

/**
 * The pure decision of a burn: may this player turn a blank disc into a disc of this track? A disc follows the same
 * custom-audio rules as a cue ({@link ZoneRules#checkCustomAudio}): uploads must be enabled on the server and the
 * file must be stored. Takes primitives so it is tested without a world.
 */
public final class DiscBurnRules {
    /** Why a burn was refused; {@link #key()} is the translation key shown to the player. */
    public enum Denial {
        NO_BLANK_DISC("error.acoustic_architect.disc_no_blank"),
        AUDIO_DISABLED("error.acoustic_architect.custom_audio_disabled"),
        AUDIO_MISSING("error.acoustic_architect.custom_audio_missing"),
        EMPTY_AUDIO("error.acoustic_architect.disc_empty_audio");

        private final String key;

        Denial(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    private DiscBurnRules() {
    }

    /**
     * @param blankDiscHeld  a blank disc is in the main or off hand
     * @param uploadsAllowed the server's {@code allowCustomUploads}
     * @param stored         the track's file is in the server library
     * @param totalFrames    the library's frame count for the track
     * @param sampleRate     the library's sample rate for the track
     * @return the reason to refuse, or null if the burn may go ahead
     */
    @Nullable
    public static Denial check(boolean blankDiscHeld, boolean uploadsAllowed, boolean stored, long totalFrames,
                               int sampleRate) {
        if (!blankDiscHeld) {
            return Denial.NO_BLANK_DISC;
        }
        ZoneRules.Denial audio = ZoneRules.checkCustomAudio(true, uploadsAllowed, stored);
        if (audio == ZoneRules.Denial.CUSTOM_AUDIO_DISABLED) {
            return Denial.AUDIO_DISABLED;
        }
        if (audio != null) {
            return Denial.AUDIO_MISSING;
        }
        if (totalFrames <= 0L || sampleRate <= 0) {
            return Denial.EMPTY_AUDIO;
        }
        return null;
    }
}
