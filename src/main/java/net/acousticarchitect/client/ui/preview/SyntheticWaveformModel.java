package net.acousticarchitect.client.ui.preview;

import java.util.concurrent.CompletableFuture;
import net.acousticarchitect.client.ui.WaveformModel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/**
 * A made-up clip for the UI preview: 92 seconds of "boss music" (a swelling intro, then a loop of decaying hits
 * over noise) that exists only as a formula. Peaks are computed on the background executor and published on the
 * client thread a moment later, like the real pipeline, so the loading state and re-requests on zoom are
 * exercised. Playback is simulated from the wall clock, with the same loop rule as the engine: at End, jump back
 * to Loop.
 */
final class SyntheticWaveformModel implements WaveformModel {
    private static final int RATE = 44100;
    private static final long TOTAL = (long) (RATE * 92.4);

    private long start = (long) (RATE * 1.2);
    private long loop = (long) (RATE * 9.6);
    private long end = (long) (RATE * 73.6);
    private double playhead = RATE * 21.35;
    private boolean playing;
    private long lastUpdate;

    @Nullable
    private float[] peaks;
    private long peaksFrom, peaksTo;
    private int version;
    private int requestSerial;
    private long delayMillis = 450;
    @Nullable
    private float[] pending;
    private long pendingFrom, pendingTo, pendingReadyAt;

    /** How long the fake analysis takes; a large value holds the loading state for a screenshot. */
    void setDelayMillis(long millis) {
        delayMillis = millis;
    }

    /** Advances simulated playback. Called once per frame by the preview screen. */
    void update() {
        long now = Util.getMillis();
        if (playing && lastUpdate != 0) {
            playhead += (now - lastUpdate) * RATE / 1000.0;
            if (playhead >= end) {
                playhead = loop + (playhead - end) % Math.max(1, end - loop);
            }
        }
        lastUpdate = now;
        if (pending != null && now >= pendingReadyAt) {
            peaks = pending;
            peaksFrom = pendingFrom;
            peaksTo = pendingTo;
            pending = null;
            version++;
            delayMillis = Math.min(delayMillis, 60);
        }
    }

    void playSelection() {
        playhead = start;
        playing = true;
    }

    void testLoop() {
        playhead = Math.max(start, end - 2L * RATE);
        playing = true;
    }

    void stop() {
        playing = false;
    }

    void setPlaying(boolean on) {
        playing = on;
    }

    // ---- the signal -------------------------------------------------------------------------------------------

    /** Loudness envelope 0..1 at a time in seconds. */
    private static double envelope(double t) {
        double total = TOTAL / (double) RATE;
        if (t < 0 || t >= total) {
            return 0;
        }
        double fadeOut = Math.min(1.0, (total - t) / 6.0);
        if (t < 9.6) {
            // Intro: a slow swell with a low pulse.
            double swell = t / 9.6;
            return fadeOut * (0.08 + 0.5 * swell * swell) * (0.75 + 0.25 * Math.sin(t * 2.4));
        }
        // Loop body: a hit every half second that decays, stronger on every fourth, over a bed.
        double beat = (t - 9.6) * 2.0;
        double phase = beat - Math.floor(beat);
        boolean accent = ((long) Math.floor(beat)) % 4 == 0;
        double hit = Math.exp(-phase * (accent ? 3.2 : 5.5)) * (accent ? 0.62 : 0.4);
        double section = 0.8 + 0.2 * Math.sin((t - 9.6) * 0.21);
        return fadeOut * Math.min(1.0, (0.3 + hit) * section);
    }

    private static double hash(long n) {
        long h = n * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0xFFFFFF;
    }

    private static float[] compute(long from, long to, int buckets) {
        float[] out = new float[buckets * 2];
        double framesPerBucket = (to - from) / (double) buckets;
        for (int b = 0; b < buckets; b++) {
            double f0 = from + b * framesPerBucket;
            float lo = 0f, hi = 0f;
            int probes = (int) Math.max(1, Math.min(24, framesPerBucket));
            for (int p = 0; p < probes; p++) {
                long frame = (long) (f0 + framesPerBucket * p / probes);
                double t = frame / (double) RATE;
                double env = envelope(t);
                // A tone plus noise, so deep zoom shows a real oscillation instead of a block.
                double sample = env * (0.55 * Math.sin(t * 2 * Math.PI * 110.0) + 0.45 * (hash(frame) * 2 - 1));
                lo = (float) Math.min(lo, sample);
                hi = (float) Math.max(hi, sample);
            }
            out[b * 2] = lo;
            out[b * 2 + 1] = hi;
        }
        return out;
    }

    // ---- WaveformModel ----------------------------------------------------------------------------------------

    @Override
    public int sampleRate() {
        return RATE;
    }

    @Override
    public long totalFrames() {
        return TOTAL;
    }

    @Override
    public int channels() {
        return 2;
    }

    @Override
    public void requestPeaks(long from, long to, int buckets) {
        int serial = ++requestSerial;
        long readyAt = Util.getMillis() + delayMillis;
        CompletableFuture.supplyAsync(() -> compute(from, to, buckets), Util.backgroundExecutor())
                .thenAcceptAsync(result -> {
                    // Only the newest request may publish; update() does it once the pretend delay is over.
                    if (serial == requestSerial) {
                        pending = result;
                        pendingFrom = from;
                        pendingTo = to;
                        pendingReadyAt = readyAt;
                    }
                }, Minecraft.getInstance());
    }

    @Nullable
    @Override
    public float[] peaks() {
        return peaks;
    }

    @Override
    public long peaksFrom() {
        return peaksFrom;
    }

    @Override
    public long peaksTo() {
        return peaksTo;
    }

    @Override
    public int peaksVersion() {
        return version;
    }

    @Override
    public long startFrame() {
        return start;
    }

    @Override
    public long loopFrame() {
        return loop;
    }

    @Override
    public long endFrame() {
        return end;
    }

    @Override
    public void setStartFrame(long frame) {
        start = frame;
    }

    @Override
    public void setLoopFrame(long frame) {
        loop = frame;
    }

    @Override
    public void setEndFrame(long frame) {
        end = frame;
    }

    @Override
    public long playheadFrame() {
        return (long) playhead;
    }

    @Override
    public void seek(long frame) {
        playhead = Math.max(0, Math.min(TOTAL, frame));
    }

    @Override
    public boolean isPlaying() {
        return playing;
    }
}
