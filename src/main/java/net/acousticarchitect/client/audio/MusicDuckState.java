package net.acousticarchitect.client.audio;

/**
 * Pure state machine behind spec 5.1 (vanilla music ducking). While a MUSIC zone that suppresses vanilla music is
 * playing, the vanilla track's gain is ramped linearly to 0 over {@link #RAMP_TICKS} ticks, then it is stopped, and no
 * new vanilla track may start until the zone music has faded out; afterwards the gain ramps back up the same way.
 * One {@link #tick} per client tick.
 */
public final class MusicDuckState {
    public static final int RAMP_TICKS = 40;

    private int ramp;
    private boolean suppressing;
    private boolean changed;

    /** Advances one tick; {@code suppress} is true while any suppressing MUSIC zone sound is audible. */
    public void tick(boolean suppress) {
        suppressing = suppress;
        int before = ramp;
        if (suppress) {
            if (ramp < RAMP_TICKS) {
                ramp++;
            }
        } else if (ramp > 0) {
            ramp--;
        }
        changed = ramp != before;
    }

    /** Gain to apply to the playing vanilla track, 1 = untouched, 0 = silent. */
    public float gain() {
        return 1f - (float) ramp / RAMP_TICKS;
    }

    /** True when {@link #gain} differs from the previous tick's (the channel volume needs updating). */
    public boolean gainChanged() {
        return changed;
    }

    /** True while the vanilla track is being ducked or faded back in (the gain is below 1). */
    public boolean isDucking() {
        return ramp > 0;
    }

    /** The ramp is complete: the vanilla track must be stopped. */
    public boolean shouldStopVanilla() {
        return suppressing && ramp >= RAMP_TICKS;
    }

    /** Vanilla's {@code MusicManager#tick} must not pick a new track. */
    public boolean blocksNewMusic() {
        return suppressing;
    }

    public void reset() {
        ramp = 0;
        suppressing = false;
        changed = false;
    }
}
