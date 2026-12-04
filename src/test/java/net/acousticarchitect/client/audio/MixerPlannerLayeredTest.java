package net.acousticarchitect.client.audio;

import static net.acousticarchitect.client.audio.PlannerFixtures.CTX;
import static net.acousticarchitect.client.audio.PlannerFixtures.list;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.client.audio.PlannerFixtures.Recorder;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.zone.Channel;
import org.junit.jupiter.api.Test;

/** A LAYERED zone is planned like a LOOP zone: one looping playback that fades in, crossfades and fades out. */
class MixerPlannerLayeredTest {
    private static final int WHILE = 4;

    @Test
    void layeredZoneLoopsAsOnePlaybackAndCrossfadesLikeAnyZone() {
        Recorder rec = new Recorder();
        MixerPlanner planner = new MixerPlanner(rec, new Mutes(), 3L);
        CueSource layered = PlannerFixtures.zone(1, Channel.MUSIC, 40, PlaybackMode.LAYERED, WHILE, 1000, 2000);
        CueSource boss = PlannerFixtures.zone(2, Channel.MUSIC, 90, PlaybackMode.LOOP, WHILE, 0, 0);
        long tick = 2;
        planner.update(tick, list(layered), CTX);
        assertEquals(1, rec.starts.size(), "all stems are one playback");
        Recorder.Start s = rec.lastStart();
        assertTrue(s.loop());
        assertEquals(0, s.clip());
        assertEquals(20, s.fadeInTicks());
        int stems = s.soundId();

        rec.clear();
        planner.update(tick += 2, list(boss, layered), CTX);
        assertEquals(1, rec.stops.size());
        assertEquals(stems, rec.stops.get(0).soundId(), "all stems fade out together");
        assertEquals(40, rec.stops.get(0).fadeOutTicks());

        rec.clear();
        planner.update(tick += 2, list(layered), CTX);
        assertEquals(1, rec.starts.size(), "resumes when it is the best again");
        assertTrue(rec.lastStart().loop());

        // a loop only ends abnormally: it is retried after the back-off, like LOOP
        int again = rec.lastStart().soundId();
        rec.clear();
        planner.soundFinished(again, tick);
        planner.update(tick += 2, list(layered), CTX);
        assertTrue(rec.starts.isEmpty());
        tick += MixerPlanner.FAILED_RETRY_TICKS;
        planner.update(tick, list(layered), CTX);
        assertEquals(1, rec.starts.size());
    }
}
