package net.acousticarchitect.core.predicate;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import javax.annotation.Nullable;
import net.acousticarchitect.core.cue.Conditions;

/**
 * The distinct {@link ServerPredicate}s referenced by the zones and bindings of one dimension, each with a small
 * integer id (a bit position in the synced bitset). Entries are reference counted: the same predicate used by ten
 * zones has one id, and the id is freed (and reused by the next new predicate, lowest first) when the last user
 * goes. {@link #version()} changes whenever an id is assigned or freed, which tells the sync to resend the table.
 * Predicates beyond {@link #MAX_PREDICATES} get no id and never match.
 */
public final class PredicateIndex {
    public static final int MAX_PREDICATES = 256;

    private final ServerPredicate[] byId = new ServerPredicate[MAX_PREDICATES];
    private final int[] refs = new int[MAX_PREDICATES];
    private final Object2IntOpenHashMap<ServerPredicate> ids = new Object2IntOpenHashMap<>();
    private int highWater;
    private int count;
    private int scoreCount;
    private int advancementCount;
    private int version;

    public PredicateIndex() {
        ids.defaultReturnValue(-1);
    }

    /** Takes a reference on {@code p}; returns its id, or -1 if the table is full. */
    public int add(ServerPredicate p) {
        int id = ids.getInt(p);
        if (id >= 0) {
            refs[id]++;
            return id;
        }
        for (int i = 0; i < MAX_PREDICATES; i++) {
            if (byId[i] == null) {
                byId[i] = p;
                refs[i] = 1;
                ids.put(p, i);
                count++;
                if (p instanceof ScoreCondition) {
                    scoreCount++;
                } else {
                    advancementCount++;
                }
                highWater = Math.max(highWater, i + 1);
                version++;
                return i;
            }
        }
        return -1;
    }

    /** Drops one reference on {@code p}; frees its id when none are left. Unknown predicates are ignored. */
    public void remove(ServerPredicate p) {
        int id = ids.getInt(p);
        if (id < 0) {
            return;
        }
        if (--refs[id] > 0) {
            return;
        }
        ids.removeInt(p);
        byId[id] = null;
        refs[id] = 0;
        count--;
        if (p instanceof ScoreCondition) {
            scoreCount--;
        } else {
            advancementCount--;
        }
        while (highWater > 0 && byId[highWater - 1] == null) {
            highWater--;
        }
        version++;
    }

    /** References every server predicate {@code c} uses. */
    public void add(Conditions c) {
        if (c.score() != null) {
            add(c.score());
        }
        AdvancementPredicate a = c.advancementPredicate();
        if (a != null) {
            add(a);
        }
    }

    /** Drops the references {@link #add(Conditions)} took. */
    public void remove(Conditions c) {
        if (c.score() != null) {
            remove(c.score());
        }
        AdvancementPredicate a = c.advancementPredicate();
        if (a != null) {
            remove(a);
        }
    }

    /** The id of {@code p}, or -1. */
    public int idOf(ServerPredicate p) {
        return ids.getInt(p);
    }

    @Nullable
    public ServerPredicate predicate(int id) {
        return byId[id];
    }

    /** One more than the highest id in use (0 when empty). */
    public int highWater() {
        return highWater;
    }

    public int size() {
        return count;
    }

    public int scoreCount() {
        return scoreCount;
    }

    public int advancementCount() {
        return advancementCount;
    }

    public int refCount(int id) {
        return refs[id];
    }

    /** Changes whenever an id is assigned or freed. */
    public int version() {
        return version;
    }
}
