package net.acousticarchitect.client.audio;

import static net.acousticarchitect.client.audio.PlannerFixtures.CTX;
import static net.acousticarchitect.client.audio.PlannerFixtures.OWNER_A;
import static net.acousticarchitect.client.audio.PlannerFixtures.list;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.management.ManagementFactory;
import net.acousticarchitect.client.audio.PlannerFixtures.Recorder;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Client-side chance rolls of zones and the group filter of the planner. */
class MixerPlannerChanceGroupTest {
    private static final int ENTER = 1;
    private static final int EXIT = 2;
    private static final int WHILE = 4;

    private Recorder rec;
    private GroupState groups;
    private MixerPlanner planner;
    private long tick;

    @BeforeEach
    void setUp() {
        rec = new Recorder();
        groups = new GroupState();
        planner = newPlanner(rec, 42L);
        tick = 0;
    }

    private MixerPlanner newPlanner(MixerPlanner.Listener listener, long seed) {
        MixerPlanner p = new MixerPlanner(listener, new Mutes(), seed);
        p.setGroups(groups);
        return p;
    }

    private void update(CueSource... inside) {
        tick += 2;
        planner.update(tick, list(inside), CTX);
    }

    private static SoundCueProfile cue(PlaybackMode mode, int clips, int minGap, int maxGap, float chance) {
        return PlannerFixtures.cue(mode, clips, minGap, maxGap, 0).withChance(chance);
    }

    private static CueSource zone(long id, Channel channel, SoundCueProfile cue, int triggers, String group) {
        CueSource s = PlannerFixtures.zone(id, OWNER_A, channel, 50, cue, triggers, 0, 500, false);
        AcousticZone origin = AcousticZone.create(OWNER_A, "owner",
                new ZoneShape.Box(BlockPos.ZERO, new BlockPos(7, 7, 7))).withGroup(group);
        return withOrigin(s, origin);
    }

    private static CueSource binding(long id, SoundCueProfile cue, String group) {
        CueSource s = PlannerFixtures.binding(id, Channel.MUSIC, 50, cue, 0, 500);
        AcousticBinding origin = AcousticBinding.create(OWNER_A, "owner", new BindingTarget.Block(0L),
                BindingTrigger.BLOCK_INTERACT.bit()).withGroup(group);
        return withOrigin(s, origin);
    }

    private static CueSource withOrigin(CueSource s, Object origin) {
        return new CueSource(origin, s.id(), s.ownerUuid(), s.ownerName(), s.label(), s.binding(), s.channel(),
                s.priority(), s.fadeInMs(), s.fadeOutMs(), s.suppressVanillaMusic(), s.spatialMode(),
                s.attenuationDistance(), s.occlusion(), s.cue(), s.conditions(), s.enter(), s.exit(), s.whileInside(),
                s.centerX(), s.centerY(), s.centerZ());
    }

    private int finished;

    /** Reports every sound started since the last call as ended. */
    private void finishAll() {
        for (; finished < rec.starts.size(); finished++) {
            planner.soundFinished(rec.starts.get(finished).soundId(), tick);
        }
    }

    private int startsOf(CueSource src) {
        int n = 0;
        for (Recorder.Start s : rec.starts) {
            if (s.source().equals(src.id())) {
                n++;
            }
        }
        return n;
    }

    // ---- chance ----

