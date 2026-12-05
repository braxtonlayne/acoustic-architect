package net.acousticarchitect.client.audio;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.core.zone.ZoneTrigger;
import net.minecraft.core.BlockPos;

/** Builders and a clock-driven fake executor for the SCATTER and SEQUENCE planner tests. */
final class ScatterSequenceFixtures {
    private ScatterSequenceFixtures() {
    }

    /** A cue whose clip {@code i} has delay {@code delays[i]}. */
    static SoundCueProfile cue(PlaybackMode mode, int[] delays, int minGap, int maxGap, int cooldown, float radius) {
        List<CueClip> clips = new ArrayList<>();
        for (int i = 0; i < delays.length; i++) {
            clips.add(new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:block.note_block.harp")),
                    ClipRange.FULL, LayerRule.ALWAYS, delays[i]).withRange(ClipRange.FULL));
        }
        return new SoundCueProfile("cue", clips, mode, 1f, 1f, 0f, 0f, cooldown, minGap, maxGap, AnalogMapping.NONE,
                radius, Tempo.OFF);
    }

    static AcousticZone box(Channel channel, SoundCueProfile cue, int triggersMask) {
        return AcousticZone.create(new UUID(5L, 5L), "owner", new ZoneShape.Box(new BlockPos(0, 0, 0),
                        new BlockPos(9, 4, 9)))
                .withChannel(channel).withCue(cue).withFades(0, 500).withTriggersMask(triggersMask);
    }

    static final int WHILE = ZoneTrigger.WHILE_INSIDE.bit();
    static final int ENTER = ZoneTrigger.ON_ENTER.bit();

    /** One started sound as the executor saw it. */
    record Voice(long tick, int soundId, UUID source, int clip, boolean scatter, double x, double y, double z) {
    }

    /**
     * Fake executor with a clock and fake clip lengths: a started sound ends {@code lengthTicks} later (or never when
     * the length is 0) and the end is reported to the planner by {@link #advance}.
     */
    static final class Driver implements MixerPlanner.Listener {
        final List<Voice> started = new ArrayList<>();
        final List<int[]> stopped = new ArrayList<>(); // {soundId, fadeOutTicks}
        final List<long[]> running = new ArrayList<>(); // {soundId, endTick}
        int lengthTicks = 10;
        long now;
        MixerPlanner planner;

        @Override
        public MixerPlanner.StartResult start(MixerPlanner.Playback p) {
            started.add(new Voice(now, p.soundId(), p.src().id(), p.clipIndex(), p.scatter(), p.x(), p.y(), p.z()));
            if (lengthTicks > 0) {
                running.add(new long[] {p.soundId(), now + lengthTicks});
            }
            return MixerPlanner.StartResult.STARTED;
        }

        @Override
        public void stop(int soundId, int fadeOutTicks) {
            stopped.add(new int[] {soundId, fadeOutTicks});
            running.removeIf(r -> r[0] == soundId);
        }

        /** Moves the clock to {@code tick}: reports the sounds that ended, then runs the planner's per-tick work. */
        void advance(long tick) {
            now = tick;
            for (int i = running.size() - 1; i >= 0; i--) {
                if (running.get(i)[1] <= tick) {
                    int id = (int) running.remove(i)[0];
                    planner.soundFinished(id, tick);
                }
            }
            planner.tick(tick);
        }

        long[] startTicks() {
            long[] out = new long[started.size()];
            for (int i = 0; i < out.length; i++) {
                out[i] = started.get(i).tick();
            }
            return out;
        }
    }
}
