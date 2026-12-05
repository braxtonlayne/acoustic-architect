package net.acousticarchitect.client;

import net.acousticarchitect.core.predicate.PredicateTable;

/** The synced server predicates (scores and advancements) for the local player. Client thread only. */
public final class ClientPredicates {
    private static final PredicateTable TABLE = new PredicateTable();

    private ClientPredicates() {
    }

    public static PredicateTable get() {
        return TABLE;
    }
}
