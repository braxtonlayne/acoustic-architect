package net.acousticarchitect.audio;

/** Decibel / linear conversions and peak measurement for normalization. */
public final class Gain {
    /** Default normalization target for Bake Trim, in dBFS. */
    public static final float DEFAULT_TARGET_DBFS = -1f;

    private Gain() {
    }

    public static float dbToLinear(float db) {
        return (float) Math.pow(10.0, db / 20.0);
    }

    /** {@code 20*log10(linear)}; {@code -Infinity} for zero (and for negative input, which has no level). */
    public static float linearToDb(float linear) {
        return linear > 0f ? (float) (20.0 * Math.log10(linear)) : Float.NEGATIVE_INFINITY;
    }

    /** Largest absolute sample of the clip (non-finite samples are ignored). */
    public static float peakOf(PcmClip clip) {
        return peakOf(clip.interleaved(), 0, clip.interleaved().length);
    }

    /** Largest absolute sample over frames {@code [startFrame, endFrame)}, clamped to the clip. */
    public static float peakOf(PcmClip clip, long startFrame, long endFrame) {
        long s = Math.max(0, startFrame);
        long e = Math.min(clip.frames(), endFrame < 0 ? clip.frames() : endFrame);
        if (e <= s) {
            return 0f;
        }
        return peakOf(clip.interleaved(), (int) s * clip.channels(), (int) (e - s) * clip.channels());
    }

    public static float peakOf(float[] samples, int offset, int count) {
        float peak = 0f;
        for (int i = offset, end = offset + count; i < end; i++) {
            float a = Math.abs(samples[i]);
            if (a > peak && a <= Float.MAX_VALUE) {
                peak = a;
            }
        }
        return peak;
    }

    /** Gain in dB that brings {@code peak} to {@link #DEFAULT_TARGET_DBFS}; 0 for silence. */
    public static float normalizeGainDb(float peak) {
        return normalizeGainDb(peak, DEFAULT_TARGET_DBFS);
    }

    /** Gain in dB that brings {@code peak} (linear, 0..1) to {@code targetDbfs}; 0 for silence. */
    public static float normalizeGainDb(float peak, float targetDbfs) {
        if (!(peak > 0f)) {
            return 0f;
        }
        return targetDbfs - linearToDb(peak);
    }
}
