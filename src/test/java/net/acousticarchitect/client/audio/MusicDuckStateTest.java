package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MusicDuckStateTest {
    @Test
    void rampsToSilenceOverFortyTicksThenAsksForAStop() {
        MusicDuckState d = new MusicDuckState();
        d.tick(false);
        assertEquals(1f, d.gain());
        assertFalse(d.blocksNewMusic());
        assertFalse(d.gainChanged());
        float prev = 1f;
        for (int i = 1; i <= MusicDuckState.RAMP_TICKS; i++) {
            d.tick(true);
            assertTrue(d.gainChanged());
            assertTrue(d.blocksNewMusic());
            assertTrue(d.gain() < prev, "strictly monotonic down at tick " + i);
            assertEquals(i < MusicDuckState.RAMP_TICKS, !d.shouldStopVanilla(), "stop only when the ramp is complete");
            prev = d.gain();
        }
        assertEquals(0f, d.gain(), 1e-6f);
        assertTrue(d.shouldStopVanilla());
        d.tick(true);
        assertFalse(d.gainChanged(), "fully ducked: nothing left to change");
        assertTrue(d.shouldStopVanilla());
    }

    @Test
    void midRampGainIsLinear() {
        MusicDuckState d = new MusicDuckState();
        for (int i = 0; i < 10; i++) {
            d.tick(true);
        }
        assertEquals(0.75f, d.gain(), 1e-6f);
        for (int i = 0; i < 10; i++) {
            d.tick(true);
        }
        assertEquals(0.5f, d.gain(), 1e-6f);
    }

    @Test
    void blocksNewMusicUntilTheZonesHaveFadedOutThenRampsBackUp() {
        MusicDuckState d = new MusicDuckState();
        for (int i = 0; i < 60; i++) {
            d.tick(true);
        }
        // the zone music is fading out: still suppressing, so still blocked
        d.tick(true);
        assertTrue(d.blocksNewMusic());
        // all suppressing zones are gone
        d.tick(false);
        assertFalse(d.blocksNewMusic());
        assertFalse(d.shouldStopVanilla());
        assertTrue(d.isDucking());
        float prev = d.gain();
        for (int i = 1; i < MusicDuckState.RAMP_TICKS; i++) {
            d.tick(false);
            assertTrue(d.gain() > prev, "monotonic up");
            prev = d.gain();
        }
        assertEquals(1f, d.gain(), 1e-6f);
        assertFalse(d.isDucking());
        assertTrue(d.gainChanged(), "the last step to full volume is reported");
        d.tick(false);
        assertFalse(d.gainChanged());
    }

    @Test
    void aShortSuppressionNeverStopsTheTrackAndRecovers() {
        MusicDuckState d = new MusicDuckState();
        for (int i = 0; i < 12; i++) {
            d.tick(true);
            assertFalse(d.shouldStopVanilla());
        }
        for (int i = 0; i < 12; i++) {
            d.tick(false);
        }
        assertEquals(1f, d.gain(), 1e-6f);
    }
}
