package net.acousticarchitect.server.trigger;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Remembers which mobs are currently hunting a player, so ENTITY_AGGRO fires once per aggro episode. */
public final class AggroTracker {
    private final Set<UUID> aggroed = new HashSet<>();

    /** Marks the mob as aggroed; true only if it was not already (the episode just started). */
    public boolean begin(UUID mob) {
        return aggroed.add(mob);
    }

    /** Ends the episode; true only if there was one. */
    public boolean end(UUID mob) {
        return aggroed.remove(mob);
    }

    public boolean isEmpty() {
        return aggroed.isEmpty();
    }

    public boolean contains(UUID mob) {
        return aggroed.contains(mob);
    }

    public void clear() {
        aggroed.clear();
    }
}
