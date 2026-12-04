package net.acousticarchitect.client.studio;

import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.acousticarchitect.client.ui.WaveformModel;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;

/**
 * The real audio behind the Studio's waveform clipper: one open clip (vanilla or custom), its peaks, its
 * start/loop/end handles and preview transport. Obtain one with {@link ClipEditors#open}; close it when the Studio
 * switches clips or closes. Client thread only; all heavy work (decode, peaks, normalize, bake, upload) runs off it.
 */
public interface ClipEditor extends WaveformModel, AutoCloseable {
    enum LoadState {
        /** Decoding the header / first peaks. */
        LOADING,
        /** Custom audio that is being downloaded from the server first. */
        DOWNLOADING,
        READY,
        /** Could not load; see {@link #errorKey()}. */
        FAILED
    }

    AudioSourceRef source();

    LoadState state();

    /** Translation key describing why loading failed, or null. */
    @Nullable
    String errorKey();

    /** The handles plus normalize gain and edge fades, in the form stored in a cue. */
    ClipRange range();

    /** Plays [start, end) once from the start (or from the playhead if it lies inside the selection). */
    void playSelection();

    /** Plays from 2 s before End, looping back to Loop, so the user hears the loop seam immediately. */
    void testLoopTransition();

    void stop();

    /** Measures the selection's peak off-thread and sets {@code normalizeGainDb} for -1 dBFS. */
    void normalize();

    /** Normalize gain currently applied (0 = none). */
    float normalizeGainDb();

    /**
     * Bakes [start, end) into a new, smaller clip (Ogg page slice or exact WAV slice, 5 ms edge fades, current
     * normalize gain) and uploads it. Completes with the new source and the residual range to store in the cue, or
     * exceptionally with a {@link StudioException} carrying a translation key.
     */
    CompletableFuture<Baked> bakeSlice();

    /** Progress of a running bake/upload in 0..1, or -1 when none is running. */
    float bakeProgress();

    @Override
    void close();

    record Baked(AudioSourceRef.Custom source, ClipRange range) {
    }
}
