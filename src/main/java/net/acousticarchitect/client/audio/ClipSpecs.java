package net.acousticarchitect.client.audio;

import net.acousticarchitect.audio.ClipSpec;
import net.acousticarchitect.audio.EdgeFades;
import net.acousticarchitect.audio.Gain;
import net.acousticarchitect.core.cue.ClipRange;

/** Maps the stored {@link ClipRange} (samples, dB, ms) onto the playback-side {@link ClipSpec} (frames, linear). */
public final class ClipSpecs {
    private ClipSpecs() {
    }

    /**
     * @param range      the cue clip's range; samples are frames
     * @param sampleRate rate of the decoded audio, to turn the edge fade (ms) into frames
     * @param loop       true: play the intro then loop {@code loopStart -> end}
     * @param mono       downmix stereo to mono (3D positional playback)
     * @param extraGain  linear gain applied on top of the clip's normalize gain (cue volume above 1, ...)
     *
     * <p>A looping range whose loop start lies before its start (only the Studio's "Test Loop Transition" preview
     * builds one; sanitized cue ranges always have {@code start <= loopStart}) plays {@code start -> end} once and
     * then loops {@code loopStart -> end} in the same stream, so the seam heard is exactly the cue's seam.
     */
    public static ClipSpec map(ClipRange range, int sampleRate, boolean loop, boolean mono, float extraGain) {
        float gain = Gain.dbToLinear(range.normalizeGainDb()) * extraGain;
        long start = Math.max(0L, range.startSample());
        boolean loopBeforeStart = loop && range.loopStartSample() >= 0L && range.loopStartSample() < start;
        long loopStart = loopBeforeStart ? range.loopStartSample() : range.effectiveLoopStart();
        return new ClipSpec(start, range.endSample() < 0L ? -1L : range.endSample(), loopStart, loop, mono, gain,
                EdgeFades.msToFrames(range.edgeFadeMs(), sampleRate), loopBeforeStart);
    }
}
