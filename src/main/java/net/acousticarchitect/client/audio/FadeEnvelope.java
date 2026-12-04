package net.acousticarchitect.client.audio;

/**
 * Per-tick linear fade envelope of one sound: a fade-in after {@link #start}, then an optional fade-out from whatever
 * gain it had reached when {@link #beginFadeOut} was called (so a fade-out during a fade-in does not jump).
 * Pure and allocation-free.
 */
public final class FadeEnvelope {
    private int fadeInTicks;
    private int age;
    private boolean fadingOut;
    private int fadeOutTicks;
    private int outAge;
    private float outStartGain;

    /** Converts milliseconds to ticks, rounding up so a non-zero fade is never skipped. */
    public static int msToTicks(int ms) {
        return ms <= 0 ? 0 : (ms + 49) / 50;
    }

    /** Begins (or restarts) with a fade-in of {@code fadeInTicks} ticks; 0 starts at full gain. */
    public void start(int fadeInTicks) {
        this.fadeInTicks = Math.max(0, fadeInTicks);
        this.age = 0;
        this.fadingOut = false;
        this.outAge = 0;
        this.outStartGain = 1f;
    }

    /** Begins fading out over {@code ticks} (0 = at once). Calling it again while fading out does nothing. */
    public void beginFadeOut(int ticks) {
        if (fadingOut) {
            return;
        }
        outStartGain = gain();
        fadeOutTicks = Math.max(0, ticks);
        outAge = 0;
        fadingOut = true;
    }

    /** Advances one tick. */
    public void tick() {
        if (fadingOut) {
            if (outAge < fadeOutTicks) {
                outAge++;
            }
        } else if (age < fadeInTicks) {
            age++;
        }
    }

    /** Current linear gain in {@code [0, 1]}. */
    public float gain() {
        if (fadingOut) {
            if (fadeOutTicks <= 0 || outAge >= fadeOutTicks) {
                return 0f;
            }
            return outStartGain * (1f - (float) outAge / fadeOutTicks);
        }
        return fadeInTicks <= 0 || age >= fadeInTicks ? 1f : (float) age / fadeInTicks;
    }

    public boolean isFadingOut() {
        return fadingOut;
    }

    /** True once a fade-out has run to the end (gain is 0 for good). */
    public boolean isFinished() {
        return fadingOut && outAge >= fadeOutTicks;
    }
}
