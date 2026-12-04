package net.acousticarchitect.client.audio;

import javax.annotation.Nullable;

/** Pure choice of the subtitle line shown for a custom-audio cue. */
public final class SubtitleText {
    /** Longest subtitle; the vanilla overlay has little room. */
    public static final int MAX_LENGTH = 48;

    private SubtitleText() {
    }

    /**
     * The clip's display name if it has one, else the cue name; trimmed and cut to {@link #MAX_LENGTH}. Null when both
     * are blank (no subtitle).
     */
    @Nullable
    public static String choose(@Nullable String displayName, @Nullable String cueName) {
        String t = clean(displayName);
        if (t == null) {
            t = clean(cueName);
        }
        return t;
    }

    /**
     * Whether a cue's subtitle is shown. The game's subtitle option must be on. Custom-audio names also need the mod's
     * own subtitle option; vanilla-sourced cues follow vanilla's option only.
     */
    public static boolean enabled(boolean gameSubtitles, boolean customAudio, boolean customConfig) {
        return gameSubtitles && (!customAudio || customConfig);
    }

    @Nullable
    private static String clean(@Nullable String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip();
        if (t.isEmpty()) {
            return null;
        }
        return t.length() > MAX_LENGTH ? t.substring(0, MAX_LENGTH).stripTrailing() : t;
    }
}
