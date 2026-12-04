package net.acousticarchitect.client.ui;

import org.jetbrains.annotations.Nullable;

/**
 * What {@link WaveformView} needs to know about the clip it shows and edits. The Studio screen implements this
 * over the real cue and audio engine; the view never touches audio or cue classes itself.
 *
 * <p>All positions are sample frames (one frame = one sample per channel) from the start of the file. Every
 * method is called on the client thread, most of them every frame, so they must be cheap field reads.
 */
public interface WaveformModel {
    int sampleRate();

    /** Length of the whole file in frames; 0 while it is not known yet. */
    long totalFrames();

    int channels();

    // ---- peaks ------------------------------------------------------------------------------------------------

    /**
     * Asks for min/max peaks of the frames {@code [from, to)} reduced to {@code buckets} buckets. The model does
     * the work off the client thread and publishes the answer later (on the client thread) through
     * {@link #peaks()}, {@link #peaksFrom()}, {@link #peaksTo()} and a new {@link #peaksVersion()}. A newer request
     * replaces an unfinished older one. The view asks again only when the visible range or zoom has changed enough.
     */
    void requestPeaks(long from, long to, int buckets);

    /**
     * The latest peaks: {@code 2 * buckets} floats, {@code [min0, max0, min1, max1, ...]}, each in -1..1, channels
     * already combined. Null until the first answer arrives. The array must not be modified after it is published.
     */
    @Nullable
    float[] peaks();

    /** First frame covered by {@link #peaks()}. */
    long peaksFrom();

    /** One past the last frame covered by {@link #peaks()}. */
    long peaksTo();

    /** Changes every time a new peaks array is published. */
    int peaksVersion();

    // ---- clip points ------------------------------------------------------------------------------------------

    long startFrame();

    /** Where the loop body begins: {@code start <= loop < end}. Equal to start when there is no intro. */
    long loopFrame();

    /** One past the last frame played, already resolved (never -1): {@code totalFrames()} for "to end of file". */
    long endFrame();

    void setStartFrame(long frame);

    void setLoopFrame(long frame);

    void setEndFrame(long frame);

    // ---- transport --------------------------------------------------------------------------------------------

    long playheadFrame();

    /** Moves the playhead (scrubbing on the ruler, or a click in the waveform). */
    void seek(long frame);

    boolean isPlaying();
}
