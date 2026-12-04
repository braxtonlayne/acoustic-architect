package net.acousticarchitect.audio;

/** Package-private random-access view of decoded audio that {@link ClipEngine} drives. Single-threaded. */
interface RawSource {

    /** 1 or 2: the channel count this source delivers. */
    int rawChannels();

    /** Frames in the underlying audio. */
    long totalFrames();

    /** Positions the next {@link #read} at {@code frame}; false when that is impossible. */
    boolean seek(long frame);

    /**
     * Copies up to {@code frames} frames from the current position to {@code dst} at float offset {@code dstOffset}.
     * With {@code mono} (only valid for stereo sources) frames are mixed down to one channel.
     *
     * @return frames copied, 0 only at the end of the audio
     */
    int read(float[] dst, int dstOffset, int frames, boolean mono);
}
