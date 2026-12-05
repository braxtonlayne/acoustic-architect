package net.acousticarchitect.server.trigger;

/**
 * Detects the edges of a boolean read once per tick (such as a level's {@code isThundering}). The first value is only
 * recorded, so loading a world during a storm is not a "thunder started". Allocation-free.
 */
public final class BooleanEdge {
    private boolean known;
    private boolean value;

    /** Records {@code now}; true if it differs from the previous value (never on the first call). */
    public boolean update(boolean now) {
        if (!known) {
            known = true;
            value = now;
            return false;
        }
        if (now == value) {
            return false;
        }
        value = now;
        return true;
    }

    /** The last recorded value (false before the first update). */
    public boolean value() {
        return value;
    }
}
