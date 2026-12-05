package net.acousticarchitect.client.screen;

import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;

/**
 * What the Studio's undo history needs to know about the records it holds (zones and bindings) to send one back to
 * the server. No client classes.
 */
public final class StudioEdits {
    /** How a zone has to travel so the server accepts it. */
    public enum ZoneRoute {
        /** A plain zone edit. */
        UPSERT,
        /**
         * A flood room whose zone still exists with a room filled from the same block: the server only takes a flood
         * room's shape from its own solver, so the zone is sent with the room as it is now and only its other
         * settings go back.
         */
        KEEP_ROOM,
        /** A flood room the server no longer has: it is filled again from the same origin block. */
        REFILL
    }

    private StudioEdits() {
    }

    /**
     * @param zone     the zone to bring back
     * @param existing the copy of it the server has now, or null if it has none
     */
    public static ZoneRoute routeFor(AcousticZone zone, @Nullable AcousticZone existing) {
        if (!(zone.shape() instanceof ZoneShape.FloodRoom room)) {
            return ZoneRoute.UPSERT;
        }
        if (existing == null || !(existing.shape() instanceof ZoneShape.FloodRoom now)) {
            return ZoneRoute.REFILL;
        }
        if (now.equals(room)) {
            return ZoneRoute.UPSERT;
        }
        return now.origin().equals(room.origin()) ? ZoneRoute.KEEP_ROOM : ZoneRoute.REFILL;
    }

    /** The id of a history record (an {@link AcousticZone} or an {@link AcousticBinding}). */
    public static UUID idOf(Object record) {
        return record instanceof AcousticZone zone ? zone.id() : ((AcousticBinding) record).id();
    }

    /** The label of a history record, for messages. */
    public static String labelOf(Object record) {
        return record instanceof AcousticZone zone ? zone.label() : ((AcousticBinding) record).label();
    }
}
