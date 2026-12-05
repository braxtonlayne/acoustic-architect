package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import org.junit.jupiter.api.Test;

/** Mandate: scatter voices, sequence steps and the per-tick scheduling allocate nothing once warm. */
class MixerPlannerScatterSequenceAllocationTest {
    /** Executor that ends every sound 7 ticks after it started, without allocating. */
    private static final class Ring implements MixerPlanner.Listener {
        final int[] ids = new int[64];
        final long[] ends = new long[64];
        int head;
        int count;
        long now;
        int starts;

        @Override
        public MixerPlanner.StartResult start(MixerPlanner.Playback p) {
            starts++;
            int slot = (head + count) & 63;
            ids[slot] = p.soundId();
            ends[slot] = now + 7;
            count++;
            return MixerPlanner.StartResult.STARTED;
        }

        @Override
        public void stop(int soundId, int fadeOutTicks) {
            for (int i = 0; i < count; i++) {
                int slot = (head + i) & 63;
                if (ids[slot] == soundId) {
                    ends[slot] = 0; // reported as ended on the next reap
                }
            }
        }

        void reap(MixerPlanner planner, long tick) {
            now = tick;
            while (count > 0 && ends[head] <= tick) {
                int id = ids[head];
                head = (head + 1) & 63;
                count--;
                planner.soundFinished(id, tick);
            }
            if (count == 64) {
                head = 0;
                count = 0;
            }
        }
    }

    @Test
    void scatterSequenceAndTempoCuesAllocateNothingPerTick() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();

        Ring ring = new Ring();
        MixerPlanner planner = new MixerPlanner(ring, new Mutes(), 5L);
        AcousticZone scatterZone = ScatterSequenceFixtures.box(Channel.AMBIENT,
                ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0, 0}, 5, 15, 0, 8f),
                ScatterSequenceFixtures.WHILE);
        AcousticZone sequenceZone = ScatterSequenceFixtures.box(Channel.SFX,
                ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {2, 3, 0}, 0, 0, 0, 8f),
                ScatterSequenceFixtures.ENTER);
        CueSource scatter = CueSource.of(scatterZone);
        CueSource sequenceSting = CueSource.of(sequenceZone);
        CueSource scatterBinding = PlannerFixtures.binding(1, Channel.SFX, 50,
                ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0}, 0, 0, 0, 5f), 0, 0);
        CueSource sequenceBinding = PlannerFixtures.binding(2, Channel.SFX, 50,
                ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {1, 2, 3}, 0, 0, 0, 5f), 0, 250);
        ObjectArrayList<CueSource> both = PlannerFixtures.list(scatter, sequenceSting);
        ObjectArrayList<CueSource> onlyScatter = PlannerFixtures.list(scatter);

        long tick = 0;
        for (int i = 0; i < 6000; i++) {
            step(planner, ring, ++tick, i, both, onlyScatter, scatterBinding, sequenceBinding);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        int startsBefore = ring.starts;
        for (int i = 6000; i < 26000; i++) {
            step(planner, ring, ++tick, i, both, onlyScatter, scatterBinding, sequenceBinding);
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        System.out.println("AUDIO-PERF planner scatter/sequence: 20000 ticks allocated " + allocated + " bytes, "
                + (ring.starts - startsBefore) + " sounds started");
        assertTrue(ring.starts - startsBefore > 500, "the scenario actually plays things");
        assertTrue(allocated < 4096, "allocated " + allocated + " bytes over 20000 ticks");
    }

    @Test
    void quantizedLayerFaderAllocatesNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        net.acousticarchitect.core.cue.Tempo tempo = new net.acousticarchitect.core.cue.Tempo(128f, 4,
                net.acousticarchitect.core.cue.Tempo.Quantize.BAR);
        LayerFader fader = new LayerFader();
        long frame = 0;
        long before = 0;
        for (int i = 0; i < 400_000; i++) {
            if (i == 100_000) {
                before = bean.getThreadAllocatedBytes(tid);
            }
            frame += 2400;
            fader.request((i / 50) % 2 == 0, tempo, frame, 48000);
            fader.poll(frame);
            fader.tick();
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        assertTrue(allocated < 2048, "allocated " + allocated + " bytes");
    }

    private static void step(MixerPlanner planner, Ring ring, long tick, int i, ObjectArrayList<CueSource> both,
                             ObjectArrayList<CueSource> onlyScatter, CueSource scatterBinding,
                             CueSource sequenceBinding) {
        ring.reap(planner, tick);
        if (tick % 2 == 0) {
            // the sequence zone is left and re-entered every 90 ticks (an ON_ENTER sting each time)
            planner.update(tick, (i / 45) % 2 == 0 ? both : onlyScatter, PlannerFixtures.CTX);
        }
        if (i % 17 == 0) {
            planner.fire(tick, scatterBinding, BindingTrigger.BLOCK_STEP, 10, 64, 10, -1, Float.NaN, Float.NaN);
        }
        if (i % 40 == 0) {
            planner.fire(tick, sequenceBinding, BindingTrigger.REDSTONE_RISING, 0, 64, 0, -1, Float.NaN, Float.NaN);
        }
        if (i % 333 == 0) {
            planner.stop(sequenceBinding.id());
        }
        planner.tick(tick);
    }
}
