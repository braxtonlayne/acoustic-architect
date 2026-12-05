package net.acousticarchitect.client.audio;

import net.acousticarchitect.core.zone.ToneFilter;

/**
 * The one EFX direct filter a sound's source gets, combining the zone tone filter ({@link ZoneFxRouting} tone key)
 * with the occlusion low-pass. OpenAL allows a single direct filter per source, so the two are folded into one:
 * the gains multiply (the occlusion low-pass only lowers the high band) and the type is the narrowest one that can
 * express both bands:
 * <ul>
 *   <li>no tone, no occlusion: no filter;</li>
 *   <li>occlusion alone, or with a low-pass tone: LOWPASS, gainHF = tone HF x occlusion HF;</li>
 *   <li>a band-pass tone: BANDPASS, its gainLF and gainHF x occlusion HF;</li>
 *   <li>a high-pass tone: HIGHPASS when not occluded, else BANDPASS with its gainLF and the occlusion gainHF.</li>
 * </ul>
 * The overall gain stays 1 (occlusion's level duck is applied to the instance volume). Pure and allocation-free.
 */
public final class DirectFilterMix {
    /** High-frequency gain at full occlusion. */
    public static final float OCCLUSION_MUFFLED_GAIN_HF = 0.12f;
    /** EFX filter gains are clamped to {@code 0..1}. */
    private static final float MIN_GAIN = 0f;

    private DirectFilterMix() {
    }

    /** HF gain of the occlusion low-pass for an amount in {@code 0..1} (clamped; NaN is 0). */
    public static float occlusionGainHf(float occlusion) {
        float a = occlusion > 0f ? Math.min(occlusion, 1f) : 0f;
        return 1f - (1f - OCCLUSION_MUFFLED_GAIN_HF) * a;
    }

    /** The EFX filter type to put on the source; {@link ToneFilter.EfxType#NONE} means detach the filter. */
    public static ToneFilter.EfxType type(int toneKey, float occlusion) {
        ToneFilter.EfxType tone = ZoneFxRouting.tone(toneKey).efxType();
        if (!(occlusion > 0f)) {
            return tone;
        }
        return switch (tone) {
            case NONE, LOWPASS -> ToneFilter.EfxType.LOWPASS;
            case BANDPASS, HIGHPASS -> ToneFilter.EfxType.BANDPASS;
        };
    }

    /** The combined high-frequency gain, {@code 0..1}. */
    public static float gainHf(int toneKey, float occlusion) {
        float hf = ZoneFxRouting.tone(toneKey).gainHf(ZoneFxRouting.toneAmount(toneKey)) * occlusionGainHf(occlusion);
        return Math.max(MIN_GAIN, Math.min(hf, 1f));
    }

    /** The low-frequency gain (only the tone filter lowers it), {@code 0..1}. */
    public static float gainLf(int toneKey) {
        float lf = ZoneFxRouting.tone(toneKey).gainLf(ZoneFxRouting.toneAmount(toneKey));
        return Math.max(MIN_GAIN, Math.min(lf, 1f));
    }
}
