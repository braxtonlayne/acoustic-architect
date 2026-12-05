package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.cue.Tempo;
import org.junit.jupiter.api.Test;

/** Tempo-quantized stem changes: held for the beat or bar line, cancelled by a flip back, unchanged with tempo off. */
class LayerFaderQuantizeTest {
    private static final int RATE = 48000;
    /** 120 bpm, 4 beats: a beat is 24000 frames, a bar 96000. */
    private static final Tempo BAR = new Tempo(120f, 4, Tempo.Quantize.BAR);
    private static final Tempo BEAT = new Tempo(120f, 4, Tempo.Quantize.BEAT);

    @Test
    void tempoOffChangesAtOnceLikeToday() {
        LayerFader f = new LayerFader();
        f.request(false, Tempo.OFF, 12345L, RATE);
        assertFalse(f.targetOn());
        assertFalse(f.hasPending());
        f.tick();
        assertTrue(f.gain() < 1f, "the fade began on the very next tick");
        f.request(true, Tempo.OFF, 99L, RATE);
        assertTrue(f.targetOn());
        assertFalse(f.hasPending());
    }

    @Test
    void fadeWaitsForTheNextBarLine() {
        LayerFader f = new LayerFader();
        f.request(false, BAR, 100_000L, RATE); // bar lines at 96000, 192000
        assertTrue(f.hasPending());
        assertEquals(192_000L, f.pendingFrame());
        assertTrue(f.targetOn(), "nothing moves yet");
        for (long frame = 100_000L; frame < 192_000L; frame += 2400L) {
            assertFalse(f.poll(frame));
            f.tick();
            assertEquals(1f, f.gain(), 0f, "full level until the bar line");
        }
        assertTrue(f.poll(192_000L), "the fade starts exactly on the line");
        assertFalse(f.hasPending());
        assertFalse(f.targetOn());
        f.tick();
        assertTrue(f.gain() < 1f);
    }

    @Test
    void beatQuantizeUsesTheBeatLine() {
        LayerFader f = new LayerFader();
        f.snap(false);
        f.request(true, BEAT, 30_000L, RATE);
        assertEquals(48_000L, f.pendingFrame());
        assertFalse(f.poll(47_999L));
        assertTrue(f.poll(48_000L));
        assertTrue(f.targetOn());
    }

    @Test
    void aFrameExactlyOnALineStartsAtOnce() {
        LayerFader f = new LayerFader();
        f.request(false, BAR, 96_000L, RATE);
        assertEquals(96_000L, f.pendingFrame());
        assertTrue(f.poll(96_000L));
    }

    @Test
    void flippingBackBeforeTheLineCancelsTheChange() {
        LayerFader f = new LayerFader();
        f.request(false, BAR, 10_000L, RATE);
        assertTrue(f.hasPending());
        f.request(true, BAR, 20_000L, RATE); // the rule went back: the stem never left
        assertFalse(f.hasPending());
        assertFalse(f.poll(500_000L));
        assertTrue(f.targetOn());
        assertEquals(1f, f.gain(), 0f);
    }

    @Test
    void repeatedRequestsKeepTheLineAndALaterOppositeRequestRetimes() {
        LayerFader f = new LayerFader();
        f.request(false, BAR, 10_000L, RATE);
        long line = f.pendingFrame();
        f.request(false, BAR, 80_000L, RATE);
        assertEquals(line, f.pendingFrame(), "the same wish does not move the line");
        // after the change has happened, flipping again waits for the next line from the playhead
        assertTrue(f.poll(line));
        f.request(true, BAR, line + 5000L, RATE);
        assertEquals(line + 96_000L, f.pendingFrame());
    }

    @Test
    void aFadeInProgressTurnsAroundOnlyAtTheLine() {
        LayerFader f = new LayerFader();
        f.request(false, BEAT, 1000L, RATE);
        assertTrue(f.poll(24_000L));
        for (int i = 0; i < 10; i++) {
            f.tick();
        }
        float mid = f.gain();
        assertTrue(mid < 1f && mid > 0f);
        f.request(true, BEAT, 30_000L, RATE);
        f.tick();
        assertEquals(mid - 1f / LayerState.FADE_TICKS, f.gain(), 1e-6f, "still fading out until the beat");
        assertTrue(f.poll(48_000L));
        f.tick();
        assertEquals(mid, f.gain(), 1e-6f, "turned around on the line without a jump");
    }

    @Test
    void snapAndSetTargetDropAHeldChange() {
        LayerFader f = new LayerFader();
        f.request(false, BAR, 10_000L, RATE);
        f.snap(true);
        assertFalse(f.hasPending());
        f.request(false, BAR, 10_000L, RATE);
        f.setTarget(false);
        assertFalse(f.hasPending());
    }
}
