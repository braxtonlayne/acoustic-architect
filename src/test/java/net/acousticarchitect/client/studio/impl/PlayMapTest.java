package net.acousticarchitect.client.studio.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PlayMapTest {
    @Test
    void positionAdvancesThroughTheIntro() {
        assertEquals(1000, PlayMap.position(1000, 5000, 2000, true, 0));
        assertEquals(1500, PlayMap.position(1000, 5000, 2000, true, 500));
        assertEquals(4999, PlayMap.position(1000, 5000, 2000, true, 3999));
    }

    @Test
    void loopingWrapsToTheLoopPoint() {
        // intro 1000..5000 is 4000 frames, then the 3000-frame body 2000..5000 repeats
        assertEquals(2000, PlayMap.position(1000, 5000, 2000, true, 4000));
        assertEquals(2500, PlayMap.position(1000, 5000, 2000, true, 4500));
        assertEquals(2000, PlayMap.position(1000, 5000, 2000, true, 7000));
        assertEquals(2001, PlayMap.position(1000, 5000, 2000, true, 7001));
        assertEquals(4999, PlayMap.position(1000, 5000, 2000, true, 6999));
        assertEquals(2000 + (4000 + 3000L * 1000 + 17 - 4000) % 3000, PlayMap.position(1000, 5000, 2000, true, 4000 + 3000L * 1000 + 17));
    }

    @Test
    void oneShotStaysAtEnd() {
        assertEquals(5000, PlayMap.position(1000, 5000, 1000, false, 4000));
        assertEquals(5000, PlayMap.position(1000, 5000, 1000, false, 90_000));
    }

    @Test
    void loopStartingAtTheClipStartWrapsToStart() {
        assertEquals(0, PlayMap.position(0, 100, 0, true, 100));
        assertEquals(30, PlayMap.position(0, 100, 0, true, 230));
    }

    @Test
    void playedFramesSubtractTheQueuedAudio() {
        assertEquals(0, PlayMap.playedFrames(0, 2));
        assertEquals(0, PlayMap.playedFrames(PlayMap.QUEUED_BYTES, 2));
        assertEquals(100, PlayMap.playedFrames(PlayMap.QUEUED_BYTES + 400, 2));
        assertEquals(200, PlayMap.playedFrames(PlayMap.QUEUED_BYTES + 400, 1));
    }

    @Test
    void seamDelayIsQueuedTimeMinusStartLatency() {
        long queuedMs = PlayMap.QUEUED_BYTES * 1000L / (44_100L * 2 * 2);
        assertEquals(queuedMs - PlayMap.START_LATENCY_MS, PlayMap.seamDelayMillis(44_100, 2));
        // a very fast stream drains the queue quicker than the engine starts a new one: no delay
        assertEquals(0, PlayMap.seamDelayMillis(1_000_000, 2));
    }
}
