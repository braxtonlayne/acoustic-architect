package net.acousticarchitect.client.studio.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

class HeardClockTest {
    private static final int STEREO = 4;
    /** One second of 44.1 kHz stereo: the size of the buffers the sound engine queues. */
    private static final long SECOND = 44_100L * STEREO;

    @Test
    void heardIsWhatWasStreamedLessWhatIsStillQueuedPlusTheOffsetIntoTheQueue() {
        // 4 one-second buffers queued, none played yet
        assertEquals(0, HeardClock.heardFrames(4 * SECOND, 4 * SECOND, STEREO, 0, false, 0));
        // 250 ms into the first of them
        assertEquals(11_025, HeardClock.heardFrames(4 * SECOND, 4 * SECOND, STEREO, 11_025, false, 0));
        // 7 s streamed, 4 queued of which 1.5 s have played: 3 s were unqueued before, so 4.5 s heard
        assertEquals(44_100 * 4 + 22_050, HeardClock.heardFrames(7 * SECOND, 4 * SECOND, STEREO, 66_150, false, 0));
    }

    @Test
    void aShortLastBufferIsCountedAtItsRealSize() {
        // 2 full buffers + a 100-frame tail still queued, 5 s were unqueued before them
        long queued = 2 * SECOND + 100 * STEREO;
        long streamed = 5 * SECOND + queued;
        assertEquals(5 * 44_100 + 88_250, HeardClock.heardFrames(streamed, queued, STEREO, 88_250, false, 0));
    }

    @Test
    void monoFramesAreTwoBytes() {
        assertEquals(1_000, HeardClock.heardFrames(96_000, 96_000, 2, 1_000, false, 0));
    }

    @Test
    void outputLatencyIsSubtractedButNeverBelowZero() {
        assertEquals(11_025 - 882, HeardClock.heardFrames(4 * SECOND, 4 * SECOND, STEREO, 11_025, false, 882));
        assertEquals(0, HeardClock.heardFrames(4 * SECOND, 4 * SECOND, STEREO, 100, false, 882));
        assertEquals(100, HeardClock.heardFrames(4 * SECOND, 4 * SECOND, STEREO, 100, false, -5));
    }

    @Test
    void aStoppedSourceHasPlayedEverythingItWasGiven() {
        // OpenAL reports offset 0 for a stopped source; all queued buffers count as played
        assertEquals(3 * 44_100, HeardClock.heardFrames(3 * SECOND, 2 * SECOND, STEREO, 0, true, 0));
    }

    @Test
    void numbersThatDoNotFitAreUnknown() {
        assertEquals(HeardClock.UNKNOWN, HeardClock.heardFrames(4 * SECOND, -1, STEREO, 0, false, 0));
        assertEquals(HeardClock.UNKNOWN, HeardClock.heardFrames(SECOND, 2 * SECOND, STEREO, 0, false, 0));
        assertEquals(HeardClock.UNKNOWN, HeardClock.heardFrames(4 * SECOND, SECOND, STEREO, 44_101, false, 0));
        assertEquals(HeardClock.UNKNOWN, HeardClock.heardFrames(4 * SECOND, SECOND, STEREO, -1, false, 0));
        assertEquals(HeardClock.UNKNOWN, HeardClock.heardFrames(4 * SECOND, SECOND, 0, 0, false, 0));
    }

    @Test
    void latencyConvertsToFramesAndIsClamped() {
        assertEquals(882, HeardClock.latencyFrames(20_000_000L, 44_100f));
        assertEquals(0, HeardClock.latencyFrames(-1L, 44_100f));
        assertEquals(24_000, HeardClock.latencyFrames(Long.MAX_VALUE, 48_000f));
    }

    @Test
    void carryAdvancesByTheClockUpToTheStreamedLimit() {
        assertEquals(1_000 + 441, HeardClock.carry(1_000, 10_000_000L, 44_100f, 1_000_000));
        assertEquals(1_000, HeardClock.carry(1_000, -5L, 44_100f, 1_000_000));
        assertEquals(1_200, HeardClock.carry(1_000, 10_000_000L, 44_100f, 1_200));
        // a stalled sound thread: at most MAX_CARRY_NANOS is added
        assertEquals(1_000 + 11_025, HeardClock.carry(1_000, 60_000_000_000L, 44_100f, 1_000_000));
        // a limit behind the measurement never pulls it back
        assertEquals(1_000, HeardClock.carry(1_000, 10_000_000L, 44_100f, 10));
    }

