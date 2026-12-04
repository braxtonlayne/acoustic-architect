package net.acousticarchitect.client.studio.impl;

/**
 * Where a preview stream is in what the player actually hears. The sound thread publishes a measurement taken from the
 * OpenAL source (frames heard so far and when that was true); the client thread reads it every frame and carries it
 * forward by the wall clock, so the playhead moves smoothly between measurements instead of stepping.
 *
 * <p>All of it is plain arithmetic on primitives: nothing here allocates, and nothing touches OpenAL or Minecraft.
 * One thread publishes and one thread reads; the measurement is handed over under the instance lock.
 */
final class HeardClock {
    /** Returned while there is no usable measurement: the caller falls back to its estimate. */
    static final long UNKNOWN = -1L;
    /** A measurement is carried forward by at most this long (a stalled sound thread must not run the playhead away). */
    static final long MAX_CARRY_NANOS = 250_000_000L;
    /** Output latency reported by the device is trusted up to this much. */
    static final long MAX_LATENCY_NANOS = 500_000_000L;

    private long heard = UNKNOWN;
    private long atNanos;
    private boolean advancing;
    private float rate;
    /** Largest value handed out so far (client thread only): what is heard never runs backwards. */
    private long reported;

    /**
     * Frames of a stream that have been heard, from one consistent look at its OpenAL source.
     *
     * @param streamedBytes bytes of PCM handed to the source so far
     * @param queuedBytes   bytes in the buffers still queued on the source (played or not), {@code -1} if unknown
     * @param frameBytes    bytes per frame ({@code 2 * channels} for 16-bit PCM)
     * @param sampleOffset  the source's {@code AL_SAMPLE_OFFSET}: frames played since the start of its queue
     * @param stopped       the source has stopped, i.e. it has played everything that was queued
     * @param latencyFrames frames mixed but still on their way to the speakers
     * @return frames heard, or {@link #UNKNOWN} when the numbers do not fit together
     */
    static long heardFrames(long streamedBytes, long queuedBytes, int frameBytes, long sampleOffset, boolean stopped,
                            long latencyFrames) {
        if (frameBytes <= 0 || streamedBytes < 0L || queuedBytes < 0L || queuedBytes > streamedBytes
                || sampleOffset < 0L) {
            return UNKNOWN;
        }
        long streamed = streamedBytes / frameBytes;
        long queued = queuedBytes / frameBytes;
        long mixed;
        if (stopped) {
            mixed = streamed;
        } else if (sampleOffset > queued) {
            return UNKNOWN;
        } else {
            mixed = streamed - queued + sampleOffset;
        }
        return Math.max(0L, mixed - Math.max(0L, latencyFrames));
    }

    /** The device's output latency as frames; negative or absurd values are clamped. */
    static long latencyFrames(long latencyNanos, float sampleRate) {
        long nanos = Math.max(0L, Math.min(latencyNanos, MAX_LATENCY_NANOS));
        return (long) (nanos * (double) sampleRate / 1.0e9);
    }

    /**
     * A measurement of {@code heard} frames carried forward by {@code elapsedNanos} of playback at {@code sampleRate},
     * never past {@code limit} (the frames the stream has produced: nothing beyond them can be heard).
     */
    static long carry(long heard, long elapsedNanos, float sampleRate, long limit) {
        long nanos = Math.max(0L, Math.min(elapsedNanos, MAX_CARRY_NANOS));
        long frame = heard + (long) (nanos * (double) sampleRate / 1.0e9);
        return Math.min(frame, Math.max(heard, limit));
    }

    /**
     * Stores a measurement (sound thread).
     *
     * @param heardFrames frames heard at {@code nanoTime}, or {@link #UNKNOWN} to make readers fall back
     * @param advancing   true while the source is playing, so the reading may be carried forward
     */
    synchronized void publish(long heardFrames, long nanoTime, boolean advancing, float sampleRate) {
        this.heard = heardFrames;
        this.atNanos = nanoTime;
        this.advancing = advancing;
        this.rate = sampleRate;
    }

    /**
     * Frames heard at {@code nowNanos} (client thread), or {@link #UNKNOWN} before the first measurement.
     *
     * @param limitFrames frames the stream has produced so far
     */
    long read(long nowNanos, long limitFrames) {
        long h;
        long t;
        boolean adv;
        float r;
        synchronized (this) {
            h = heard;
            t = atNanos;
            adv = advancing;
            r = rate;
        }
        if (h < 0L) {
            return UNKNOWN;
        }
        long frame = adv ? carry(h, nowNanos - t, r, limitFrames) : h;
        if (frame < reported) {
            return reported;
        }
        reported = frame;
        return frame;
    }
}
