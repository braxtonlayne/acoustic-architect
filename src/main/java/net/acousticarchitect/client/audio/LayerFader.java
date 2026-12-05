package net.acousticarchitect.client.audio;

import net.acousticarchitect.core.cue.Tempo;

/**
 * Gain of one stem of a LAYERED cue: moves linearly toward 0 or 1 over {@link LayerState#FADE_TICKS} and can turn
 * around mid-fade without a jump. Multiplied with the sound's {@link FadeEnvelope} (which handles entering and leaving
 * the zone), so a stem is audible only when both are up. Pure and allocation-free.
 *
 * <p>With a tempo grid ({@link #request}) a change of the layer rule does not start its fade at once: it is held until
 * the playhead reaches the next beat or bar line ({@link #poll}); asking for the way the stem already goes cancels the
 * held change.
 */
public final class LayerFader {
    private static final float STEP = 1f / LayerState.FADE_TICKS;
    private static final long NONE = Long.MIN_VALUE;
    private float gain = 1f;
    private float target = 1f;
    private long pendingFrame = NONE;
    private boolean pendingOn;

    /** Jumps to on (1) or off (0) at once: the state a stem starts in. */
    public void snap(boolean on) {
        target = on ? 1f : 0f;
        gain = target;
        pendingFrame = NONE;
    }

    /** Starts moving toward on or off from wherever the gain is now, at once. */
    public void setTarget(boolean on) {
        target = on ? 1f : 0f;
        pendingFrame = NONE;
    }

    /**
     * The layer rule now wants the stem {@code on} or off. With the tempo off this is {@link #setTarget}. Otherwise a
     * change is held for the first beat/bar line at or after {@code frame} (the playhead, in frames at
     * {@code sampleRate}, counted from the start of the stems); a request for the direction the stem already goes
     * drops any held change; a repeated request keeps the line it already waits for.
     */
    public void request(boolean on, Tempo tempo, long frame, int sampleRate) {
        if (tempo.isOff()) {
            setTarget(on);
        } else if (on == targetOn()) {
            pendingFrame = NONE;
        } else if (pendingFrame == NONE || pendingOn != on) {
            pendingOn = on;
            pendingFrame = tempo.nextBoundaryFrame(frame, sampleRate);
        }
    }

    /** Starts the held change once the playhead {@code frame} has reached its line; true if it just started. */
    public boolean poll(long frame) {
        if (pendingFrame != NONE && frame >= pendingFrame) {
            target = pendingOn ? 1f : 0f;
            pendingFrame = NONE;
            return true;
        }
        return false;
    }

    /** True while a change waits for its beat or bar line. */
    public boolean hasPending() {
        return pendingFrame != NONE;
    }

    /** The playhead frame the held change waits for, or -1. */
    public long pendingFrame() {
        return pendingFrame == NONE ? -1L : pendingFrame;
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
