package net.acousticarchitect.core.predicate;

import net.acousticarchitect.core.cue.Conditions;

/** Fills predicate bitsets from a {@link PredicateSource}. Everything here is allocation free. */
public final class PredicateEvaluator {
    private PredicateEvaluator() {
    }

    /** Evaluates the score predicates with a fixed holder (the same for every player) into {@code fixedBits}. */
    public static void evaluateFixedScores(PredicateIndex index, PredicateSource source, long[] fixedBits) {
        int high = index.highWater();
        for (int id = 0; id < high; id++) {
            if (index.predicate(id) instanceof ScoreCondition s && !s.isOwn()) {
                PredicateBits.set(fixedBits, id, source.scoreInRange(s.objective(), s.holder(), s.min(), s.max()));
            }
        }
    }

    /**
     * Sets the bit of every score predicate in {@code out}: fixed holders are copied from {@code fixedBits}, own-score
     * predicates are read for {@code playerName}. Freed ids are cleared. Advancement bits are not touched.
     *
     * @return the number of scoreboard lookups made
     */
    public static int evaluateScores(PredicateIndex index, PredicateSource source, String playerName,
                                     long[] fixedBits, long[] out) {
        int high = index.highWater();
        int lookups = 0;
        for (int id = 0; id < high; id++) {
            ServerPredicate p = index.predicate(id);
            if (p == null) {
                PredicateBits.set(out, id, false);
            } else if (p instanceof ScoreCondition s) {
                if (s.isOwn()) {
                    lookups++;
                    PredicateBits.set(out, id, source.scoreInRange(s.objective(), playerName, s.min(), s.max()));
                } else {
                    PredicateBits.set(out, id, PredicateBits.get(fixedBits, id));
                }
            }
        }
        return lookups;
    }

    /** Sets the bit of every advancement predicate in {@code out}. Score bits are not touched. */
    public static void evaluateAdvancements(PredicateIndex index, PredicateSource source, long[] out) {
        int high = index.highWater();
        for (int id = 0; id < high; id++) {
            if (index.predicate(id) instanceof AdvancementPredicate a) {
                PredicateBits.set(out, id, source.advancementDone(a.advancement()) == a.done());
            }
        }
    }

    /**
     * Evaluates just the server-only part of {@code c} for one player, directly (no bitset). True if {@code c} has
     * no score or advancement condition.
     */
    public static boolean test(Conditions c, PredicateSource source, String playerName) {
        ScoreCondition s = c.score();
        if (s != null && !source.scoreInRange(s.objective(), s.isOwn() ? playerName : s.holder(), s.min(), s.max())) {
            return false;
        }
        return c.advancement() == null || source.advancementDone(c.advancement()) == c.advancementDone();
    }
}
