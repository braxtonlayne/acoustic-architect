package net.acousticarchitect.core.cue;

/** How a cue's clips are played back. Sent by ordinal: append new modes at the end. */
public enum PlaybackMode {
    LOOP,
    ONE_SHOT,
    ONCE_PER_PLAYER_SESSION,
    SHUFFLE_PLAYLIST,
    /**
     * Adaptive music: every clip (a "stem", at most {@link SoundCueProfile#MAX_LAYERS}) starts at the same moment and
     * loops; each stem fades in or out by its {@link CueClip#layer()} rule. Otherwise behaves like LOOP.
     */
    LAYERED;

    /** True for modes that loop their sound(s) while the zone is inside: LOOP and LAYERED. */
    public boolean loops() {
        return this == LOOP || this == LAYERED;
    }
}
