package net.acousticarchitect.client.audio;

import java.util.List;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.core.zone.ZoneAcoustics;

/**
 * Which echo and tone filter a playing sound gets, each packed into one primitive so the per-tick routing allocates
 * nothing. Same precedence as {@link ReverbRouting}, decided per effect: the sound's own zone's, else the first zone
 * (priority order) around the emitter that has one (3D sounds), else the first zone around the listener that has one.
 * Pure; no client classes.
 *
 * <p>An echo key holds every {@link Echo} value clamped to the OpenAL EFX echo ranges and quantized: delays in
 * milliseconds, damping, feedback and spread in hundredths, the send mix in thousandths. {@link #NO_ECHO} (0) is no
 * echo; any active echo packs to a non-zero key because its mix is at least one step. {@link #echoShape} drops the
 * mix: two keys with the same shape can share one effect slot.
 *
 * <p>A tone key holds the {@link ToneFilter} ordinal in the high 16 bits and the amount in thousandths in the low 16;
 * {@link #NO_TONE} (0) is no filter.
 */
public final class ZoneFxRouting {
    /** No echo. */
    public static final long NO_ECHO = 0L;
    /** No tone filter. */
    public static final int NO_TONE = 0;

    /** {@link ToneFilter#values()} once, so decoding a key does not clone the array. */
    private static final ToneFilter[] TONES = ToneFilter.values();
    private static final float MIX_STEPS = 1000f;
    private static final float AMOUNT_STEPS = 1000f;
    private static final float MS = 1000f;
    private static final float HUNDREDTHS = 100f;

    // bit layout of an echo key, low to high: mix 10, spread 8, feedback 7, damping 7, lrDelay 9, delay 8
    private static final int MIX_SHIFT = 0;
    private static final int SPREAD_SHIFT = 10;
    private static final int FEEDBACK_SHIFT = 18;
    private static final int DAMPING_SHIFT = 25;
    private static final int LR_DELAY_SHIFT = 32;
    private static final int DELAY_SHIFT = 41;
    private static final long MIX_MASK = 0x3FFL;
    private static final long SPREAD_MASK = 0xFFL;
    private static final long SEVEN_BITS = 0x7FL;
    private static final long LR_DELAY_MASK = 0x1FFL;
    private static final long DELAY_MASK = 0xFFL;

    private ZoneFxRouting() {
    }

    // ------------------------------------------------------------------------------------------------- echo

    /** Packs an echo, clamped to the EFX ranges; an inaudible one (mix rounds to 0, or NaN) is {@link #NO_ECHO}. */
    public static long echoKey(Echo echo) {
        int mix = steps(echo.mix(), 1f, MIX_STEPS);
        if (mix == 0) {
            return NO_ECHO;
        }
        long delay = steps(echo.delay(), Echo.MAX_DELAY, MS);
        long lrDelay = steps(echo.lrDelay(), Echo.MAX_LR_DELAY, MS);
        long damping = steps(echo.damping(), Echo.MAX_DAMPING, HUNDREDTHS);
        long feedback = steps(echo.feedback(), 1f, HUNDREDTHS);
        float s = echo.spread();
        long spread = Math.round(((s >= -1f ? Math.min(s, 1f) : -1f) + 1f) * HUNDREDTHS);
        return delay << DELAY_SHIFT | lrDelay << LR_DELAY_SHIFT | damping << DAMPING_SHIFT
                | feedback << FEEDBACK_SHIFT | spread << SPREAD_SHIFT | (long) mix << MIX_SHIFT;
    }

    /** {@code AL_ECHO_DELAY} of a key, seconds in {@code 0..0.207}. */
    public static float echoDelay(long key) {
        return ((key >>> DELAY_SHIFT) & DELAY_MASK) / MS;
    }

    /** {@code AL_ECHO_LRDELAY} of a key, seconds in {@code 0..0.404}. */
    public static float echoLrDelay(long key) {
        return ((key >>> LR_DELAY_SHIFT) & LR_DELAY_MASK) / MS;
    }

