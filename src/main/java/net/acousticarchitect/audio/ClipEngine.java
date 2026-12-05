package net.acousticarchitect.audio;

/**
 * Clip semantics shared by {@link ClippedVorbisStream} and {@link ClippedPcmStream}: window, loop wrap inside one
 * read call, downmix, gain and edge fades. Allocation-free after construction. Single-threaded.
 */
final class ClipEngine {
    private final RawSource raw;
    private final int outChannels;
    private final boolean mono;
    private final long start;
    private final long loopStart;
    private final boolean loop;
    private final float gain;
    private final int fadeIn;
    private final int fadeOut;

    private long end;
    private long cur;
    private boolean eof;
    private boolean firstPass = true;
    private boolean progressed;

    ClipEngine(RawSource raw, ClipSpec spec) {
        this.raw = raw;
        long total = raw.totalFrames();
        this.end = spec.resolvedEnd(total);
        this.start = Math.min(spec.startFrame(), end);
        long ls = spec.effectiveLoopStart();
        this.loopStart = Math.min(ls, end);
        this.loop = spec.loop();
        this.mono = spec.downmixToMono() && raw.rawChannels() == 2;
        this.outChannels = mono ? 1 : raw.rawChannels();
        this.gain = spec.gainLinear();
        long len = end - start;
        this.fadeIn = (int) Math.min(spec.edgeFadeFrames(), len);
        this.fadeOut = (int) Math.min(spec.edgeFadeFrames(), len);
        this.cur = start;
    }

    int channels() {
        return outChannels;
    }

    long position() {
        return cur;
    }

    boolean isEof() {
        return eof;
    }

    /** Rewinds to the clip start; false when the source could not seek (the engine is then at EOF). */
    boolean restart() {
        firstPass = true;
        progressed = false;
        cur = start;
        if (start >= end) {
            eof = true;
            return true;
        }
        eof = false;
        if (!raw.seek(start)) {
            eof = true;
            return false;
        }
        return true;
    }

    /**
     * Jumps {@code elapsed} frames into the clip's timeline (intro, then the loop region repeating; see
     * {@link SyncedTimeline#positionFrame}). False, leaving the clip at its start, when a non-looping clip is already
     * past its end there or the source cannot seek. Call right after a {@link #restart}.
     */
    boolean seekTimeline(long elapsed) {
        if (eof) {
            return false;
        }
        if (elapsed <= 0L) {
            return true;
        }
        long pos = SyncedTimeline.positionFrame(elapsed, start, end, loopStart, loop);
        if (pos == SyncedTimeline.PAST_END || pos < 0L || pos >= end) {
            return false;
        }
        if (!raw.seek(pos)) {
            restart();
            return false;
        }
        cur = pos;
        firstPass = !SyncedTimeline.inLoopRegion(elapsed, start, end);
        progressed = false;
        return true;
    }

    int read(float[] out, int maxFrames) {
        if (maxFrames <= 0 || eof) {
            return 0;
        }
        if ((long) maxFrames * outChannels > out.length) {
            throw new IllegalArgumentException("out too small: " + out.length + " floats for " + maxFrames
                    + " frames x " + outChannels + " channels");
        }
        int written = 0;
        while (written < maxFrames) {
            long remain = end - cur;
            if (remain <= 0) {
                if (!wrap()) {
                    break;
                }
                continue;
            }
            int want = (int) Math.min(maxFrames - written, remain);
            int offset = written * outChannels;
            int got = raw.read(out, offset, want, mono);
            if (got <= 0) {
                end = cur; // the audio ended earlier than its reported length: treat that as the clip end
                continue;
            }
            shape(out, offset, got, cur);
            cur += got;
            written += got;
            progressed = true;
        }
        if (!loop && cur >= end) {
            eof = true;
        }
        return written;
    }

    /** Called at the clip end: jumps to the loop start (true) or flags EOF (false). */
    private boolean wrap() {
        if (!loop || !progressed || loopStart >= end || !raw.seek(loopStart)) {
            eof = true;
            return false;
        }
        cur = loopStart;
        firstPass = false;
        progressed = false;
        return true;
    }

    /** Applies gain and fades to {@code n} frames at float offset {@code offset}; the first has source frame {@code frame0}. */
    private void shape(float[] out, int offset, int n, long frame0) {
        boolean fin = firstPass && fadeIn > 0 && frame0 < start + fadeIn;
        boolean fout = !loop && fadeOut > 0 && frame0 + n > end - fadeOut;
        int ch = outChannels;
        if (!fin && !fout) {
            if (gain != 1f) {
                for (int i = offset, e = offset + n * ch; i < e; i++) {
                    out[i] *= gain;
                }
            }
            return;
        }
        int idx = offset;
        for (int f = 0; f < n; f++) {
            long frame = frame0 + f;
            float g = gain;
            if (fin) {
                g *= EdgeFades.inGain(frame - start, fadeIn);
            }
            if (fout) {
                g *= EdgeFades.outGain(end - 1 - frame, fadeOut);
            }
            for (int c = 0; c < ch; c++) {
                out[idx++] *= g;
            }
        }
    }
}
