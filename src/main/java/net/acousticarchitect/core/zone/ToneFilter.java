package net.acousticarchitect.core.zone;

/**
 * A tone filter a zone puts on its sounds, mapped to the OpenAL EFX filters. Saved by name; an unknown or missing
 * name loads as {@link #NONE}. Sent by ordinal: append only.
 *
 * <p>Gains are linear amplitudes for {@code AL_LOWPASS_GAINHF}, {@code AL_BANDPASS_GAINLF}/{@code GAINHF} and
 * {@code AL_HIGHPASS_GAINLF}; the overall {@code AL_*_GAIN} stays 1. Each curve is linear in decibels over the
 * amount {@code a} in {@code 0..1}, so a slider sounds even: {@code gain = 10^(-dB * a / 20)}.
 * <ul>
 *   <li>{@link #MUFFLED} (low-pass, "behind a wall"): gainHf falls to -{@value #MUFFLED_HF_DB} dB, gainLf 1.</li>
 *   <li>{@link #RADIO} (band-pass, "old radio"): gainLf falls to -{@value #RADIO_LF_DB} dB and gainHf to
 *       -{@value #RADIO_HF_DB} dB.</li>
 *   <li>{@link #THIN} (high-pass, "tinny"): gainLf falls to -{@value #THIN_LF_DB} dB, gainHf 1.</li>
 * </ul>
 * At amount 0 every gain is 1 (dry). All helpers are allocation-free.
 */
public enum ToneFilter {
    /** No filter. */
    NONE,
    /** Low-pass: dull, as if through a wall or underwater. */
    MUFFLED,
    /** Band-pass: lows and highs cut, like a small speaker. */
    RADIO,
    /** High-pass: lows cut, thin and tinny. */
    THIN;

    public static final float MUFFLED_HF_DB = 26f;
    public static final float RADIO_LF_DB = 24f;
    public static final float RADIO_HF_DB = 18f;
    public static final float THIN_LF_DB = 30f;

    /** The EFX filter type a runtime should create for this tone. */
    public enum EfxType { NONE, LOWPASS, BANDPASS, HIGHPASS }

    public EfxType efxType() {
        return switch (this) {
            case NONE -> EfxType.NONE;
            case MUFFLED -> EfxType.LOWPASS;
            case RADIO -> EfxType.BANDPASS;
            case THIN -> EfxType.HIGHPASS;
        };
    }

    /** Linear gain of the high frequencies at {@code amount} (clamped to 0..1; NaN counts as 0). */
    public float gainHf(float amount) {
        return switch (this) {
            case MUFFLED -> attenuation(MUFFLED_HF_DB, amount);
            case RADIO -> attenuation(RADIO_HF_DB, amount);
            default -> 1f;
        };
    }

    /** Linear gain of the low frequencies at {@code amount} (clamped to 0..1; NaN counts as 0). */
    public float gainLf(float amount) {
        return switch (this) {
            case RADIO -> attenuation(RADIO_LF_DB, amount);
            case THIN -> attenuation(THIN_LF_DB, amount);
            default -> 1f;
        };
    }

    private static float attenuation(float db, float amount) {
        float a = amount > 0f ? Math.min(amount, 1f) : 0f;
        return (float) Math.pow(10.0, -db * a / 20.0);
    }

    /** The filter with this name, or {@link #NONE}. */
    public static ToneFilter byName(String name) {
        for (ToneFilter f : values()) {
            if (f.name().equals(name)) {
                return f;
            }
        }
        return NONE;
    }
}
