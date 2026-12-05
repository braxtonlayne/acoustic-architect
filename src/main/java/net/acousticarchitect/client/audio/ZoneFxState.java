package net.acousticarchitect.client.audio;

import net.acousticarchitect.core.zone.ToneFilter;

/**
 * Per-sound echo and tone-filter state: what the mixer last routed (client thread), the values the sound-thread tasks
 * read, and what those tasks last applied to OpenAL (read-only debug values for the HUD and the e2e run). Holds only
 * primitives; nothing here allocates.
 */
public final class ZoneFxState {
    private static final ToneFilter.EfxType[] TYPES = ToneFilter.EfxType.values();

    /** Keys last queued to the sound thread (client thread only). */
    int toneQueued = ZoneFxRouting.NO_TONE;
    long echoQueued = ZoneFxRouting.NO_ECHO;
    /** Keys the sound-thread tasks read when they run. */
    volatile int tonePending = ZoneFxRouting.NO_TONE;
    volatile long echoPending = ZoneFxRouting.NO_ECHO;

    private volatile int appliedType = ToneFilter.EfxType.NONE.ordinal();
    private volatile float appliedGainLf = 1f;
    private volatile float appliedGainHf = 1f;
    private volatile long appliedEcho = ZoneFxRouting.NO_ECHO;
    private volatile int appliedEchoSlot;

    /** The tone key the mixer routed this sound to ({@link ZoneFxRouting#NO_TONE} for none). */
    public int toneKey() {
        return toneQueued;
    }

    /** The echo key the mixer routed this sound to ({@link ZoneFxRouting#NO_ECHO} for none). */
    public long echoKey() {
        return echoQueued;
    }

    /** The EFX direct-filter type last put on the source ({@code NONE} when detached or never applied). */
    public ToneFilter.EfxType appliedFilterType() {
        return TYPES[appliedType];
    }

    /** The low-frequency gain last put on the source's direct filter (1 without one). */
    public float appliedGainLf() {
        return appliedGainLf;
    }

    /** The high-frequency gain last put on the source's direct filter (1 without one). */
    public float appliedGainHf() {
        return appliedGainHf;
    }

    /** The echo key last applied on the source's echo send ({@link ZoneFxRouting#NO_ECHO} when cleared or never). */
    public long appliedEchoKey() {
        return appliedEcho;
    }

    /** The OpenAL auxiliary slot the echo send goes to (0 when none). */
    public int appliedEchoSlot() {
        return appliedEchoSlot;
    }

    /** Sound thread: records a direct filter that OpenAL accepted. */
    void recordFilter(ToneFilter.EfxType type, float gainLf, float gainHf) {
        appliedGainLf = gainLf;
        appliedGainHf = gainHf;
        appliedType = type.ordinal();
    }

    /** Sound thread: records an echo send that OpenAL accepted (slot 0 and NO_ECHO when cleared). */
    void recordEcho(long key, int slot) {
        appliedEchoSlot = slot;
        appliedEcho = key;
    }
}
