package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.zone.Channel;
import net.minecraft.sounds.SoundSource;
import org.junit.jupiter.api.Test;

class PlaybackMathTest {
    @Test
    void fadeInRampsLinearlyThenHolds() {
        FadeEnvelope e = new FadeEnvelope();
        e.start(10);
        assertEquals(0f, e.gain());
        float prev = -1f;
        for (int i = 0; i < 10; i++) {
            assertTrue(e.gain() > prev);
            prev = e.gain();
            e.tick();
        }
        assertEquals(1f, e.gain());
        e.tick();
        assertEquals(1f, e.gain());
        assertFalse(e.isFadingOut());
        e.start(0);
        assertEquals(1f, e.gain(), "no fade-in means full gain at once");
    }

    @Test
    void fadeOutStartsFromTheCurrentGainAndFinishes() {
        FadeEnvelope e = new FadeEnvelope();
        e.start(10);
        for (int i = 0; i < 5; i++) {
            e.tick();
        }
        assertEquals(0.5f, e.gain(), 1e-6f);
        e.beginFadeOut(20);
        assertEquals(0.5f, e.gain(), 1e-6f, "no jump when fading out mid fade-in");
        float prev = e.gain();
        for (int i = 0; i < 20; i++) {
            assertFalse(e.isFinished());
            e.tick();
            assertTrue(e.gain() <= prev);
            prev = e.gain();
        }
        assertTrue(e.isFinished());
        assertEquals(0f, e.gain());
        e.beginFadeOut(5); // ignored
        assertEquals(0f, e.gain());
    }

    @Test
    void zeroLengthFadeOutIsImmediate() {
        FadeEnvelope e = new FadeEnvelope();
        e.start(0);
        e.beginFadeOut(0);
        assertTrue(e.isFinished());
        assertEquals(0f, e.gain());
    }

    @Test
    void millisecondsRoundUpToTicks() {
        assertEquals(0, FadeEnvelope.msToTicks(0));
        assertEquals(1, FadeEnvelope.msToTicks(1));
        assertEquals(1, FadeEnvelope.msToTicks(50));
        assertEquals(2, FadeEnvelope.msToTicks(51));
        assertEquals(300, FadeEnvelope.msToTicks(15000));
    }

    @Test
    void analogPowerMapsLinearlyOntoPitchAndVolume() {
        assertEquals(0.5f, AnalogMap.pitch(1), 1e-6f);
        assertEquals(2.0f, AnalogMap.pitch(15), 1e-6f);
        assertEquals(0.5f + 1.5f * 7f / 14f, AnalogMap.pitch(8), 1e-6f);
        assertEquals(0f, AnalogMap.volume(1, 1.6f), 1e-6f);
        assertEquals(1.6f, AnalogMap.volume(15, 1.6f), 1e-6f);
        assertEquals(0.8f, AnalogMap.volume(8, 1.6f), 1e-6f);
        float prev = -1f;
        for (int p = 1; p <= 15; p++) {
            assertTrue(AnalogMap.pitch(p) > prev);
            prev = AnalogMap.pitch(p);
        }
        assertEquals(AnalogMap.pitch(1), AnalogMap.pitch(-4), "out of range is clamped");
        assertEquals(AnalogMap.pitch(15), AnalogMap.pitch(99));
    }

    @Test
    void jitterStaysInsideTheEngineRanges() {
        assertEquals(1.0f, Jitter.pitch(1f, 0.25f, 0.5f), 1e-6f);
        assertEquals(0.75f, Jitter.pitch(1f, 0.25f, 0f), 1e-6f);
        assertEquals(1.25f, Jitter.pitch(1f, 0.25f, 0.9999999f), 1e-3f);
        assertEquals(0.5f, Jitter.pitch(0.5f, 0.25f, 0f), "clamped to 0.5");
        assertEquals(2.0f, Jitter.pitch(2f, 0.25f, 0.999f), "clamped to 2.0");
        assertEquals(2.0f, Jitter.volume(2f, 0.25f, 0.99f), "clamped to 2.0");
        assertEquals(0.75f, Jitter.volume(1f, 0.25f, 0f), 1e-6f);
        assertEquals(1f, Jitter.volume(1f, 0f, 0.3f), 1e-6f);
    }

    @Test
    void sfxCuesUseTheRightVolumeSlider() {
        assertEquals(SoundSource.MUSIC, SoundCategories.forCue(Channel.MUSIC, null));
        assertEquals(SoundSource.AMBIENT, SoundCategories.forCue(Channel.AMBIENT, BindingTrigger.ENTITY_AGGRO));
        assertEquals(SoundSource.BLOCKS, SoundCategories.forCue(Channel.SFX, null));
        assertEquals(SoundSource.BLOCKS, SoundCategories.forCue(Channel.SFX, BindingTrigger.REDSTONE_RISING));
        assertEquals(SoundSource.HOSTILE, SoundCategories.forCue(Channel.SFX, BindingTrigger.ENTITY_AGGRO));
        assertEquals(SoundSource.HOSTILE, SoundCategories.forCue(Channel.SFX, BindingTrigger.ENTITY_PROXIMITY));
        assertEquals(SoundSource.NEUTRAL, SoundCategories.forCue(Channel.SFX, BindingTrigger.ENTITY_DEATH));
    }
}
