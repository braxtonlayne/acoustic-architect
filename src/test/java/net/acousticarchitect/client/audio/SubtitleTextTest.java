package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SubtitleTextTest {
    @Test
    void displayNameWins() {
        assertEquals("Door creak", SubtitleText.choose("  Door creak ", "cue"));
    }

    @Test
    void fallsBackToCueName() {
        assertEquals("cue", SubtitleText.choose("   ", "cue"));
        assertEquals("cue", SubtitleText.choose(null, "cue"));
    }

    @Test
    void blankBothGivesNull() {
        assertNull(SubtitleText.choose("", " "));
        assertNull(SubtitleText.choose(null, null));
    }

    @Test
    void longNamesAreCut() {
        String s = SubtitleText.choose("x".repeat(100), "c");
        assertEquals(SubtitleText.MAX_LENGTH, s.length());
    }

    @Test
    void percentSignsSurvive() {
        assertEquals("100% wet", SubtitleText.choose("100% wet", ""));
    }

    @Test
    void vanillaCueFollowsOnlyTheGameOption() {
        assertTrue(SubtitleText.enabled(true, false, false));
        assertFalse(SubtitleText.enabled(false, false, false));
        assertFalse(SubtitleText.enabled(false, false, true));
    }

    @Test
    void customCueNeedsBothOptions() {
        assertTrue(SubtitleText.enabled(true, true, true));
        assertFalse(SubtitleText.enabled(true, true, false));
        assertFalse(SubtitleText.enabled(false, true, true));
        assertFalse(SubtitleText.enabled(false, true, false));
    }
}
