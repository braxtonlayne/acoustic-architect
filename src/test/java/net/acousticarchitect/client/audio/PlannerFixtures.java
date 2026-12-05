package net.acousticarchitect.client.audio;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.ConditionContext;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;
import net.minecraft.resources.ResourceLocation;

/** Builders and a recording listener for the planner tests. */
final class PlannerFixtures {
    static final UUID OWNER_A = new UUID(10L, 1L);
    static final UUID OWNER_B = new UUID(10L, 2L);

    private PlannerFixtures() {
    }

    static SoundCueProfile cue(PlaybackMode mode, int clips, int minGap, int maxGap, int cooldown) {
        List<CueClip> list = new ArrayList<>();
        for (int i = 0; i < clips; i++) {
            list.add(new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:music.clip" + i)),
                    ClipRange.FULL));
        }
        return new SoundCueProfile("cue", list, mode, 1f, 1f, 0f, 0f, cooldown, minGap, maxGap, AnalogMapping.NONE);
    }

    /** A zone-like source. {@code triggers}: bit 0 enter, bit 1 exit, bit 2 while inside. */
    static CueSource zone(long idLow, Channel channel, int priority, PlaybackMode mode, int triggers, int fadeInMs,
                          int fadeOutMs) {
        return zone(idLow, OWNER_A, channel, priority, cue(mode, 1, 0, 0, 0), triggers, fadeInMs, fadeOutMs, false);
    }

    static CueSource zone(long idLow, UUID owner, Channel channel, int priority, SoundCueProfile cue, int triggers,
                          int fadeInMs, int fadeOutMs, boolean suppress) {
        return new CueSource(new Object(), new UUID(99L, idLow), owner, "owner", "zone" + idLow, false, channel,
                priority, fadeInMs, fadeOutMs, suppress, SpatialMode.UI_2D, 16f, false, cue, Conditions.ALWAYS,
                (triggers & 1) != 0, (triggers & 2) != 0, (triggers & 4) != 0, 0, 0, 0);
    }

    static CueSource binding(long idLow, Channel channel, int priority, SoundCueProfile cue, int fadeInMs, int fadeOutMs) {
        return new CueSource(new Object(), new UUID(77L, idLow), OWNER_A, "owner", "binding" + idLow, true, channel,
                priority, fadeInMs, fadeOutMs, false, SpatialMode.POSITIONAL_3D, 16f, false, cue, Conditions.ALWAYS,
                false, false, false, 0, 0, 0);
    }

    static ObjectArrayList<CueSource> list(CueSource... sources) {
        ObjectArrayList<CueSource> out = new ObjectArrayList<>();
        for (CueSource s : sources) {
            out.add(s);
        }
        return out;
    }

    /** Always-true context at day time 0 in an unnamed dimension. */
    static final ConditionContext CTX = new ConditionContext() {
        private final ResourceLocation dimension = CoreCodec.parseId("minecraft:overworld");

        @Override
        public long dayTime() {
            return 0L;
        }

        @Override
        public boolean raining() {
            return false;
        }

        @Override
        public boolean thundering() {
            return false;
        }

        @Override
        public int skyLight() {
            return 0;
        }

        @Override
        public int blockLight() {
            return 0;
        }

        @Override
        public ResourceLocation dimension() {
            return dimension;
        }

@Override
        public boolean scoreMatches(net.acousticarchitect.core.predicate.ScoreCondition score) {
            return true;
        }

        @Override
        public boolean advancementMatches(net.minecraft.resources.ResourceLocation advancement, boolean done) {
            return true;
        }

        @Override
        public boolean biomeMatches(java.util.List<String> biomesOrTags) {
            return true;
        }

        @Override
        public double y() {
            return 64.0;
        }
    };

    /** Records every start and stop; start results can be scripted. */
    static final class Recorder implements MixerPlanner.Listener {
        record Start(int soundId, UUID source, int clip, boolean loop, int fadeInTicks, boolean sting,
                     float pitch, float volume) {
        }

        record Stop(int soundId, int fadeOutTicks) {
        }

        final List<Start> starts = new ArrayList<>();
        final List<Stop> stops = new ArrayList<>();
        MixerPlanner.StartResult nextResult = MixerPlanner.StartResult.STARTED;

        @Override
        public MixerPlanner.StartResult start(MixerPlanner.Playback p) {
            if (nextResult == MixerPlanner.StartResult.STARTED) {
                starts.add(new Start(p.soundId(), p.src().id(), p.clipIndex(), p.loop(), p.fadeInTicks(), p.sting(),
                        p.pitchOverride(), p.volumeOverride()));
            }
            return nextResult;
        }

        @Override
        public void stop(int soundId, int fadeOutTicks) {
            stops.add(new Stop(soundId, fadeOutTicks));
        }

        record Replace(int soundId, CueSource src) {
        }

        final List<Replace> replaced = new ArrayList<>();

        @Override
        public void sourceReplaced(int soundId, CueSource src) {
            replaced.add(new Replace(soundId, src));
        }

        void clear() {
            starts.clear();
            stops.clear();
            replaced.clear();
        }

        Start lastStart() {
            return starts.get(starts.size() - 1);
        }
    }
}
