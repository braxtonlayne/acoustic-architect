package net.acousticarchitect.client.audio;

/**
 * Gain of one stem of a LAYERED cue: moves linearly toward 0 or 1 over {@link LayerState#FADE_TICKS} and can turn
 * around mid-fade without a jump. Multiplied with the sound's {@link FadeEnvelope} (which handles entering and leaving
 * the zone), so a stem is audible only when both are up. Pure and allocation-free.
 */
public final class LayerFader {
    private static final float STEP = 1f / LayerState.FADE_TICKS;
    private float gain = 1f;
    private float target = 1f;

    /** Jumps to on (1) or off (0) at once: the state a stem starts in. */
    public void snap(boolean on) {
        target = on ? 1f : 0f;
        gain = target;
    }

    /** Starts moving toward on or off from wherever the gain is now. */
    public void setTarget(boolean on) {
        target = on ? 1f : 0f;
    }

    /** Advances one tick. */
    public void tick() {
        if (gain < target) {
            gain = Math.min(target, gain + STEP);
        } else if (gain > target) {
            gain = Math.max(target, gain - STEP);
        }
    }

    public float gain() {
        return gain;
    }

    public boolean targetOn() {
        return target > 0f;
    }
}
