package net.acousticarchitect.audio;

/**
 * Pure math of synced playback (a zone's {@code syncedStart}): every listener plays the cue as if it had started at
 * the zone's {@code syncAnchorTick}, so a player who arrives (or rejoins) later joins in at the same point as everyone
 * else. Allocation-free; no Minecraft classes.
 *
 * <p>The timeline of a clip is the intro {@code [start, end)} followed, when looping, by the loop region
 * {@code [loopStart, end)} repeated forever. Only looping playback is synced by the mixer: a non-looping cue that is
 * past its end on the shared timeline would have nothing left to play, so the mixer plays non-looping cues from their
 * start as usual ({@link #positionFrame} reports that case as {@link #PAST_END}).
 */
public final class SyncedTimeline {
    /** Returned by {@link #positionFrame} when a non-looping clip has already ended on the timeline. */
    public static final long PAST_END = -1L;
    /** Ticks per second of the level's game time. */
    public static final int TICKS_PER_SECOND = 20;
    /** Elapsed frames are clamped to this, far beyond any real session, so later arithmetic cannot overflow. */
    public static final long MAX_ELAPSED_FRAMES = 1L << 52;

    private SyncedTimeline() {
    }

    /**
     * Seconds since the anchor: {@code (gameTime - anchorTick + partialTick) / 20 + extraSeconds}. A client clock that
     * is behind the anchor (negative) counts as 0.
     *
     * @param partialTick  fraction of the current tick already elapsed, {@code 0..1}
     * @param extraSeconds real time spent since {@code gameTime} was read (e.g. opening the stream)
     */
    public static double elapsedSeconds(long gameTime, long anchorTick, float partialTick, double extraSeconds) {
        double ticks = (double) gameTime - (double) anchorTick + clamp01(partialTick);
        double seconds = ticks / TICKS_PER_SECOND + (Double.isFinite(extraSeconds) ? extraSeconds : 0.0);
        return seconds > 0.0 ? seconds : 0.0;
    }

    /**
     * Source frames played in {@code seconds} at {@code sampleRate} and {@code pitch} (OpenAL pitch speeds playback up
     * or down, so the timeline advances {@code pitch} source seconds per real second). Never negative, at most
     * {@link #MAX_ELAPSED_FRAMES}.
     */
    public static long elapsedFrames(double seconds, int sampleRate, float pitch) {
        if (!(seconds > 0.0) || sampleRate <= 0) {
            return 0L;
        }
        double rate = Float.isFinite(pitch) && pitch > 0f ? pitch : 1.0;
        double frames = Math.floor(seconds * sampleRate * rate);
        return frames >= MAX_ELAPSED_FRAMES ? MAX_ELAPSED_FRAMES : (long) frames;
    }

    /**
     * The frame of the underlying audio that is playing {@code elapsed} frames into the clip's timeline.
     *
     * @param elapsed   frames since the clip started (negative counts as 0)
     * @param start     first frame of the clip
     * @param end       end frame (exclusive) of the clip, already resolved against the file length
     * @param loopStart where a loop returns to; outside {@code [0, end)} means the clip start
     * @param loop      true: the loop region repeats forever after the intro
     * @return the frame in {@code [min(start, loopStart), end)}, {@code start} for an empty clip, or {@link #PAST_END}
     *         when a non-looping clip has finished
     */
    public static long positionFrame(long elapsed, long start, long end, long loopStart, boolean loop) {
        long s = Math.max(0L, start);
        if (end <= s) {
            return s;
        }
        long e = Math.max(0L, elapsed);
        long intro = end - s;
        if (e < intro) {
            return s + e;
        }
        if (!loop) {
            return PAST_END;
        }
        long ls = loopStart >= 0L && loopStart < end ? loopStart : s;
        long loopLength = end - ls;
        return ls + (e - intro) % loopLength;
    }

    /** True when {@code elapsed} frames into the timeline lies in the loop region rather than the intro. */
    public static boolean inLoopRegion(long elapsed, long start, long end) {
        long s = Math.max(0L, start);
        return end > s && Math.max(0L, elapsed) >= end - s;
    }

    private static float clamp01(float v) {
        if (!(v > 0f)) {
            return 0f;
        }
        return Math.min(v, 1f);
    }
}
