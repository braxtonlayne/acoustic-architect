package net.acousticarchitect.disc;

import java.util.UUID;

/** Ids of the synthetic bindings that play jukebox discs on a client: one per jukebox position. */
public final class DiscIds {
    /** High half of every disc binding id; a recognisable constant so the mixer can tell discs from zones. */
    private static final long MARK = 0xAC0D15C000000000L;
    /** Owner of every disc binding. */
    public static final UUID OWNER = new UUID(MARK, 0L);

    private DiscIds() {
    }

    /** The binding id for the jukebox at {@code posLong} ({@code BlockPos#asLong}). */
    public static UUID bindingId(long posLong) {
        return new UUID(MARK, posLong);
    }

    public static boolean isDisc(UUID id) {
        return id.getMostSignificantBits() == MARK;
    }
}
