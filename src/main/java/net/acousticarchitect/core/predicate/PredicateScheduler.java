package net.acousticarchitect.core.predicate;

/**
 * Spreads a re-check of every online player over several ticks. A pass starts every {@link #PERIOD} ticks and visits
 * players in index order; each tick it hands out at most {@link #MAX_CHECKS_PER_TICK} lookups' worth of players
 * (at least one), so many players or many predicates stretch the pass instead of spiking a tick. Allocation free.
 */
public final class PredicateScheduler {
    public static final int PERIOD = 10;
    public static final int MAX_CHECKS_PER_TICK = 256;

    private long lastStart = Long.MIN_VALUE / 2;
    private boolean active;
    private int cursor;
    private int from;
    private int count;

    /**
     * Advances to {@code tick}. Afterwards {@link #from()} and {@link #count()} give the player index range to check
     * this tick (count 0 when nothing is due).
     *
     * @param playerCount     players online now
     * @param checksPerPlayer lookups one player costs (at least 1 is assumed)
     */
    public void tick(long tick, int playerCount, int checksPerPlayer) {
        from = 0;
        count = 0;
        if (!active) {
            if (playerCount <= 0 || tick - lastStart < PERIOD) {
                return;
            }
            active = true;
            lastStart = tick;
            cursor = 0;
        }
        if (cursor >= playerCount) {
            active = false;
            return;
        }
        int perTick = Math.max(1, MAX_CHECKS_PER_TICK / Math.max(1, checksPerPlayer));
        from = cursor;
        count = Math.min(perTick, playerCount - cursor);
        cursor += count;
        if (cursor >= playerCount) {
            active = false;
        }
    }

    /** True while a pass has players left to visit. */
    public boolean active() {
        return active;
    }

    /** True if this tick's range is the first of a pass. */
    public boolean startsPass() {
        return count > 0 && from == 0;
    }

    public int from() {
        return from;
    }

    public int count() {
        return count;
    }
}