    /** {@code AL_ECHO_DAMPING} of a key, {@code 0..0.99}. */
    public static float echoDamping(long key) {
        return ((key >>> DAMPING_SHIFT) & SEVEN_BITS) / HUNDREDTHS;
    }

    /** {@code AL_ECHO_FEEDBACK} of a key, {@code 0..1}. */
    public static float echoFeedback(long key) {
        return ((key >>> FEEDBACK_SHIFT) & SEVEN_BITS) / HUNDREDTHS;
    }

    /** {@code AL_ECHO_SPREAD} of a key, {@code -1..1}. */
    public static float echoSpread(long key) {
        return ((key >>> SPREAD_SHIFT) & SPREAD_MASK) / HUNDREDTHS - 1f;
    }

    /** The send gain to the echo slot, {@code 0..1} (0 for {@link #NO_ECHO}). */
    public static float echoMix(long key) {
        return ((key >>> MIX_SHIFT) & MIX_MASK) / MIX_STEPS;
    }

    /** The key without its mix: what an effect slot is configured from. */
    public static long echoShape(long key) {
        return key & ~(MIX_MASK << MIX_SHIFT);
    }

    /** The echo of one zone. */
    public static long echoOf(AcousticZone zone) {
        return echoKey(zone.acoustics().echo());
    }

    /** The echo of the first zone with one, in list order (zone queries return highest priority first). */
    public static long bestEcho(List<AcousticZone> zones) {
        for (int i = 0; i < zones.size(); i++) {
            long key = echoOf(zones.get(i));
            if (key != NO_ECHO) {
                return key;
            }
        }
        return NO_ECHO;
    }

    /** Own zone first, then the zone around the emitter, then the zone around the listener. */
    public static long chooseEcho(long own, long emitter, long listener) {
        return own != NO_ECHO ? own : emitter != NO_ECHO ? emitter : listener;
    }

    // ------------------------------------------------------------------------------------------------- tone

    /** Packs a filter and an amount in {@code 0..1}; NONE or an amount that rounds to 0 is {@link #NO_TONE}. */
    public static int toneKey(ToneFilter filter, float amount) {
        if (filter == ToneFilter.NONE) {
            return NO_TONE;
        }
        int steps = steps(amount, 1f, AMOUNT_STEPS);
        return steps == 0 ? NO_TONE : filter.ordinal() << 16 | steps;
    }

    /** The filter of a key ({@link ToneFilter#NONE} for {@link #NO_TONE}). */
    public static ToneFilter tone(int key) {
        int ordinal = key >>> 16;
        return key == NO_TONE || ordinal >= TONES.length ? ToneFilter.NONE : TONES[ordinal];
    }

    /** The amount of a key, {@code 0..1}. */
    public static float toneAmount(int key) {
        return (key & 0xFFFF) / AMOUNT_STEPS;
    }

    /** The tone filter of one zone. */
    public static int toneOf(AcousticZone zone) {
        ZoneAcoustics a = zone.acoustics();
        return toneKey(a.filter(), a.filterAmount());
    }

    /** The tone filter of the first zone with one, in list order. */
    public static int bestTone(List<AcousticZone> zones) {
        for (int i = 0; i < zones.size(); i++) {
            int key = toneOf(zones.get(i));
            if (key != NO_TONE) {
                return key;
            }
        }
        return NO_TONE;
    }

    /** Own zone first, then the zone around the emitter, then the zone around the listener. */
    public static int chooseTone(int own, int emitter, int listener) {
        return own != NO_TONE ? own : emitter != NO_TONE ? emitter : listener;
    }

    /** {@code value} clamped to {@code 0..max} (NaN is 0) in steps of {@code 1/perUnit}. */
    private static int steps(float value, float max, float perUnit) {
        float v = value > 0f ? Math.min(value, max) : 0f;
        return Math.round(v * perUnit);
    }

}
