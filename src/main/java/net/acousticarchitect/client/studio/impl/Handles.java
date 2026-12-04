package net.acousticarchitect.client.studio.impl;

import net.acousticarchitect.audio.Gain;
import net.acousticarchitect.core.cue.ClipRange;

/**
 * The start / loop / end handles of one open clip and the rules that keep them valid:
 * {@code 0 <= start <= loop <= end - minLen} and {@code end <= total}, with {@code end - start >= minLen}
 * (about 1 ms). Pure; client thread only. Getters are plain field reads.
 */
final class Handles {
    /** Edge fade written into a range once the clip has been trimmed. */
    static final int TRIM_FADE_MS = 5;

    private final long total;
    private final long minLen;
    private final int baseFadeMs;
    private long start;
    private long loop;
    private long end;

    /**
     * @param total      length of the file in frames (at least 1)
     * @param sampleRate Hz, sets the minimum length
     * @param initial    the cue's current range; anything invalid is clamped
     */
    Handles(long total, int sampleRate, ClipRange initial) {
        if (total < 1) {
            throw new IllegalArgumentException("total must be >= 1: " + total);
        }
        this.total = total;
        this.minLen = Math.max(1L, Math.min(total, sampleRate / 1000L));
        this.baseFadeMs = Math.max(0, Math.min(50, initial.edgeFadeMs()));
        ClipRange r = initial.sanitized(total);
        long s = r.startSample();
        long e = r.effectiveEnd(total);
        if (e - s < minLen) {
            e = Math.min(total, s + minLen);
            if (e - s < minLen) {
                s = Math.max(0L, e - minLen);
            }
        }
        long l = Math.max(s, Math.min(r.loopStartSample(), e - minLen));
        this.start = s;
        this.end = e;
        this.loop = l;
    }

    long total() {
        return total;
    }

    long minLen() {
        return minLen;
    }

    long start() {
        return start;
    }

    long loop() {
        return loop;
    }

    long end() {
        return end;
    }

    /** Moves Start; Loop follows it when it was equal to Start (no intro) or would end up before it. */
    void setStart(long frame) {
        boolean noIntro = loop == start;
        long s = Math.max(0L, Math.min(frame, end - minLen));
        start = s;
        if (noIntro || loop < s) {
            loop = s;
        }
    }

    /** Moves Loop within {@code [start, end - minLen]}. */
    void setLoop(long frame) {
        loop = Math.max(start, Math.min(frame, end - minLen));
    }

    /** Moves End within {@code [loop + minLen, total]}. */
    void setEnd(long frame) {
        end = Math.max(loop + minLen, Math.min(frame, total));
    }

    /** True when the selection is not the whole file. */
    boolean trimmed() {
        return start > 0 || end < total;
    }

    /** Edge fade for the stored range: the original value, raised to {@link #TRIM_FADE_MS} once the clip is trimmed. */
    int edgeFadeMs() {
        return trimmed() ? Math.max(baseFadeMs, TRIM_FADE_MS) : baseFadeMs;
    }

    /** The range in the form a cue stores: {@code end == total} becomes -1 (end of file). */
    ClipRange toRange(float normalizeGainDb) {
        float gain = Math.max(-24f, Math.min(24f, normalizeGainDb));
        return new ClipRange(start, end >= total ? -1L : end, loop, gain, edgeFadeMs());
    }

    /** Linear gain of a normalize value. */
    static float linear(float normalizeGainDb) {
        return Gain.dbToLinear(normalizeGainDb);
    }
}
