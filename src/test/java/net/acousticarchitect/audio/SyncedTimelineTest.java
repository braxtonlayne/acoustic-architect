package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Synced playback: the shared-timeline offset math, and streams that seek to it sample-exactly. */
class SyncedTimelineTest {

    @Test
    void elapsedSecondsCountsTicksFromTheAnchor() {
        assertEquals(0.0, SyncedTimeline.elapsedSeconds(1000, 1000, 0f, 0.0));
        assertEquals(1.0, SyncedTimeline.elapsedSeconds(1020, 1000, 0f, 0.0), 1e-12);
        assertEquals(1.025, SyncedTimeline.elapsedSeconds(1020, 1000, 0.5f, 0.0), 1e-12);
        assertEquals(1.525, SyncedTimeline.elapsedSeconds(1020, 1000, 0.5f, 0.5), 1e-12);
    }

    @Test
    void clockBehindTheAnchorCountsAsZero() {
        assertEquals(0.0, SyncedTimeline.elapsedSeconds(900, 1000, 0f, 0.0));
        assertEquals(0.0, SyncedTimeline.elapsedSeconds(Long.MIN_VALUE, Long.MAX_VALUE, 1f, 0.0));
        assertEquals(0.0, SyncedTimeline.elapsedSeconds(0, 0, Float.NaN, Double.NaN));
        assertEquals(0.05, SyncedTimeline.elapsedSeconds(0, 0, 7f, Double.POSITIVE_INFINITY), 1e-12);
    }

    @Test
    void elapsedFramesFollowRateAndPitch() {
        assertEquals(44_100L, SyncedTimeline.elapsedFrames(1.0, 44_100, 1f));
        assertEquals(88_200L, SyncedTimeline.elapsedFrames(1.0, 44_100, 2f));
        assertEquals(11_025L, SyncedTimeline.elapsedFrames(0.5, 44_100, 0.5f));
        assertEquals(22_050L, SyncedTimeline.elapsedFrames(1.0, 22_050, Float.NaN)); // a bad pitch counts as 1
        assertEquals(0L, SyncedTimeline.elapsedFrames(-3.0, 44_100, 1f));
        assertEquals(0L, SyncedTimeline.elapsedFrames(Double.NaN, 44_100, 1f));
        assertEquals(0L, SyncedTimeline.elapsedFrames(1.0, 0, 1f));
    }

    @Test
    void hugeElapsedTimesAreClampedAndStillWrap() {
        long years = SyncedTimeline.elapsedFrames(1e12, 48_000, 2f);
        assertEquals(SyncedTimeline.MAX_ELAPSED_FRAMES, years);
        long ticks = Long.MAX_VALUE;
        double seconds = SyncedTimeline.elapsedSeconds(ticks, 0, 0f, 0.0);
        assertTrue(seconds > 0.0);
        long frames = SyncedTimeline.elapsedFrames(seconds, 48_000, 1f);
        assertEquals(SyncedTimeline.MAX_ELAPSED_FRAMES, frames);
        long pos = SyncedTimeline.positionFrame(frames, 100, 50_000, 1_000, true);
        assertTrue(pos >= 1_000 && pos < 50_000, "pos " + pos);
        assertEquals(1_000 + (frames - 49_900) % 49_000, pos);
        assertEquals(7L, SyncedTimeline.positionFrame(Long.MAX_VALUE, 0, 10, 0, true)); // (MAX - 10) % 10 = 7
    }

    @Test
    void introThenLoopRegionWraps() {
        // clip [100, 1100), loop region [600, 1100): 1000 frames of intro, then 500-frame loops
        assertEquals(100, SyncedTimeline.positionFrame(0, 100, 1100, 600, true));
        assertEquals(1099, SyncedTimeline.positionFrame(999, 100, 1100, 600, true));
        assertEquals(600, SyncedTimeline.positionFrame(1000, 100, 1100, 600, true));
        assertEquals(1099, SyncedTimeline.positionFrame(1499, 100, 1100, 600, true));
        assertEquals(600, SyncedTimeline.positionFrame(1500, 100, 1100, 600, true));
        assertEquals(850, SyncedTimeline.positionFrame(1000 + 7 * 500 + 250, 100, 1100, 600, true));
        assertFalse(SyncedTimeline.inLoopRegion(999, 100, 1100));
        assertTrue(SyncedTimeline.inLoopRegion(1000, 100, 1100));
    }

