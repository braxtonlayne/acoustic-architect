package net.acousticarchitect.audio;

/**
 * A pull-based source of interleaved float PCM in {@code [-1, 1]}. Implementations are NOT thread-safe: one thread
 * uses a source at a time (hand-over needs external happens-before). {@link #read} never allocates.
 */
public interface PcmSource extends AutoCloseable {

    /** Number of OUTPUT channels (1 or 2), after any downmix. */
    int channels();

    /** Sample rate of the audio in Hz. */
    int sampleRate();

    /** Total frames of the underlying audio (not of the clip). */
    long totalFrames();

    /** Frame index (in the underlying audio) of the next frame {@link #read} will produce. */
    long positionFrame();

    /**
     * Writes up to {@code maxFrames} interleaved frames into {@code out} (which must hold
     * {@code maxFrames * channels()} floats). Looping sources fill the whole request across the loop wrap.
     *
     * @return frames written; {@code 0} only at end of stream (or when {@code maxFrames <= 0})
     */
    int read(float[] out, int maxFrames);

    /** True once the end of a non-looping clip has been reached. */
    boolean isEof();

    /** Rewinds to the clip start, re-applying the intro and the fade-in. */
    void restart();

    /**
     * Moves the play position {@code elapsedFrames} into the clip's timeline (the intro, then the loop region
     * repeating), as if the clip had been playing that long; used by synced playback right after opening. False when
     * the clip stays at its start (a non-looping clip already past its end there, or a source that cannot seek).
     */
    default boolean seekTimeline(long elapsedFrames) {
        return false;
    }

    /** Releases native resources. Idempotent. */
    @Override
    void close();
}
