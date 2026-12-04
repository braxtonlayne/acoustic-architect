package net.acousticarchitect.core.spatial;

import net.acousticarchitect.core.zone.ZoneShape;

/** Outcome of {@link FloodRoomSolver#solve}. */
public sealed interface FloodResult permits FloodResult.Ok, FloodResult.Leaked, FloodResult.Blocked {
    /** The room is enclosed. */
    record Ok(ZoneShape.FloodRoom room) implements FloodResult {
    }

    /** The fill exceeded the cap (or produced a bounding box too large to store): not an enclosed room. */
    record Leaked(int visited) implements FloodResult {
    }

    /** The origin block itself is not passable. */
    record Blocked() implements FloodResult {
        public static final Blocked INSTANCE = new Blocked();
    }
}
