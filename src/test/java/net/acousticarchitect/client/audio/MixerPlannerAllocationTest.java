package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.zone.Channel;
import org.junit.jupiter.api.Test;

/** Mandate: the planner's per-update work allocates nothing once warm, even with zones entering and leaving. */
class MixerPlannerAllocationTest {
    private static final int ENTER = 1;
    private static final int EXIT = 2;
    private static final int WHILE = 4;

    @Test
    void tenThousandUpdatesWithTwentyZonesAllocateAboutNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();

        MixerPlanner.Listener listener = new MixerPlanner.Listener() {
            @Override
            public MixerPlanner.StartResult start(MixerPlanner.Playback p) {
                return MixerPlanner.StartResult.STARTED; // no recording: the test list would allocate
            }

            @Override
            public void stop(int soundId, int fadeOutTicks) {
                // nothing to record
            }
        };
        Mutes mutes = new Mutes();
        MixerPlanner planner = new MixerPlanner(listener, mutes, 7L);

        CueSource[] zones = new CueSource[20];
        for (int i = 0; i < zones.length; i++) {
            Channel channel = i < 3 ? Channel.MUSIC : (i < 6 ? Channel.AMBIENT : Channel.SFX);
            PlaybackMode mode = i % 5 == 4 ? PlaybackMode.SHUFFLE_PLAYLIST : PlaybackMode.LOOP;
            int triggers = WHILE | (i % 4 == 0 ? ENTER | EXIT : 0);
            zones[i] = PlannerFixtures.zone(i + 1, PlannerFixtures.OWNER_A, channel, 100 - i,
                    PlannerFixtures.cue(mode, 3, 5, 20, 0), triggers, 500, 500, i == 0);
        }
        ObjectArrayList<CueSource> inside = new ObjectArrayList<>();
        long tick = 0;
        // warm-up: JIT, pools, hash tables, a few full enter/leave cycles
        for (int i = 0; i < 4000; i++) {
            tick += 2;
            churn(zones, inside, i);
            planner.update(tick, inside, PlannerFixtures.CTX);
            if (i % 25 == 0) {
                planner.soundFinished(1 + (i % 40), tick);
            }
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 4000; i < 14000; i++) {
            tick += 2;
            churn(zones, inside, i);
            planner.update(tick, inside, PlannerFixtures.CTX);
            if (i % 25 == 0) {
                planner.soundFinished(1 + (i % 40), tick);
            }
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        System.out.println("AUDIO-PERF planner: 10000 updates with 20 zones allocated " + allocated + " bytes");
        assertTrue(allocated < 4096, "allocated " + allocated + " bytes over 10000 updates");
    }

    /** Zones 0..19 inside, except a rotating handful that leave and re-enter. */
    private static void churn(CueSource[] zones, ObjectArrayList<CueSource> inside, int step) {
        inside.clear();
        for (int z = 0; z < zones.length; z++) {
            boolean out = z % 5 == 1 && (step / 40 + z) % 3 == 0;
            if (!out) {
                inside.add(zones[z]);
            }
        }
    }
}