    @Test
    void readIsUnknownBeforeTheFirstMeasurement() {
        assertEquals(HeardClock.UNKNOWN, new HeardClock().read(123L, 1_000));
    }

    @Test
    void readCarriesAPlayingMeasurementForwardAndHoldsAPausedOne() {
        HeardClock clock = new HeardClock();
        clock.publish(44_100, 1_000_000_000L, true, 44_100f);
        assertEquals(44_100, clock.read(1_000_000_000L, 500_000));
        assertEquals(44_100 + 4_410, clock.read(1_100_000_000L, 500_000));
        clock.publish(50_000, 1_200_000_000L, false, 44_100f);
        assertEquals(50_000, clock.read(1_300_000_000L, 500_000));
        assertEquals(50_000, clock.read(9_000_000_000L, 500_000));
    }

    @Test
    void readNeverRunsBackwardsWhenAMeasurementLandsBehindTheCarriedValue() {
        HeardClock clock = new HeardClock();
        clock.publish(10_000, 0L, true, 48_000f);
        assertEquals(10_000 + 2_400, clock.read(50_000_000L, 1_000_000));
        // the next measurement says slightly less than what was shown: hold, then move on once it catches up
        clock.publish(12_300, 50_000_000L, true, 48_000f);
        assertEquals(12_400, clock.read(51_000_000L, 1_000_000));
        assertEquals(12_300 + 480, clock.read(60_000_000L, 1_000_000));
    }

    @Test
    void anUnknownMeasurementMakesReadersFallBack() {
        HeardClock clock = new HeardClock();
        clock.publish(10_000, 0L, true, 48_000f);
        assertEquals(10_000, clock.read(0L, 1_000_000));
        clock.publish(HeardClock.UNKNOWN, 0L, false, 0f);
        assertEquals(HeardClock.UNKNOWN, clock.read(1L, 1_000_000));
    }

    @Test
    void aSteadyPlayheadTracksRealTimeWithinOneMeasurementOfError() {
        // a measurement every 50 ms; every read in between must land on the true position
        HeardClock clock = new HeardClock();
        float rate = 44_100f;
        for (long ms = 0; ms <= 3_000; ms++) {
            long now = ms * 1_000_000L;
            if (ms % 50 == 0) {
                clock.publish((long) (ms * 44.1), now, true, rate);
            }
            long truth = (long) (ms * 44.1);
            long shown = clock.read(now, Long.MAX_VALUE);
            assertTrue(Math.abs(shown - truth) <= 2, "at " + ms + " ms shown " + shown + " but heard " + truth);
        }
    }

    /** Mandate: the per-frame playhead read (and the sound thread's publish) allocate nothing. */
    @Test
    void readingAndPublishingAllocateNothing() {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assertTrue(bean.isThreadAllocatedMemorySupported());
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().getId();
        HeardClock clock = new HeardClock();
        long sink = 0;
        for (int i = 0; i < 20_000; i++) {
            sink += step(clock, i);
        }
        long before = bean.getThreadAllocatedBytes(tid);
        for (int i = 20_000; i < 220_000; i++) {
            sink += step(clock, i);
        }
        long allocated = bean.getThreadAllocatedBytes(tid) - before;
        assertTrue(allocated < 1024, "allocated " + allocated + " bytes over 200000 playhead reads");
        assertTrue(sink > 0);
    }

    private static long step(HeardClock clock, int i) {
        long now = i * 4_000_000L;
        if (i % 12 == 0) {
            long queued = 4 * SECOND;
            long streamed = queued + (i / 250) * SECOND;
            long heard = HeardClock.heardFrames(streamed, queued, STEREO, (i % 250) * 176L, false,
                    HeardClock.latencyFrames(20_000_000L, 44_100f));
            clock.publish(heard, now, true, 44_100f);
        }
        long frame = clock.read(now, Long.MAX_VALUE);
        return PlayMap.position(0, 400_000, 100_000, true, frame);
    }
}
