package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import org.junit.jupiter.api.Test;

class PlaybackLabelTest {
    @Test
    void scatterAndSequenceVoicesDescribeThemselves() {
        SoundCueProfile seq = ScatterSequenceFixtures.cue(PlaybackMode.SEQUENCE, new int[] {0, 5, 5}, 0, 0, 0, 8f);
        assertEquals("cue (1/3)", PlaybackLabel.describe(seq, seq.clips().get(0)));
        assertEquals("cue (3/3)", PlaybackLabel.describe(seq, seq.clips().get(2)));
        SoundCueProfile scatter = ScatterSequenceFixtures.cue(PlaybackMode.SCATTER, new int[] {0, 0}, 5, 9, 0, 8f);
        assertEquals("cue (scatter)", PlaybackLabel.describe(scatter, scatter.clips().get(1)));
        SoundCueProfile loop = ScatterSequenceFixtures.cue(PlaybackMode.LOOP, new int[] {0}, 0, 0, 0, 8f);
        assertEquals("cue", PlaybackLabel.describe(loop, loop.clips().get(0)));
    }
}
