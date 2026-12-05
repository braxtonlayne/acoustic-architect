package net.acousticarchitect.core.predicate;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * The client's mirror of the server's predicate ids plus the bitset of which are true for this player. Lookups hash
 * the condition's own fields, so answering a condition allocates nothing. Client thread only.
 */
public final class PredicateTable {
    private final Object2IntOpenHashMap<ScoreCondition> scoreIds = new Object2IntOpenHashMap<>();
    private final Object2IntOpenHashMap<ResourceLocation> doneIds = new Object2IntOpenHashMap<>();
    private final Object2IntOpenHashMap<ResourceLocation> notDoneIds = new Object2IntOpenHashMap<>();
    private final long[] bits = new long[PredicateBits.WORDS];

    public PredicateTable() {
        scoreIds.defaultReturnValue(-1);
        doneIds.defaultReturnValue(-1);
        notDoneIds.defaultReturnValue(-1);
    }

    /** Replaces the id assignment; every predicate is false until the next {@link #setBits}. */
    public void replace(int[] idList, List<ServerPredicate> predicates) {
        clear();
        for (int i = 0; i < idList.length && i < predicates.size(); i++) {
            int id = idList[i];
            if (id < 0 || id >= PredicateIndex.MAX_PREDICATES) {
                continue;
            }
            ServerPredicate p = predicates.get(i);
            if (p instanceof ScoreCondition s) {
                scoreIds.put(s, id);
            } else if (p instanceof AdvancementPredicate a) {
                (a.done() ? doneIds : notDoneIds).put(a.advancement(), id);
            }
        }
    }

    /** Replaces the truth bits (shorter arrays are zero-extended). */
    public void setBits(long[] words) {
        for (int i = 0; i < bits.length; i++) {
            bits[i] = i < words.length ? words[i] : 0L;
        }
    }

    public void clear() {
        scoreIds.clear();
        doneIds.clear();
        notDoneIds.clear();
        java.util.Arrays.fill(bits, 0L);
    }

    public boolean score(ScoreCondition c) {
        return PredicateBits.get(bits, scoreIds.getInt(c));
    }

    public boolean advancement(ResourceLocation advancement, boolean done) {
        return PredicateBits.get(bits, (done ? doneIds : notDoneIds).getInt(advancement));
    }

    public int size() {
        return scoreIds.size() + doneIds.size() + notDoneIds.size();
    }
}
