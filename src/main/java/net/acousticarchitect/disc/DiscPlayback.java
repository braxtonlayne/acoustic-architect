package net.acousticarchitect.disc;

import java.util.List;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;

/**
 * How a disc in a jukebox is played: the same one-shot positional binding a player could build in the Studio, made
 * on the client from the {@code DiscPlay} message and never stored. Pure.
 */
public final class DiscPlayback {
    /** Blocks a jukebox can be heard from (vanilla discs: 64). */
    public static final float RANGE = 64f;
    /** The server also sends the start to players this far beyond {@link #RANGE}. */
    public static final double EXTRA_RANGE = 16.0;
    /** Fade out when the disc is ejected or the jukebox breaks. */
    public static final int FADE_OUT_MS = 300;
    /** Offsets under this many ticks start the track from its beginning. */
    public static final int MIN_OFFSET_TICKS = 20;
    public static final int PRIORITY = 60;

    private DiscPlayback() {
    }

    /** First sample to play for a disc that has been playing for {@code offsetTicks}; 0 for a fresh start. */
    public static long startSample(long offsetTicks, int lengthTicks, int sampleRate, long totalSamples) {
        if (offsetTicks < MIN_OFFSET_TICKS || offsetTicks >= lengthTicks || sampleRate <= 0) {
            return 0L;
        }
        long start = offsetTicks * sampleRate / 20L;
        return totalSamples > 0L ? Math.min(start, totalSamples - 1L) : start;
    }

    /**
     * The binding that plays {@code source} at the jukebox {@code posLong}, {@code offsetTicks} into the track (a
     * player arriving while it plays hears it from the right place).
     */
    public static AcousticBinding binding(long posLong, AudioSourceRef.Custom source, int lengthTicks, int offsetTicks) {
        long start = startSample(offsetTicks, lengthTicks, source.sampleRate(), source.totalSamples());
        ClipRange range = new ClipRange(start, -1L, start, 0f, 0);
        String name = CoreCodec.truncate(source.displayName(), SoundCueProfile.MAX_NAME);
        SoundCueProfile cue = new SoundCueProfile(name, List.of(new CueClip(source, range)), PlaybackMode.ONE_SHOT,
                1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
        return new AcousticBinding(DiscIds.bindingId(posLong), DiscIds.OWNER, "Jukebox", name,
                new BindingTarget.Block(posLong), BindingTrigger.BLOCK_INTERACT.bit(), cue, Conditions.ALWAYS,
                Channel.SFX, PRIORITY, 0, FADE_OUT_MS, SpatialMode.POSITIONAL_3D, RANGE, false, 16f);
    }
}
