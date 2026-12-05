package net.acousticarchitect.server.disc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class DiscBurnRulesTest {
    @Test
    void allowedWhenEverythingIsInPlace() {
        assertNull(DiscBurnRules.check(true, true, true, 44_100L, 44_100));
    }

    @Test
    void needsABlankDiscFirst() {
        assertEquals(DiscBurnRules.Denial.NO_BLANK_DISC, DiscBurnRules.check(false, true, true, 44_100L, 44_100));
        assertEquals(DiscBurnRules.Denial.NO_BLANK_DISC, DiscBurnRules.check(false, false, false, 0L, 0));
    }

    @Test
    void followsTheCustomAudioRulesOfCues() {
        assertEquals(DiscBurnRules.Denial.AUDIO_DISABLED, DiscBurnRules.check(true, false, true, 44_100L, 44_100));
        assertEquals(DiscBurnRules.Denial.AUDIO_DISABLED, DiscBurnRules.check(true, false, false, 44_100L, 44_100));
        assertEquals(DiscBurnRules.Denial.AUDIO_MISSING, DiscBurnRules.check(true, true, false, 44_100L, 44_100));
    }

    @Test
    void anEmptyTrackIsRefused() {
        assertEquals(DiscBurnRules.Denial.EMPTY_AUDIO, DiscBurnRules.check(true, true, true, 0L, 44_100));
        assertEquals(DiscBurnRules.Denial.EMPTY_AUDIO, DiscBurnRules.check(true, true, true, 100L, 0));
    }

    @Test
    void denialsShareTheKeysOfCueEdits() {
        assertEquals(net.acousticarchitect.server.ZoneRules.Denial.CUSTOM_AUDIO_DISABLED.key(),
                DiscBurnRules.Denial.AUDIO_DISABLED.key());
        assertEquals(net.acousticarchitect.server.ZoneRules.Denial.CUSTOM_AUDIO_MISSING.key(),
                DiscBurnRules.Denial.AUDIO_MISSING.key());
    }
}
