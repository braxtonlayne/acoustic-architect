package net.acousticarchitect.client.studio.impl;

/**
 * Maps how much PCM the sound engine has pulled from a preview stream back to a frame of the source file, including
 * the loop wrap. Pure arithmetic.
 */
final class PlayMap {
    /**
     * Bytes the engine keeps queued ahead of what is audible (it queues a few 16 KiB buffers). Subtracted so the
     * playhead tracks what is heard instead of what has been decoded.
     */
    static final long QUEUED_BYTES = 3L * 16_384L;

    private PlayMap() {
    }

    /** Frames of audio already played, given the bytes of 16-bit PCM handed to the engine. */
    static long playedFrames(long streamedBytes, int channels) {
        long frameBytes = 2L * Math.max(1, channels);
        long audible = streamedBytes - QUEUED_BYTES;
        return audible <= 0L ? 0L : audible / frameBytes;
    }

    /**
     * The file frame under the playhead after {@code played} frames of a stream that plays {@code start -> end} once
     * and, when {@code looping}, then {@code loop -> end} forever. A stream that does not loop stays at {@code end}.
     */
    static long position(long start, long end, long loop, boolean looping, long played) {
        long intro = end - start;
        if (played < intro) {
            return start + Math.max(0L, played);
        }
        if (!looping) {
            return end;
        }
        long body = end - loop;
        if (body <= 0L) {
            return end;
        }
        return loop + (played - intro) % body;
    }
}
