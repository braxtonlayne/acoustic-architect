package net.acousticarchitect.client.audio;

/**
 * Splits a requested volume (a cue goes up to 2.0) into the part applied to the PCM before the limiter and the part
 * applied as OpenAL source gain, which is capped at 1.0: {@code pcm * source == volume}.
 */
public final class VolumeSplit {
    private VolumeSplit() {
    }

    /** PCM gain, at least 1: only volumes above 1 boost the samples (and the limiter then catches any peaks). */
    public static float pcmGain(float volume) {
        return volume > 1f ? volume : 1f;
    }

    /** Source gain in {@code [0, 1]}. */
    public static float sourceGain(float volume) {
        if (!(volume > 0f)) {
            return 0f;
        }
        return volume < 1f ? volume : 1f;
    }
}
