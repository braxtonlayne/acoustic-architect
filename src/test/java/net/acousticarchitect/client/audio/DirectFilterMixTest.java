package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.core.zone.ToneFilter.EfxType;
import org.junit.jupiter.api.Test;

/** The one direct filter a source gets from its zone tone filter and its occlusion. */
class DirectFilterMixTest {
    private static final float EPS = 1e-5f;

    @Test
    void noToneAndNoOcclusionIsNoFilter() {
        assertEquals(EfxType.NONE, DirectFilterMix.type(ZoneFxRouting.NO_TONE, 0f));
        assertEquals(EfxType.NONE, DirectFilterMix.type(ZoneFxRouting.NO_TONE, Float.NaN));
        assertEquals(1f, DirectFilterMix.gainHf(ZoneFxRouting.NO_TONE, 0f));
        assertEquals(1f, DirectFilterMix.gainLf(ZoneFxRouting.NO_TONE));
    }

    @Test
    void occlusionAloneIsTheOldLowPass() {
        assertEquals(EfxType.LOWPASS, DirectFilterMix.type(ZoneFxRouting.NO_TONE, 0.5f));
        assertEquals(1f - (1f - DirectFilterMix.OCCLUSION_MUFFLED_GAIN_HF) * 0.5f,
                DirectFilterMix.gainHf(ZoneFxRouting.NO_TONE, 0.5f), EPS);
        assertEquals(DirectFilterMix.OCCLUSION_MUFFLED_GAIN_HF, DirectFilterMix.gainHf(ZoneFxRouting.NO_TONE, 1f), EPS);
        assertEquals(DirectFilterMix.OCCLUSION_MUFFLED_GAIN_HF, DirectFilterMix.gainHf(ZoneFxRouting.NO_TONE, 7f), EPS);
        assertEquals(1f, DirectFilterMix.gainLf(ZoneFxRouting.NO_TONE));
    }

    @Test
    void eachToneUsesItsEfxTypeWhenNotOccluded() {
        for (ToneFilter f : ToneFilter.values()) {
            int key = ZoneFxRouting.toneKey(f, 0.8f);
            assertEquals(f.efxType(), DirectFilterMix.type(key, 0f), f.name());
            assertEquals(f.gainHf(ZoneFxRouting.toneAmount(key)), DirectFilterMix.gainHf(key, 0f), EPS, f.name());
            assertEquals(f.gainLf(ZoneFxRouting.toneAmount(key)), DirectFilterMix.gainLf(key), EPS, f.name());
        }
    }

    @Test
    void occlusionMultipliesIntoTheHighBand() {
        float occ = 0.6f;
        float occHf = DirectFilterMix.occlusionGainHf(occ);
        int muffled = ZoneFxRouting.toneKey(ToneFilter.MUFFLED, 1f);
        assertEquals(EfxType.LOWPASS, DirectFilterMix.type(muffled, occ));
        assertEquals(ToneFilter.MUFFLED.gainHf(1f) * occHf, DirectFilterMix.gainHf(muffled, occ), EPS);
        assertEquals(1f, DirectFilterMix.gainLf(muffled));

        int radio = ZoneFxRouting.toneKey(ToneFilter.RADIO, 0.5f);
        assertEquals(EfxType.BANDPASS, DirectFilterMix.type(radio, occ));
        assertEquals(ToneFilter.RADIO.gainHf(0.5f) * occHf, DirectFilterMix.gainHf(radio, occ), EPS);
        assertEquals(ToneFilter.RADIO.gainLf(0.5f), DirectFilterMix.gainLf(radio), EPS);

        int thin = ZoneFxRouting.toneKey(ToneFilter.THIN, 1f);
        assertEquals(EfxType.HIGHPASS, DirectFilterMix.type(thin, 0f));
        assertEquals(EfxType.BANDPASS, DirectFilterMix.type(thin, occ), "high-pass + low-pass = band-pass");
        assertEquals(occHf, DirectFilterMix.gainHf(thin, occ), EPS);
        assertEquals(ToneFilter.THIN.gainLf(1f), DirectFilterMix.gainLf(thin), EPS);
    }

    @Test
    void gainsStayInTheEfxRange() {
        for (ToneFilter f : ToneFilter.values()) {
            for (float a = 0f; a <= 1f; a += 0.125f) {
                int key = ZoneFxRouting.toneKey(f, a);
                for (float occ = -1f; occ <= 2f; occ += 0.25f) {
                    float hf = DirectFilterMix.gainHf(key, occ);
                    float lf = DirectFilterMix.gainLf(key);
                    assertTrue(hf >= 0f && hf <= 1f, f + " hf " + hf);
                    assertTrue(lf >= 0f && lf <= 1f, f + " lf " + lf);
                }
            }
        }
    }
}
