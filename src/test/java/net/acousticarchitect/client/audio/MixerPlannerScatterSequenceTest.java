package net.acousticarchitect.client.audio;

import static net.acousticarchitect.client.audio.PlannerFixtures.CTX;
import static net.acousticarchitect.client.audio.PlannerFixtures.list;
import static net.acousticarchitect.client.audio.ScatterSequenceFixtures.ENTER;
import static net.acousticarchitect.client.audio.ScatterSequenceFixtures.WHILE;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.HashSet;
import java.util.Set;
import net.acousticarchitect.client.audio.ScatterSequenceFixtures.Driver;
import net.acousticarchitect.client.audio.ScatterSequenceFixtures.Voice;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import org.junit.jupiter.api.Test;

/** SCATTER voices and SEQUENCE steps in the planner, driven by a fake clock and fake clip lengths. */
class MixerPlannerScatterSequenceTest {
    private static final ObjectArrayList<CueSource> NOBODY = new ObjectArrayList<>();

    private static MixerPlanner planner(Driver d) {
        MixerPlanner p = new MixerPlanner(d, new Mutes(), 11L);
        d.planner = p;
        return p;
    }

    private static CueSource binding(int id, SoundCueProfile cue) {
        return PlannerFixtures.binding(id, Channel.SFX, 50, cue, 0, 0);
    }

    // ------------------------------------------------------------------------------------------------ scatter