    @Test
    void enterAndExitStingsNeverAtZeroAlwaysAtOne() {
        CueSource never = zone(1, Channel.SFX, cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0f), ENTER | EXIT, "");
        CueSource always = zone(2, Channel.SFX, cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 1f), ENTER | EXIT, "");
        for (int i = 0; i < 40; i++) {
            update(never, always);
            finishAll();
            update();
            finishAll();
        }
        assertEquals(0, startsOf(never));
        assertEquals(80, startsOf(always), "one enter and one exit sting per visit");
    }

    @Test
    void halfChanceStingsVaryAndRepeatForTheSameSeed() {
        CueSource half = zone(1, Channel.SFX, cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0.5f), ENTER, "");
        String a = stingPattern(half, 42L);
        String b = stingPattern(half, 42L);
        assertEquals(a, b, "same seed, same rolls");
        long hits = a.chars().filter(c -> c == '1').count();
        assertTrue(hits > 60 && hits < 140, "chance 0.5 played " + hits + " of 200 entries");
    }

    private String stingPattern(CueSource src, long seed) {
        Recorder r = new Recorder();
        MixerPlanner p = newPlanner(r, seed);
        StringBuilder out = new StringBuilder();
        long t = 0;
        for (int i = 0; i < 200; i++) {
            int before = r.starts.size();
            p.update(t += 2, list(src), CTX);
            out.append(r.starts.size() > before ? '1' : '0');
            p.update(t += 2, list(), CTX);
            if (!r.starts.isEmpty()) {
                p.soundFinished(r.lastStart().soundId(), t);
            }
        }
        return out.toString();
    }

    @Test
    void whileInsideOneShotRollsOncePerEntry() {
        CueSource never = zone(1, Channel.SFX, cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0f), WHILE, "");
        for (int i = 0; i < 30; i++) {
            update(never);
        }
        assertEquals(0, startsOf(never), "a failed roll stays silent for the whole visit");
        CueSource half = zone(2, Channel.SFX, cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0.5f), WHILE, "");
        int visitsThatPlayed = 0;
        for (int visit = 0; visit < 100; visit++) {
            int before = startsOf(half);
            for (int i = 0; i < 5; i++) {
                update(half);
                if (startsOf(half) > before) {
                    planner.soundFinished(rec.lastStart().soundId(), tick);
                }
            }
            int played = startsOf(half) - before;
            assertTrue(played <= 1, "a one-shot plays at most once per visit, played " + played);
            visitsThatPlayed += played;
            update();
        }
        assertTrue(visitsThatPlayed > 30 && visitsThatPlayed < 70, "played on " + visitsThatPlayed + " of 100 visits");
    }

    @Test
    void loopAndLayeredIgnoreChance() {
        CueSource loop = zone(1, Channel.MUSIC, cue(PlaybackMode.LOOP, 1, 0, 0, 0f), WHILE, "");
        CueSource layered = zone(2, Channel.AMBIENT, cue(PlaybackMode.LAYERED, 2, 0, 0, 0f), WHILE, "");
        update(loop, layered);
        assertEquals(1, startsOf(loop));
        assertEquals(1, startsOf(layered));
    }

    @Test
    void shuffleSkipsFailedClipsAndKeepsItsChannel() {
        CueSource never = zone(1, Channel.MUSIC, cue(PlaybackMode.SHUFFLE_PLAYLIST, 3, 4, 4, 0f), WHILE, "");
        for (int i = 0; i < 50; i++) {
            update(never);
            planner.tick(tick + 1);
        }
        assertEquals(0, startsOf(never));
        assertTrue(planner.isActive(never.id()), "the playlist holds the channel through its skipped clips");
        update();
        assertFalse(planner.isActive(never.id()));
        CueSource half = zone(2, Channel.MUSIC, cue(PlaybackMode.SHUFFLE_PLAYLIST, 3, 4, 4, 0.5f), WHILE, "");
        for (int i = 0; i < 400; i++) {
            update(half);
            finishAll(); // each clip ends at once; a 4-tick gap follows, so a clip is due every second update
        }
        int played = startsOf(half);
        assertTrue(played > 60 && played < 140, played + " of about 200 due clips played at chance 0.5");
    }

    @Test
    void scatterRollsEveryVoice() {
        CueSource never = zone(1, Channel.SFX, cue(PlaybackMode.SCATTER, 2, 2, 2, 0f), WHILE, "");
        CueSource always = zone(2, Channel.SFX, cue(PlaybackMode.SCATTER, 2, 2, 2, 1f), WHILE, "");
        for (int i = 0; i < 40; i++) {
            update(never, always);
            planner.tick(tick + 1);
            for (Recorder.Start s : rec.starts) {
                planner.soundFinished(s.soundId(), tick + 1);
            }
        }
        assertEquals(0, startsOf(never));
        assertTrue(startsOf(always) >= 10, "chance 1 made " + startsOf(always) + " voices");
    }

    @Test
    void bindingEventsAreNotRolledByTheClient() {
        CueSource never = binding(1, cue(PlaybackMode.ONE_SHOT, 1, 0, 0, 0f), "");
        planner.fire(tick, never, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(1, startsOf(never), "the server already rolled this fire");
    }

    // ---- groups ----

    @Test
    void disabledGroupZoneDoesNotPlayAndFadesOutWhenSwitchedOff() {
        CueSource music = zone(1, Channel.MUSIC, cue(PlaybackMode.LOOP, 1, 0, 0, 1f), WHILE, "night_music");
        groups.setEnabled("night_music", false);
        update(music);
        assertEquals(0, startsOf(music));
        groups.setEnabled("night_music", true);
        update(music);
        assertEquals(1, startsOf(music));
        int sound = rec.lastStart().soundId();
        groups.setEnabled("other", false);
        update(music);
        assertTrue(rec.stops.isEmpty(), "another group does not matter");
        groups.setEnabled("night_music", false);
        update(music);
        assertEquals(1, rec.stops.size());
        assertEquals(sound, rec.stops.get(0).soundId());
        assertEquals(FadeEnvelope.msToTicks(500), rec.stops.get(0).fadeOutTicks(), "fades over its own fade-out");
        assertFalse(planner.isActive(music.id()));
        groups.setEnabled("night_music", true);
        update(music);
        assertEquals(2, startsOf(music), "plays again when the group is switched back on");
    }

    @Test
    void disabledGroupBindingIsDroppedAndAPlayingOneFadesOut() {
        CueSource boss = binding(1, cue(PlaybackMode.LOOP, 1, 0, 0, 1f), "boss");
        groups.setEnabled("boss", false);
        planner.fire(tick, boss, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(0, startsOf(boss));
        groups.setEnabled("boss", true);
        planner.fire(tick, boss, BindingTrigger.BLOCK_INTERACT, 0, 0, 0, -1, Float.NaN, Float.NaN);
        assertEquals(1, startsOf(boss));
        groups.setEnabled("boss", false);
        update();
        assertEquals(1, rec.stops.size(), "the playing loop fades out at the next update");
        assertFalse(planner.hasEvent(boss.id()));
    }

    @Test
    void ungroupedSourcesIgnoreGroups() {
        CueSource plain = zone(1, Channel.MUSIC, cue(PlaybackMode.LOOP, 1, 0, 0, 1f), WHILE, "");
        groups.setEnabled("everything", false);
        update(plain);
        assertEquals(1, startsOf(plain));
        assertEquals("", plain.group());
        assertEquals("everything", zone(2, Channel.MUSIC, plain.cue(), WHILE, "everything").group());
        assertEquals("boss", binding(3, plain.cue(), "boss").group());
    }

    /** Mandate: chancy zones entering and leaving while groups switch allocate nothing once warm. */
    @Test
    void chanceAndGroupsAllocateNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        MixerPlanner.Listener quiet = new MixerPlanner.Listener() {
            @Override
            public MixerPlanner.StartResult start(MixerPlanner.Playback p) {
                return MixerPlanner.StartResult.STARTED;
            }

            @Override
            public void stop(int soundId, int fadeOutTicks) {
                // nothing to record
            }
        };
        MixerPlanner p = newPlanner(quiet, 3L);
        PlaybackMode[] modes = {PlaybackMode.ONE_SHOT, PlaybackMode.SHUFFLE_PLAYLIST, PlaybackMode.SCATTER,
                PlaybackMode.LOOP, PlaybackMode.SEQUENCE};
        CueSource[] zones = new CueSource[20];
        for (int i = 0; i < zones.length; i++) {
            Channel channel = i < 4 ? Channel.MUSIC : (i < 8 ? Channel.AMBIENT : Channel.SFX);
            zones[i] = zone(i + 1, channel, cue(modes[i % modes.length], 3, 2, 6, 0.5f), WHILE | ENTER | EXIT,
                    i % 3 == 0 ? "g" + (i % 2) : "");
        }
        ObjectArrayList<CueSource> inside = new ObjectArrayList<>();
        long t = 0;
        for (int i = 0; i < 4000; i++) {
            t = churn(p, zones, inside, i, t);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 4000; i < 14000; i++) {
            t = churn(p, zones, inside, i, t);
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        System.out.println("AUDIO-PERF planner chance+groups: 10000 updates with 20 zones allocated " + allocated
                + " bytes");
        assertTrue(allocated < 4096, "allocated " + allocated + " bytes over 10000 updates");
    }

    private long churn(MixerPlanner p, CueSource[] zones, ObjectArrayList<CueSource> inside, int step, long t) {
        inside.clear();
        for (int z = 0; z < zones.length; z++) {
            if (!(z % 4 == 1 && (step / 30 + z) % 3 == 0)) {
                inside.add(zones[z]);
            }
        }
        if (step % 200 == 0) {
            groups.setEnabled("g0", (step / 200) % 2 == 0);
        }
        t += 2;
        p.update(t, inside, CTX);
        p.tick(t + 1);
        if (step % 7 == 0) {
            p.soundFinished(1 + (step % 60), t + 1);
        }
        return t;
    }
}
