package net.acousticarchitect.audio;

/**
 * Primitive-only description of how a stored audio file is played: which frames, whether to loop, mono downmix,
 * gain and edge fades. A later layer maps the mod's {@code ClipRange} onto it. All positions are frames (samples per
 * channel) of the underlying file.
 *
 * @param startFrame     first frame played (inclusive), {@code >= 0}
 * @param endFrame       end frame (exclusive); {@code -1} (or anything past the file) means end of file
 * @param loopStartFrame where a loop returns to after reaching {@code endFrame}; values below {@code startFrame}
 *                       mean "loop the whole clip" (see {@link #effectiveLoopStart()})
 * @param loop           true: intro {@code start -> end}, then {@code loopStart -> end} forever
 * @param downmixToMono  stereo sources are mixed to mono with {@code (L+R)*0.5}
 * @param gainLinear     linear gain, finite and {@code >= 0}
 * @param edgeFadeFrames linear fade length in frames: fade-in after {@code startFrame} on the first pass only, and
 *                       fade-out before {@code endFrame} when not looping; {@code 0} disables
 * @param loopBeforeStart honour a {@code loopStartFrame} below {@code startFrame}: play {@code start -> end} once,
 *                       then loop {@code loopStart -> end}. Used to audition a loop seam from just before the end
 *                       without playing the whole intro; stored cues never set it
 */
public record ClipSpec(long startFrame, long endFrame, long loopStartFrame, boolean loop, boolean downmixToMono,
                       float gainLinear, int edgeFadeFrames, boolean loopBeforeStart) {

    /** A spec with the standard loop rule (a loop start below the start loops the whole clip). */
    public ClipSpec(long startFrame, long endFrame, long loopStartFrame, boolean loop, boolean downmixToMono,
                    float gainLinear, int edgeFadeFrames) {
        this(startFrame, endFrame, loopStartFrame, loop, downmixToMono, gainLinear, edgeFadeFrames, false);
    }

    public ClipSpec {
        if (startFrame < 0) {
            throw new IllegalArgumentException("startFrame must be >= 0: " + startFrame);
        }
        if (!(gainLinear >= 0f) || Float.isInfinite(gainLinear)) {
            throw new IllegalArgumentException("gainLinear must be finite and >= 0: " + gainLinear);
        }
        if (edgeFadeFrames < 0) {
            throw new IllegalArgumentException("edgeFadeFrames must be >= 0: " + edgeFadeFrames);
        }
    }

    /** The whole file once, unity gain, no fades, no downmix. */
    public static ClipSpec whole() {
        return new ClipSpec(0, -1, 0, false, false, 1f, 0);
    }

    /** {@code [start, end)} once with unity gain. */
    public static ClipSpec range(long startFrame, long endFrame) {
        return new ClipSpec(startFrame, endFrame, startFrame, false, false, 1f, 0);
    }

    /**
     * Where the loop jumps back to: {@code loopStartFrame} if it is at or after the start (or anywhere from 0 with
     * {@link #loopBeforeStart}), else the start.
     */
    public long effectiveLoopStart() {
        if (loopBeforeStart && loopStartFrame >= 0) {
            return loopStartFrame;
        }
        return loopStartFrame >= startFrame ? loopStartFrame : startFrame;
    }

    /** The concrete end for a file of {@code totalFrames}: EOF markers and over-long ends map to the total. */
    public long resolvedEnd(long totalFrames) {
        return endFrame < 0 || endFrame > totalFrames ? totalFrames : endFrame;
    }

    /**
     * Returns an equivalent spec whose positions are valid for a file of {@code totalFrames}: start within the file,
     * a concrete end {@code >= start}, and a loop start before the end (inside {@code [start, end)} unless
     * {@link #loopBeforeStart}; the start when it would not be valid).
     */
    public ClipSpec clampTo(long totalFrames) {
        long total = Math.max(0, totalFrames);
        long s = Math.min(startFrame, total);
        long e = Math.max(resolvedEnd(total), s);
        long ls = effectiveLoopStart();
        if (ls >= e) {
            ls = s;
        }
        return new ClipSpec(s, e, ls, loop, downmixToMono, gainLinear, edgeFadeFrames, loopBeforeStart);
    }
}