    @Test
    void bindingScatterPlaysOneRandomClipPositionalWithinRadius() {
        Driver d = new Driver();
        MixerPlanner planner = planner(d);
        SoundCueProfile cue = ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0, 0, 0}, 0, 0, 0, 6f);
        CueSource src = binding(1, cue);
        Set<Integer> clips = new HashSet<>();
        for (int i = 0; i < 40; i++) {
            long t = i * 20L;
            d.advance(t);
            planner.fire(t, src, BindingTrigger.BLOCK_INTERACT, 100, 64, -50, -1, Float.NaN, Float.NaN);
            Voice v = d.started.get(d.started.size() - 1);
            assertTrue(v.scatter());
            assertTrue(v.clip() >= 0 && v.clip() < 4);
            clips.add(v.clip());
            double dist = Math.sqrt((v.x() - 100) * (v.x() - 100) + (v.y() - 64) * (v.y() - 64)
                    + (v.z() + 50) * (v.z() + 50));
            assertTrue(dist <= 6.0 + 1e-9, "voice " + dist + " blocks from the target");
        }
        assertEquals(40, d.started.size(), "one voice per fire");
        assertTrue(clips.size() > 1, "different clips get picked");
        for (int i = 1; i < d.started.size(); i++) {
            assertTrue(d.started.get(i).clip() != d.started.get(i - 1).clip(), "never the same clip twice in a row");
        }
    }

    @Test
    void scatterBindingKeepsAtMostTwoVoicesPerSource() {
        Driver d = new Driver();
        d.lengthTicks = 0; // voices never end by themselves
        MixerPlanner planner = planner(d);
        CueSource src = binding(1, ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0}, 0, 0, 0, 4f));
        CueSource other = binding(2, ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0}, 0, 0, 0, 4f));
        for (int i = 0; i < 5; i++) {
            planner.fire(i, src, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        }
        assertEquals(2, d.started.size());
        assertEquals(MixerPlanner.SCATTER_VOICE_CAP, planner.voiceCount());
        planner.fire(6, other, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(3, d.started.size(), "the cap is per source");
        planner.soundFinished(d.started.get(0).soundId(), 7);
        planner.fire(7, src, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(4, d.started.size(), "a finished voice frees a slot");
    }

    @Test
    void scatterCooldownBlocksFiresAndStopFadesVoicesOut() {
        Driver d = new Driver();
        d.lengthTicks = 0;
        MixerPlanner planner = planner(d);
        CueSource src = PlannerFixtures.binding(1, Channel.SFX, 50,
                ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0}, 0, 0, 30, 4f), 0, 750);
        planner.fire(0, src, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        planner.fire(10, src, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(1, d.started.size(), "cooldown holds the second fire back");
        planner.fire(30, src, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(2, d.started.size());
        planner.stop(src.id());
        assertEquals(2, d.stopped.size());
        assertEquals(15, d.stopped.get(0)[1], "voices take the source's fade-out");
        assertEquals(0, planner.voiceCount());
    }

    @Test
    void scatterZoneSpawnsEveryGapInsideTheShapeAndStopsWhenLeaving() {
        Driver d = new Driver();
        d.lengthTicks = 6;
        MixerPlanner planner = planner(d);
        AcousticZone zone = ScatterSequenceFixtures.box(Channel.AMBIENT,
                ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0, 0}, 20, 40, 0, 8f), WHILE);
        CueSource src = CueSource.of(zone);
        ObjectArrayList<CueSource> inside = list(src);
        for (long t = 1; t <= 400; t++) {
            d.now = t;
            if (t % 2 == 0) {
                planner.update(t, inside, CTX);
            }
            d.advance(t);
        }
        assertTrue(d.started.size() >= 10, "about one voice per 30 ticks: " + d.started.size());
        assertEquals(2, d.started.get(0).tick(), "the first voice sounds on entry");
        Set<String> spots = new HashSet<>();
        for (int i = 0; i < d.started.size(); i++) {
            Voice v = d.started.get(i);
            assertTrue(v.scatter(), "scatter voices are positional whatever the zone's spatial mode");
            assertTrue(zone.shape().contains(v.x(), v.y(), v.z()), "inside the zone: " + v.x() + "," + v.y() + "," + v.z());
            spots.add(v.x() + "/" + v.y() + "/" + v.z());
            if (i > 0) {
                long gap = v.tick() - d.started.get(i - 1).tick();
                assertTrue(gap >= 20 && gap <= 40, "gap " + gap);
            }
        }
        assertEquals(d.started.size(), spots.size(), "every voice gets its own point");

        // a voice that is still playing fades out when the listener leaves
        d.lengthTicks = 0;
        long t = 401;
        while (planner.voiceCount() == 0 && t < 700) {
            d.now = t;
            if (t % 2 == 0) {
                planner.update(t, inside, CTX);
            }
            d.advance(t);
            t++;
        }
        assertTrue(planner.voiceCount() > 0);
        int before = d.stopped.size();
        planner.update(t + 2, NOBODY, CTX);
        assertTrue(d.stopped.size() > before, "voices fade out when the zone is left");
        assertEquals(10, d.stopped.get(d.stopped.size() - 1)[1]);
        assertEquals(0, planner.voiceCount());
        long count = d.started.size();
        for (long u = t + 3; u < t + 200; u++) {
            d.advance(u);
        }
        assertEquals(count, d.started.size(), "nothing scatters outside the zone");
    }

    @Test
    void scatterZoneNeverStacksMoreThanTwoVoicesAndRespectsCooldown() {
        Driver d = new Driver();
        d.lengthTicks = 0; // voices last forever
        MixerPlanner planner = planner(d);
        AcousticZone zone = ScatterSequenceFixtures.box(Channel.SFX,
                ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0}, 1, 1, 0, 8f), WHILE);
        ObjectArrayList<CueSource> inside = list(CueSource.of(zone));
        for (long t = 2; t <= 100; t++) {
            d.now = t;
            if (t % 2 == 0) {
                planner.update(t, inside, CTX);
            }
            d.advance(t);
        }
        assertEquals(2, d.started.size());
        planner.soundFinished(d.started.get(0).soundId(), 101);
        d.advance(101);
        d.advance(102);
        assertEquals(3, d.started.size(), "a freed slot is refilled");

        Driver slow = new Driver();
        slow.lengthTicks = 1;
        MixerPlanner p2 = planner(slow);
        AcousticZone gated = ScatterSequenceFixtures.box(Channel.SFX,
                ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0}, 1, 2, 50, 8f), WHILE);
        ObjectArrayList<CueSource> in2 = list(CueSource.of(gated));
        for (long t = 2; t <= 300; t++) {
            slow.now = t;
            if (t % 2 == 0) {
                p2.update(t, in2, CTX);
            }
            slow.advance(t);
        }
        for (int i = 1; i < slow.started.size(); i++) {
            assertTrue(slow.started.get(i).tick() - slow.started.get(i - 1).tick() >= 50, "cooldown is the floor");
        }
    }

    @Test
    void scatterZoneStopsWhenOutbidOnItsChannel() {
        Driver d = new Driver();
        d.lengthTicks = 0;
        MixerPlanner planner = planner(d);
        CueSource scatter = CueSource.of(ScatterSequenceFixtures.box(Channel.AMBIENT,
                ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0}, 5, 5, 0, 8f), WHILE)
                .withPriority(10));
        CueSource loud = PlannerFixtures.zone(9, Channel.AMBIENT, 90, PlaybackMode.LOOP, WHILE, 0, 0);
        planner.update(2, list(scatter), CTX);
        d.advance(2);
        assertEquals(1, planner.voiceCount());
        planner.update(4, list(loud, scatter), CTX);
        assertEquals(0, planner.voiceCount(), "the outbid scatter zone is silent");
        int starts = d.started.size();
        for (long t = 5; t < 60; t++) {
            d.advance(t);
        }
        assertEquals(starts, d.started.size(), "no scatter voices while the louder zone holds the channel");
        assertEquals(2, starts, "one voice before, then the louder loop");
    }

    // ------------------------------------------------------------------------------------------------ sequence

    @Test
    void sequencePlaysClipsInOrderEachDelayAfterThePreviousEnds() {
        Driver d = new Driver();
        d.lengthTicks = 10;
        MixerPlanner planner = planner(d);
        CueSource src = binding(1, ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {5, 3, 0}, 0, 0, 0, 8f));
        for (long t = 0; t < 100; t++) {
            d.advance(t);
            if (t == 100 - 90) {
                planner.fire(t, src, BindingTrigger.REDSTONE_RISING, 1, 2, 3, -1, Float.NaN, Float.NaN);
            }
        }
        // fired at 10: clip 0 at 15, ends 25, clip 1 at 28, ends 38, clip 2 at 38 (no delay)
        assertArrayEquals(new long[] {15, 28, 38}, d.startTicks());
        assertEquals(0, d.started.get(0).clip());
        assertEquals(1, d.started.get(1).clip());
        assertEquals(2, d.started.get(2).clip());
        assertFalse(d.started.get(0).scatter());
        assertEquals(0, planner.liveCount(), "the sequence is over after its last clip");
    }

    @Test
    void sequenceWithoutDelaysStartsRightAwayAndFollowsOnEnds() {
        Driver d = new Driver();
        d.lengthTicks = 4;
        MixerPlanner planner = planner(d);
        CueSource src = binding(1, ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {0, 0}, 0, 0, 0, 8f));
        d.advance(0);
        d.now = 1;
        planner.fire(1, src, BindingTrigger.REDSTONE_RISING, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(1, d.started.size(), "clip 0 starts in the fire with no delay");
        for (long t = 1; t < 30; t++) {
            d.advance(t);
        }
        assertArrayEquals(new long[] {1, 5}, d.startTicks());
    }

    @Test
    void newFireRestartsARunningSequenceUnlessCooldownBlocks() {
        Driver d = new Driver();
        d.lengthTicks = 10;
        MixerPlanner planner = planner(d);
        CueSource src = binding(1, ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {2, 2, 2}, 0, 0, 0, 8f));
        planner.fire(0, src, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        for (long t = 1; t <= 20; t++) {
            d.advance(t);
        }
        // clip 0 at 2 (ends 12), clip 1 at 14 and still playing at 20
        assertArrayEquals(new long[] {2, 14}, d.startTicks());
        int playing = d.started.get(1).soundId();
        planner.fire(20, src, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertTrue(d.stopped.stream().anyMatch(s -> s[0] == playing), "the running clip is cut off");
        for (long t = 21; t <= 60; t++) {
            d.advance(t);
        }
        long[] ticks = d.startTicks();
        assertArrayEquals(new long[] {2, 14, 22, 34, 46}, ticks, "it started over from clip 0");
        assertEquals(0, d.started.get(2).clip());
        assertEquals(2, d.started.get(4).clip());

        Driver d2 = new Driver();
        d2.lengthTicks = 10;
        MixerPlanner p2 = planner(d2);
        CueSource gated = binding(2, ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {2, 2}, 0, 0, 100, 8f));
        p2.fire(0, gated, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        for (long t = 1; t <= 14; t++) {
            d2.advance(t);
        }
        p2.fire(14, gated, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertTrue(d2.stopped.isEmpty(), "the cooldown keeps the running sequence");
        for (long t = 15; t <= 60; t++) {
            d2.advance(t);
        }
        assertArrayEquals(new long[] {2, 14}, d2.startTicks());
    }

    @Test
    void stopCutsTheWholeSequenceIncludingPendingClips() {
        Driver d = new Driver();
        d.lengthTicks = 10;
        MixerPlanner planner = planner(d);
        CueSource src = binding(1, ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {0, 20, 20}, 0, 0, 0, 8f));
        planner.fire(0, src, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        for (long t = 1; t <= 15; t++) {
            d.advance(t); // clip 0 ended at 10; clip 1 waits for 30
        }
        assertEquals(1, d.started.size());
        assertTrue(planner.hasEvent(src.id()));
        planner.stop(src.id());
        assertFalse(planner.hasEvent(src.id()));
        for (long t = 16; t <= 100; t++) {
            d.advance(t);
        }
        assertEquals(1, d.started.size(), "the pending clips never start");

        // stopping while a clip plays fades it out
        d.stopped.clear();
        planner.fire(101, src, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(2, d.started.size());
        planner.stop(src.id());
        assertEquals(1, d.stopped.size());
    }

    @Test
    void sequenceKeepsItsExclusiveChannelThroughTheDelaysAndZonesStartOnEnter() {
        Driver d = new Driver();
        d.lengthTicks = 6;
        MixerPlanner planner = planner(d);
        AcousticZone zone = ScatterSequenceFixtures.box(Channel.MUSIC,
                ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {4, 10}, 0, 0, 0, 8f), ENTER).withFades(0, 0)
                .withPriority(70);
        CueSource seq = CueSource.of(zone);
        CueSource weaker = PlannerFixtures.zone(5, Channel.MUSIC, 10, PlaybackMode.LOOP, WHILE, 0, 0);
        long t = 2;
        d.now = t;
        planner.update(t, list(seq, weaker), CTX);
        d.advance(t);
        for (t = 3; t <= 27; t++) {
            d.now = t;
            if (t % 2 == 0) {
                planner.update(t, list(seq, weaker), CTX);
            }
            d.advance(t);
            assertTrue(d.started.stream().noneMatch(v -> v.source().equals(weaker.id())),
                    "the sequence holds the channel through its delays (tick " + t + ")");
        }
        long[] seqTicks = d.started.stream().filter(v -> v.source().equals(seq.id())).mapToLong(Voice::tick).toArray();
        assertArrayEquals(new long[] {6, 22}, seqTicks, "clip 0 after 4 ticks, clip 1 10 ticks after the first ended");
        for (t = 28; t <= 40; t++) {
            d.now = t;
            if (t % 2 == 0) {
                planner.update(t, list(seq, weaker), CTX);
            }
            d.advance(t);
        }
        assertEquals(1, d.started.stream().filter(v -> v.source().equals(weaker.id())).count(),
                "the weaker zone plays once the sequence is over");
    }
}
