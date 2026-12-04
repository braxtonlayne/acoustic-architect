package net.acousticarchitect.client.audio;

import static net.acousticarchitect.client.audio.PlannerFixtures.CTX;
import static net.acousticarchitect.client.audio.PlannerFixtures.OWNER_A;
import static net.acousticarchitect.client.audio.PlannerFixtures.OWNER_B;
import static net.acousticarchitect.client.audio.PlannerFixtures.list;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.acousticarchitect.client.audio.PlannerFixtures.Recorder;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MixerPlannerTest {
    private static final int ENTER = 1;
    private static final int EXIT = 2;
    private static final int WHILE = 4;

    private Recorder rec;
    private Mutes mutes;
    private MixerPlanner planner;
    private long tick;

    @BeforeEach
    void setUp() {
        rec = new Recorder();
        mutes = new Mutes();
        planner = new MixerPlanner(rec, mutes, 42L);
        tick = 0;
    }

    private void update(CueSource... inside) {
        tick += 2;
        planner.update(tick, list(inside), CTX);
    }

    @Test
    void highestPriorityZonePlaysPerExclusiveChannel() {
        CueSource lowMusic = PlannerFixtures.zone(1, Channel.MUSIC, 40, PlaybackMode.LOOP, WHILE, 0, 0);
        CueSource highMusic = PlannerFixtures.zone(2, Channel.MUSIC, 80, PlaybackMode.LOOP, WHILE, 0, 0);
        CueSource ambient = PlannerFixtures.zone(3, Channel.AMBIENT, 10, PlaybackMode.LOOP, WHILE, 0, 0);
        // the cache hands the planner zones best first
        update(highMusic, lowMusic, ambient);
        assertEquals(2, rec.starts.size());
        assertTrue(rec.starts.stream().anyMatch(s -> s.source().equals(highMusic.id())));
        assertTrue(rec.starts.stream().anyMatch(s -> s.source().equals(ambient.id())));
        assertTrue(rec.starts.stream().noneMatch(s -> s.source().equals(lowMusic.id())));
        assertTrue(rec.starts.stream().allMatch(MixerPlannerTest::isLoop));
        assertEquals(1, planner.activeCount(Channel.MUSIC));
        assertEquals(1, planner.activeCount(Channel.AMBIENT));
        // nothing changes while nothing changes
        rec.clear();
        update(highMusic, lowMusic, ambient);
        assertTrue(rec.starts.isEmpty() && rec.stops.isEmpty());
    }

    private static boolean isLoop(Recorder.Start s) {
        return s.loop();
    }

    @Test
    void higherPriorityZoneCrossfadesAndLowerResumesWhenItLeaves() {
        CueSource calm = PlannerFixtures.zone(1, Channel.MUSIC, 40, PlaybackMode.LOOP, WHILE, 2000, 3000);
        CueSource battle = PlannerFixtures.zone(2, Channel.MUSIC, 90, PlaybackMode.LOOP, WHILE, 1000, 500);
        update(calm);
        int calmSound = rec.lastStart().soundId();
        assertEquals(40, rec.lastStart().fadeInTicks(), "2000 ms fade-in is 40 ticks");
        rec.clear();

        update(battle, calm);
        assertEquals(1, rec.stops.size());
        assertEquals(calmSound, rec.stops.get(0).soundId());
        assertEquals(60, rec.stops.get(0).fadeOutTicks(), "the old zone fades out over its own 3000 ms");
        assertEquals(1, rec.starts.size());
        assertEquals(battle.id(), rec.starts.get(0).source());
        assertEquals(20, rec.starts.get(0).fadeInTicks(), "the new zone fades in over its own 1000 ms");
        assertEquals(1, planner.fadingCount());
        int battleSound = rec.lastStart().soundId();
        rec.clear();

        // calm is still fading: the planner keeps counting it until its fade (plus grace) is over
        tick += 58;
        planner.update(tick, list(battle, calm), CTX);
        assertEquals(1, planner.fadingCount());
        tick += 8;
        planner.update(tick, list(battle, calm), CTX);
        assertEquals(0, planner.fadingCount());
        assertTrue(rec.starts.isEmpty());

        // battle ends: its sound fades over 500 ms (10 ticks) and calm comes back, fading in again
        update(calm);
        assertEquals(battleSound, rec.stops.get(0).soundId());
        assertEquals(10, rec.stops.get(0).fadeOutTicks());
        assertEquals(calm.id(), rec.lastStart().source());
        assertEquals(40, rec.lastStart().fadeInTicks());
    }

    @Test
    void anEditThatKeepsWhatPlaysHandsOverTheSourceWithoutRestarting() {
        CueSource zone = PlannerFixtures.zone(1, Channel.MUSIC, 50, PlaybackMode.LOOP, WHILE, 0, 1000);
        update(zone);
        int sound = rec.lastStart().soundId();
        rec.clear();
        // An edit replaces the zone object (new reverb, new label) but nothing that changes what plays.
        CueSource edited = new CueSource(new Object(), zone.id(), zone.ownerUuid(), "renamed owner", "renamed",
                zone.binding(), zone.channel(), zone.priority(), zone.fadeInMs(), zone.fadeOutMs(),
                zone.suppressVanillaMusic(), zone.spatialMode(), zone.attenuationDistance(), zone.occlusion(),
                zone.cue(), zone.conditions(), zone.enter(), zone.exit(), zone.whileInside(), zone.centerX(),
                zone.centerY(), zone.centerZ());
        assertTrue(zone.playsLike(edited));
        update(edited);
        assertEquals(List.of(), rec.starts, "no restart");
        assertEquals(List.of(), rec.stops, "no fade-out");
        assertEquals(List.of(new Recorder.Replace(sound, edited)), rec.replaced);
        rec.clear();
        update(edited);
        assertEquals(List.of(), rec.replaced, "handed over once");

        // An edit that changes what plays (here the priority) still restarts the sound.
        CueSource louder = new CueSource(new Object(), zone.id(), zone.ownerUuid(), zone.ownerName(), zone.label(),
                zone.binding(), zone.channel(), 60, zone.fadeInMs(), zone.fadeOutMs(), zone.suppressVanillaMusic(),
                zone.spatialMode(), zone.attenuationDistance(), zone.occlusion(), zone.cue(), zone.conditions(),
                zone.enter(), zone.exit(), zone.whileInside(), zone.centerX(), zone.centerY(), zone.centerZ());
        assertFalse(edited.playsLike(louder));
        update(louder);
        assertEquals(List.of(new Recorder.Stop(sound, 20)), rec.stops);
        assertEquals(1, rec.starts.size());
        assertEquals(List.of(), rec.replaced);
    }

    @Test
    void leavingAZoneFadesItOutOverItsFadeOut() {
        CueSource zone = PlannerFixtures.zone(1, Channel.AMBIENT, 50, PlaybackMode.LOOP, WHILE, 0, 1500);
        update(zone);
        int sound = rec.lastStart().soundId();
        rec.clear();
        update();
        assertEquals(List.of(new Recorder.Stop(sound, 30)), rec.stops);
        assertTrue(rec.starts.isEmpty());
        assertEquals(0, planner.activeCount(Channel.AMBIENT));
        assertEquals(0, planner.liveCount());
    }

    @Test
    void sfxZonesOverlapUpToTheCap() {
        List<CueSource> zones = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            zones.add(PlannerFixtures.zone(i + 1, Channel.SFX, 50, PlaybackMode.LOOP, WHILE, 0, 0));
        }
        update(zones.toArray(new CueSource[0]));
        assertEquals(MixerPlanner.SFX_CAP, rec.starts.size());
        assertEquals(MixerPlanner.SFX_CAP, planner.activeCount(Channel.SFX));
        // one leaves: a waiting zone takes the freed slot
        rec.clear();
        zones.remove(0);
        update(zones.toArray(new CueSource[0]));
        assertEquals(1, rec.stops.size());
        assertEquals(1, rec.starts.size());
        assertEquals(MixerPlanner.SFX_CAP, planner.activeCount(Channel.SFX));
    }

    @Test
    void sfxEventsBeyondTheCapAreDropped() {
        SoundCueProfile shot = PlannerFixtures.cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0);
        for (int i = 0; i < 12; i++) {
            planner.fire(tick, PlannerFixtures.binding(i + 1, Channel.SFX, 50, shot, 0, 0), BindingTrigger.BLOCK_OPEN,
                    1, 2, 3, -1, Float.NaN, Float.NaN);
        }
        assertEquals(MixerPlanner.SFX_CAP, rec.starts.size());
        assertEquals(MixerPlanner.SFX_CAP, planner.liveCount(), "the 4 over the cap were dropped, not queued");
    }

    @Test
    void enterAndExitTriggersFireOnceAtTheEdges() {
        CueSource zone = PlannerFixtures.zone(1, Channel.SFX, 50, PlaybackMode.ONE_SHOT, ENTER | EXIT, 0, 0);
        update();
        assertTrue(rec.starts.isEmpty());
        update(zone);
        assertEquals(1, rec.starts.size(), "ON_ENTER on the update that sees the camera inside");
        assertTrue(rec.lastStart().sting());
        assertFalse(rec.lastStart().loop());
        update(zone);
        update(zone);
        assertEquals(1, rec.starts.size(), "no repeat while inside");
        planner.soundFinished(rec.lastStart().soundId(), tick);
        update();
        assertEquals(2, rec.starts.size(), "ON_EXIT on the update that sees the camera outside");
        update();
        assertEquals(2, rec.starts.size());
    }

    @Test
    void whileInsideLoopStartsOnEnterAndStopsOnExit() {
        CueSource zone = PlannerFixtures.zone(1, Channel.AMBIENT, 50, PlaybackMode.LOOP, WHILE, 100, 100);
        update(zone);
        assertTrue(rec.lastStart().loop());
        assertFalse(rec.lastStart().sting());
        update(zone);
        assertEquals(1, rec.starts.size());
        update();
        assertEquals(1, rec.stops.size());
    }

    @Test
    void oneShotWhileInsidePlaysOncePerEntry() {
        CueSource zone = PlannerFixtures.zone(1, Channel.SFX, 50, PlaybackMode.ONE_SHOT, WHILE, 0, 0);
        update(zone);
        assertEquals(1, rec.starts.size());
        assertFalse(rec.lastStart().loop());
        planner.soundFinished(rec.lastStart().soundId(), tick);
        update(zone);
        update(zone);
        assertEquals(1, rec.starts.size(), "finished, still inside: silent");
        update();
        update(zone);
        assertEquals(2, rec.starts.size(), "plays again on the next entry");
    }

    @Test
    void oncePerPlayerSessionRemembersUntilReset() {
        CueSource enter = PlannerFixtures.zone(1, OWNER_A, Channel.SFX, 50,
                PlannerFixtures.cue(PlaybackMode.ONCE_PER_PLAYER_SESSION, 1, 0, 0, 0), ENTER, 0, 0, false);
        CueSource inside = PlannerFixtures.zone(2, OWNER_A, Channel.SFX, 50,
                PlannerFixtures.cue(PlaybackMode.ONCE_PER_PLAYER_SESSION, 1, 0, 0, 0), WHILE, 0, 0, false);
        for (int round = 0; round < 3; round++) {
            update(enter, inside);
            if (rec.starts.size() > 0) {
                for (Recorder.Start s : new ArrayList<>(rec.starts)) {
                    planner.soundFinished(s.soundId(), tick);
                }
            }
            update();
        }
        assertEquals(2, rec.starts.size(), "each cue plays on the first entry only");
        planner.resetSession();
        update(enter, inside);
        assertEquals(4, rec.starts.size(), "a new session plays them again");
    }

    @Test
    void shufflePlaysEveryClipWithoutImmediateRepeatsAndGapsStayInBounds() {
        int minGap = 10;
        int maxGap = 30;
        SoundCueProfile cue = PlannerFixtures.cue(PlaybackMode.SHUFFLE_PLAYLIST, 4, minGap, maxGap, 0);
        CueSource zone = PlannerFixtures.zone(1, OWNER_A, Channel.MUSIC, 50, cue, WHILE, 0, 0, true);
        update(zone);
        List<Integer> order = new ArrayList<>();
        order.add(rec.lastStart().clip());
        for (int clip = 0; clip < 60; clip++) {
            int sound = rec.lastStart().soundId();
            long finishedAt = tick;
            planner.soundFinished(sound, tick);
            int before = rec.starts.size();
            while (rec.starts.size() == before) {
                update(zone);
                assertTrue(tick - finishedAt <= maxGap + 2, "gap exceeded max: " + (tick - finishedAt));
            }
            long gap = tick - finishedAt;
            assertTrue(gap >= minGap, "gap " + gap + " below min " + minGap);
            assertTrue(planner.isSuppressingVanillaMusic(), "the zone keeps owning the channel during the gap");
            order.add(rec.lastStart().clip());
        }
        for (int i = 1; i < order.size(); i++) {
            assertNotEquals(order.get(i - 1), order.get(i), "clip repeated at " + i + ": " + order);
        }
        for (int bag = 0; bag + 4 <= order.size(); bag += 4) {
            Set<Integer> seen = new HashSet<>(order.subList(bag, bag + 4));
            assertEquals(4, seen.size(), "every clip plays once per shuffle round: " + order);
        }
    }

    @Test
    void oneShotCuesVaryTheirClip() {
        SoundCueProfile cue = PlannerFixtures.cue(PlaybackMode.ONE_SHOT, 3, 0, 0, 0);
        CueSource binding = PlannerFixtures.binding(1, Channel.SFX, 50, cue, 0, 0);
        int previous = -1;
        for (int i = 0; i < 40; i++) {
            rec.clear();
            planner.fire(tick, binding, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
            int clip = rec.lastStart().clip();
            assertNotEquals(previous, clip);
            previous = clip;
            planner.soundFinished(rec.lastStart().soundId(), tick);
        }
    }

    @Test
    void mutedCreatorsAndZonesNeverPlayAndMutingStopsPlayback() {
        CueSource a = PlannerFixtures.zone(1, OWNER_A, Channel.AMBIENT, 50,
                PlannerFixtures.cue(PlaybackMode.LOOP, 1, 0, 0, 0), WHILE, 0, 400, false);
        CueSource b = PlannerFixtures.zone(2, OWNER_B, Channel.SFX, 50,
                PlannerFixtures.cue(PlaybackMode.LOOP, 1, 0, 0, 0), WHILE, 0, 0, false);
        mutes.muteCreator(OWNER_A);
        update(a, b);
        assertEquals(1, rec.starts.size());
        assertEquals(b.id(), rec.starts.get(0).source());
        mutes.muteZone(b.id());
        rec.clear();
        update(a, b);
        assertEquals(1, rec.stops.size(), "muting a playing zone stops it");
        assertTrue(rec.starts.isEmpty());
        // muted sources never produce enter/exit stings either
        CueSource sting = PlannerFixtures.zone(3, OWNER_A, Channel.SFX, 50,
                PlannerFixtures.cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0), ENTER | EXIT, 0, 0, false);
        update(sting);
        update();
        assertTrue(rec.starts.isEmpty());
        // and a muted binding does not fire
        planner.fire(tick, PlannerFixtures.binding(9, Channel.SFX, 50,
                PlannerFixtures.cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0), 0, 0), BindingTrigger.BLOCK_OPEN, 0, 0, 0, -1,
                Float.NaN, Float.NaN);
        assertTrue(rec.starts.isEmpty(), "binding 9 belongs to a muted creator");
    }

    @Test
    void conditionsDecideWhetherAZoneCountsAsInside() {
        net.acousticarchitect.core.cue.Conditions night = new net.acousticarchitect.core.cue.Conditions(
                net.acousticarchitect.core.cue.TimeOfDay.NIGHT, net.acousticarchitect.core.cue.Weather.ANY, 15, 15, null,
                -2048, 2048);
        CueSource base = PlannerFixtures.zone(1, Channel.AMBIENT, 50, PlaybackMode.LOOP, WHILE, 0, 0);
        CueSource nightOnly = new CueSource(base.origin(), base.id(), base.ownerUuid(), base.ownerName(), base.label(),
                false, base.channel(), base.priority(), 0, 0, false, base.spatialMode(), 16f, false, base.cue(), night,
                false, false, true, 0, 0, 0);
        update(nightOnly); // CTX is at day time 0, which is DAY
        assertTrue(rec.starts.isEmpty());
    }

    @Test
    void bindingMusicOutbidsZoneMusicAndTheZoneResumesWhenItStops() {
        CueSource zone = PlannerFixtures.zone(1, OWNER_A, Channel.MUSIC, 50,
                PlannerFixtures.cue(PlaybackMode.LOOP, 1, 0, 0, 0), WHILE, 500, 500, true);
        CueSource boss = PlannerFixtures.binding(5, Channel.MUSIC, 90,
                PlannerFixtures.cue(PlaybackMode.LOOP, 1, 0, 0, 0), 200, 1000);
        update(zone);
        int zoneSound = rec.lastStart().soundId();
        rec.clear();
        planner.fire(tick, boss, BindingTrigger.ENTITY_PROXIMITY, 1, 2, 3, 77, Float.NaN, Float.NaN);
        assertEquals(zoneSound, rec.stops.get(0).soundId());
        assertEquals(boss.id(), rec.lastStart().source());
        assertTrue(rec.lastStart().loop(), "a LOOP binding loops until it is stopped");
        assertTrue(planner.hasEvent(boss.id()));
        rec.clear();
        update(zone);
        assertTrue(rec.starts.isEmpty(), "zone music waits while the boss music holds the channel");
        planner.stop(boss.id());
        assertEquals(20, rec.stops.get(0).fadeOutTicks());
        update(zone);
        assertEquals(zone.id(), rec.lastStart().source());
    }

    @Test
    void lowerPriorityEventIsDroppedWhileHigherMusicPlays() {
        CueSource zone = PlannerFixtures.zone(1, Channel.MUSIC, 80, PlaybackMode.LOOP, WHILE, 0, 0);
        update(zone);
        rec.clear();
        planner.fire(tick, PlannerFixtures.binding(5, Channel.MUSIC, 20,
                PlannerFixtures.cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0), 0, 0), BindingTrigger.ENTITY_AGGRO, 0, 0, 0, -1,
                Float.NaN, Float.NaN);
        assertTrue(rec.starts.isEmpty() && rec.stops.isEmpty());
        assertEquals(1, planner.liveCount());
    }

    @Test
    void analogOverridesReachTheListener() {
        CueSource binding = PlannerFixtures.binding(1, Channel.SFX, 50,
                PlannerFixtures.cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0), 0, 0);
        planner.fire(tick, binding, BindingTrigger.REDSTONE_ANALOG, 0, 0, 0, -1, 1.25f, Float.NaN);
        assertEquals(1.25f, rec.lastStart().pitch());
        assertTrue(Float.isNaN(rec.lastStart().volume()));
    }

    @Test
    void cooldownLimitsHowOftenAnEventStarts() {
        CueSource binding = PlannerFixtures.binding(1, Channel.SFX, 50,
                PlannerFixtures.cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 100), 0, 0);
        planner.fire(0, binding, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        planner.fire(60, binding, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(1, rec.starts.size());
        planner.fire(100, binding, BindingTrigger.BLOCK_STEP, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(2, rec.starts.size());
    }

    @Test
    void pendingAudioIsRetriedAndEventsGiveUp() {
        CueSource zone = PlannerFixtures.zone(1, Channel.MUSIC, 50, PlaybackMode.LOOP, WHILE, 0, 0);
        rec.nextResult = MixerPlanner.StartResult.PENDING;
        update(zone);
        update(zone);
        assertTrue(rec.starts.isEmpty());
        rec.nextResult = MixerPlanner.StartResult.STARTED;
        update(zone); // tick 6: still inside the 20-tick back-off
        assertTrue(rec.starts.isEmpty());
        for (int i = 0; i < 10 && rec.starts.isEmpty(); i++) {
            update(zone);
        }
        assertEquals(1, rec.starts.size());
        assertTrue(tick >= MixerPlanner.PENDING_RETRY_TICKS);

        CueSource binding = PlannerFixtures.binding(2, Channel.SFX, 50,
                PlannerFixtures.cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0), 0, 0);
        rec.nextResult = MixerPlanner.StartResult.PENDING;
        planner.fire(tick, binding, BindingTrigger.BLOCK_OPEN, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertTrue(planner.hasEvent(binding.id()));
        for (long t = tick; t < tick + MixerPlanner.EVENT_PENDING_TIMEOUT_TICKS + 40; t += 2) {
            planner.update(t, new ObjectArrayList<>(), CTX);
        }
        assertFalse(planner.hasEvent(binding.id()), "an event whose audio never arrives is dropped");
    }

    @Test
    void failedSoundsBackOffInsteadOfRetryingEveryUpdate() {
        CueSource zone = PlannerFixtures.zone(1, Channel.AMBIENT, 50, PlaybackMode.LOOP, WHILE, 0, 0);
        CountingFailures counting = new CountingFailures();
        MixerPlanner p = new MixerPlanner(counting, mutes, 1L);
        for (long t = 2; t <= MixerPlanner.FAILED_RETRY_TICKS; t += 2) {
            p.update(t, list(zone), CTX);
        }
        assertTrue(counting.attempts <= 2, "attempts " + counting.attempts);
    }

    private static final class CountingFailures implements MixerPlanner.Listener {
        int attempts;

        @Override
        public MixerPlanner.StartResult start(MixerPlanner.Playback p) {
            attempts++;
            return MixerPlanner.StartResult.FAILED;
        }

        @Override
        public void stop(int soundId, int fadeOutTicks) {
            // nothing started, nothing to stop
        }
    }

    @Test
    void editedZonesRestartWithACrossfade() {
        CueSource v1 = PlannerFixtures.zone(1, Channel.MUSIC, 50, PlaybackMode.LOOP, WHILE, 0, 500);
        CueSource v2 = new CueSource(new Object(), v1.id(), v1.ownerUuid(), v1.ownerName(), v1.label(), false,
                v1.channel(), v1.priority(), 250, 500, false, v1.spatialMode(), 16f, false, v1.cue(), v1.conditions(),
                false, false, true, 0, 0, 0); // a new fade-in changes how it plays
        assertFalse(v1.playsLike(v2));
        update(v1);
        rec.clear();
        update(v2);
        assertEquals(1, rec.stops.size());
        assertEquals(1, rec.starts.size());
    }

    @Test
    void stopAllSilencesEverythingImmediately() {
        update(PlannerFixtures.zone(1, Channel.MUSIC, 50, PlaybackMode.LOOP, WHILE, 0, 5000),
                PlannerFixtures.zone(2, Channel.AMBIENT, 50, PlaybackMode.LOOP, WHILE, 0, 5000));
        rec.clear();
        planner.stopAll(tick);
        assertEquals(2, rec.stops.size());
        assertTrue(rec.stops.stream().allMatch(s -> s.fadeOutTicks() == 0));
        assertEquals(0, planner.liveCount());
        assertFalse(planner.isSuppressingVanillaMusic());
    }
}
