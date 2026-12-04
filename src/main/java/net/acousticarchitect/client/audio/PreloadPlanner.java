package net.acousticarchitect.client.audio;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

/**
 * Bookkeeping of the vanilla static-clip preload pass, with no Minecraft client classes so it can be tested and
 * allocation-checked. The mixer asks {@link #needsScan} first; when nothing changed since the last complete pass (same
 * zone/binding revision, same camera chunk, nothing deferred) the whole pass is one comparison. Per clip it asks
 * {@link #wantsAttempt}; a clip is attempted at most {@link #MAX_ATTEMPTS} times (a vanilla event has several variants and
 * the one played is random, so a few attempts warm several of them; a header that is still being probed also costs one),
 * and at most {@link #MAX_DECODES_PER_PASS} new decodes are started per pass.
 */
public final class PreloadPlanner {
    /** Attempts per clip identity before it is considered done. */
    public static final int MAX_ATTEMPTS = 4;
    /** New decodes started per pass. */
    public static final int MAX_DECODES_PER_PASS = 4;
    private static final int MAP_LIMIT = 4096;

    private final Long2IntOpenHashMap attempts = new Long2IntOpenHashMap();
    private long lastRevision = Long.MIN_VALUE;
    private long lastCell = Long.MIN_VALUE;
    private boolean incomplete = true;
    private int decodesLeft;

    public PreloadPlanner() {
        attempts.defaultReturnValue(0);
    }

    /** Identity of one clip as the preload sees it: clip hash, downmix and the baked (quantized) gain. */
    public static long id(int clipHash, boolean mono, float gain) {
        long h = ((long) clipHash << 32) ^ (Float.floatToIntBits(gain) & 0xFFFFFFFFL);
        h ^= mono ? 0x9E3779B97F4A7C15L : 0L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        return h;
    }

    /** True when a pass is due: the world data or the camera chunk changed, or the last pass left work over. */
    public boolean needsScan(long revision, long cameraCell) {
        return incomplete || revision != lastRevision || cameraCell != lastCell;
    }

    /** Starts a pass; remembers what it looked at. */
    public void beginPass(long revision, long cameraCell) {
        lastRevision = revision;
        lastCell = cameraCell;
        incomplete = false;
        decodesLeft = MAX_DECODES_PER_PASS;
        if (attempts.size() >= MAP_LIMIT) {
            attempts.clear();
        }
    }

    /** False once the clip used up its attempts. */
    public boolean wantsAttempt(long id) {
        return attempts.get(id) < MAX_ATTEMPTS;
    }

    /** Counts one attempt for the clip. A clip that is still wanted keeps the next pass coming. */
    public void noteAttempt(long id) {
        if (attempts.addTo(id, 1) + 1 < MAX_ATTEMPTS) {
            incomplete = true;
        }
    }

    /** The clip can never be preloaded (missing, not static): stop trying. */
    public void giveUp(long id) {
        attempts.put(id, MAX_ATTEMPTS);
    }

    /** Takes one of the pass's decode slots; false when they are used up (the pass then continues next time). */
    public boolean takeDecode() {
        if (decodesLeft <= 0) {
            incomplete = true;
            return false;
        }
        decodesLeft--;
        return true;
    }

    /** Forget everything (evicted clips may need preloading again). */
    public void reset() {
        attempts.clear();
        incomplete = true;
    }
}
