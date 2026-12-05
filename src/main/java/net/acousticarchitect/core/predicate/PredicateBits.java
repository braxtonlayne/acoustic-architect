package net.acousticarchitect.core.predicate;

/** Bitset helpers over a fixed {@code long[]}; bit {@code id} is predicate id {@code id}. Nothing allocates. */
public final class PredicateBits {
    /** Longs needed for every possible predicate id. */
    public static final int WORDS = PredicateIndex.MAX_PREDICATES / 64;

    private PredicateBits() {
    }

    public static boolean get(long[] words, int id) {
        return id >= 0 && (id >> 6) < words.length && (words[id >> 6] & (1L << id)) != 0L;
    }

    public static void set(long[] words, int id, boolean value) {
        if (value) {
            words[id >> 6] |= 1L << id;
        } else {
            words[id >> 6] &= ~(1L << id);
        }
    }

    /**
     * Copies {@code current} into {@code sent} if they differ.
     *
     * @return true if they differed, i.e. the client needs the new bits (nothing is sent when nothing changed)
     */
    public static boolean copyIfChanged(long[] current, long[] sent) {
        if (java.util.Arrays.equals(current, sent)) {
            return false;
        }
        System.arraycopy(current, 0, sent, 0, sent.length);
        return true;
    }

    /** Number of longs that cover ids below {@code highWater} (at least 0, at most {@link #WORDS}). */
    public static int wordsFor(int highWater) {
        return Math.min(WORDS, (highWater + 63) >> 6);
    }
}
