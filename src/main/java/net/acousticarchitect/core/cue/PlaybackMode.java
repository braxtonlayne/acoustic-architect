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
    LAYERED,
    /**
     * Each time it plays (on fire for bindings; every random {@code minGap..maxGap} ticks while inside for zones) it
     * plays ONE random clip as a one-shot at a random point: for a zone uniformly inside its shape, for a binding
     * within the cue's {@link SoundCueProfile#scatterRadius()} of the target. A multi-clip mode (up to
     * {@link SoundCueProfile#MAX_CLIPS}).
     */
    SCATTER,
    /**
     * On each fire, plays the clips in order, each starting {@link CueClip#delayTicks()} after the previous clip ENDS
     * (the first one {@code delayTicks} after the fire). A multi-clip mode (up to {@link SoundCueProfile#MAX_CLIPS}).
     */
    SEQUENCE;

    /** True for modes that loop their sound(s) while the zone is inside: LOOP and LAYERED. */
    public boolean loops() {
        return this == LOOP || this == LAYERED;
    }
}
