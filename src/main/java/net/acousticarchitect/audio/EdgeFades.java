package net.acousticarchitect.audio;

/** Linear edge-fade helpers (micro-fades at trim boundaries to avoid clicks). */
public final class EdgeFades {
    private EdgeFades() {
    }

    /** Frames for a duration in milliseconds, rounded to nearest, never negative. */
    public static int msToFrames(double ms, int sampleRate) {
        return (int) Math.max(0L, Math.round(ms * sampleRate / 1000.0));
    }

    /** Fade-in gain of the {@code k}-th frame (0-based) of a {@code fadeFrames}-long ramp: 0 up to just below 1. */
    public static float inGain(long k, int fadeFrames) {
        return k >= fadeFrames ? 1f : (float) k / fadeFrames;
    }

    /** Fade-out gain for a frame {@code framesAfter} frames before the final frame (0 = last frame, which is silent). */
    public static float outGain(long framesAfter, int fadeFrames) {
        return framesAfter >= fadeFrames ? 1f : (float) framesAfter / fadeFrames;
    }

    /** Applies a fade-in over the first and a fade-out over the last frames of an interleaved buffer, in place. */
    public static void apply(float[] interleaved, int frames, int channels, int fadeInFrames, int fadeOutFrames) {
        int in = Math.min(fadeInFrames, frames);
        for (int f = 0; f < in; f++) {
            float g = inGain(f, fadeInFrames);
            for (int c = 0; c < channels; c++) {
                interleaved[f * channels + c] *= g;
            }
        }
        int out = Math.min(fadeOutFrames, frames);
        for (int r = 0; r < out; r++) {
            int f = frames - 1 - r;
            float g = outGain(r, fadeOutFrames);
            for (int c = 0; c < channels; c++) {
                interleaved[f * channels + c] *= g;
            }
        }
    }
}
