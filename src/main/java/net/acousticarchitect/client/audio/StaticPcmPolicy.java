package net.acousticarchitect.client.audio;

import javax.annotation.Nullable;

/**
 * Pure decisions of the static-sound path: which clips are short enough to be decoded once and handed to Minecraft as a
 * static {@code SoundBuffer} (the static pool has about 247 channels), and the sizes the cache accounts with. Anything
 * that loops, is long, or has an unknown header stays on the streaming pool (about 8 channels shared with vanilla music).
 */
public final class StaticPcmPolicy {
    /** A non-looping clip of at most this many seconds after clipping plays as a static sound. */
    public static final double MAX_STATIC_SECONDS = 5.0;
    /** Granularity of the baked PCM gain, so jittered volumes above 1 share a cached buffer. */
    public static final float GAIN_STEP = 0.25f;

    private StaticPcmPolicy() {
    }

    /** Frames of the clip {@code [start, end)} in a file of {@code header.frames()}; {@code end < 0} means end of file. */
    public static long clippedFrames(long startSample, long endSample, AudioHeader header) {
        long total = header.frames();
        long s = Math.min(Math.max(0L, startSample), total);
        long e = endSample < 0L || endSample > total ? total : endSample;
        return Math.max(0L, e - s);
    }

    /** Largest frame count a static clip of this sample rate may have. */
    public static long maxFrames(int sampleRate) {
        return (long) Math.floor(MAX_STATIC_SECONDS * sampleRate);
    }

    /** True when the clip must be prepared as a static sound. A null header (not probed yet) means streaming. */
    public static boolean isStatic(boolean loop, long startSample, long endSample, @Nullable AudioHeader header) {
        if (loop || header == null) {
            return false;
        }
        long frames = clippedFrames(startSample, endSample, header);
        return frames > 0L && frames <= maxFrames(header.sampleRate());
    }

    /** Rounds a PCM gain up to the next {@link #GAIN_STEP}, never below the input and never below 1. */
    public static float quantizeGain(float gain) {
        if (!(gain > 1f)) {
            return 1f;
        }
        return (float) Math.ceil(gain / GAIN_STEP) * GAIN_STEP;
    }

    /** Bytes of the 16-bit PCM of a clip: what the cache budget is charged. */
    public static long pcmBytes(long frames, int channels, boolean mono) {
        int ch = mono ? 1 : (channels <= 0 ? 2 : Math.min(2, channels));
        return frames * ch * 2L;
    }
}