    @Test
    void wholeClipLoopsWhenTheLoopStartIsOutsideTheClip() {
        assertEquals(100 + 37, SyncedTimeline.positionFrame(1000 * 4 + 37, 100, 1100, -1, true));
        assertEquals(100 + 37, SyncedTimeline.positionFrame(1000 * 4 + 37, 100, 1100, 5000, true));
        // a loop start before the clip start (the Studio's seam audition) loops from there
        assertEquals(50, SyncedTimeline.positionFrame(1000, 100, 1100, 50, true));
        assertEquals(50 + 10, SyncedTimeline.positionFrame(1000 + 1050 + 10, 100, 1100, 50, true));
    }

    @Test
    void nonLoopingClipEndsOnTheTimeline() {
        assertEquals(600, SyncedTimeline.positionFrame(500, 100, 1100, 600, false));
        assertEquals(SyncedTimeline.PAST_END, SyncedTimeline.positionFrame(1000, 100, 1100, 600, false));
        assertEquals(SyncedTimeline.PAST_END, SyncedTimeline.positionFrame(Long.MAX_VALUE, 100, 1100, 600, false));
    }

    @Test
    void negativeAndDegenerateInputs() {
        assertEquals(100, SyncedTimeline.positionFrame(-50, 100, 1100, 600, true));
        assertEquals(100, SyncedTimeline.positionFrame(Long.MIN_VALUE, 100, 1100, 600, false));
        assertEquals(100, SyncedTimeline.positionFrame(12345, 100, 100, 0, true)); // empty clip stays at its start
        assertEquals(100, SyncedTimeline.positionFrame(12345, 100, 50, 0, true));
        assertEquals(5, SyncedTimeline.positionFrame(5, -40, 10, 0, true)); // a negative start counts as 0
    }

    /** A stream that seeks into its timeline produces exactly the frames an unsynced stream plays at that moment. */
    @ParameterizedTest
    @ValueSource(strings = {TestAudio.STEREO_OGG, TestAudio.SWEEP_OGG})
    void seekedStreamMatchesTheContinuousOne(String fixture) throws Exception {
        PcmClip ref = TestAudio.reference(fixture);
        long total = ref.frames();
        long[][] ranges = {{0, -1, 0}, {1234, 40001, 5555}, {12345, -1, 20001}, {1001, 1500, 1200}};
        for (long[] r : ranges) {
            ClipSpec spec = new ClipSpec(r[0], r[1], r[2], true, false, 1f, 0);
            long end = spec.resolvedEnd(total);
            long intro = end - r[0];
            long loopLen = end - spec.effectiveLoopStart();
            long[] offsets = {0, 1, intro - 1, intro, intro + loopLen * 3 + 17, 1_000_003};
            for (long offset : offsets) {
                long n = 4096;
                float[] all = TestAudio.expected(ref, spec, offset + n, false);
                float[] want = Arrays.copyOfRange(all, (int) (offset * ref.channels()), all.length);
                try (ClippedVorbisStream s = ClippedVorbisStream.open(TestAudio.direct(fixture), true, spec)) {
                    assertTrue(s.seekTimeline(offset));
                    float[] got = TestAudio.drain(s, 1024, n);
                    assertEquals(0.0, TestAudio.maxAbsDiff(want, got), 1e-6,
                            fixture + " " + Arrays.toString(r) + " offset " + offset);
                }
                try (ClippedPcmStream s = ClippedPcmStream.of(ref, spec)) {
                    assertTrue(s.seekTimeline(offset));
                    assertEquals(0.0, TestAudio.maxAbsDiff(want, TestAudio.drain(s, 1000, n)), 0.0);
                }
            }
        }
    }

    @Test
    void nonLoopingStreamPastItsEndStaysAtTheStart() throws Exception {
        PcmClip ref = TestAudio.reference(TestAudio.SWEEP_OGG);
        ClipSpec spec = new ClipSpec(100, 5100, 100, false, false, 1f, 0);
        try (ClippedPcmStream s = ClippedPcmStream.of(ref, spec)) {
            assertFalse(s.seekTimeline(5000));
            assertEquals(100, s.positionFrame());
            assertTrue(s.seekTimeline(4000));
            assertEquals(4100, s.positionFrame());
        }
    }
}
