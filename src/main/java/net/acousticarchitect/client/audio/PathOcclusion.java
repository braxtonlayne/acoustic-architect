package net.acousticarchitect.client.audio;

/**
 * Turns a found propagation path into an occlusion amount, and keeps the per-sound cache of the last search. A sound
 * behind a wall with an open doorway beside it is heard "around the corner": quieter and duller than in the open, but
 * much clearer than through the wall. Pure arithmetic, no Minecraft classes.
 */
public final class PathOcclusion {
    /** Occlusion of a path that is as short as the straight line and has no bends. */
    public static final float BASE = 0.08f;
    /** Added per direction change of the path. */
    public static final float PER_TURN = 0.06f;
    /** Added per block the path is longer than the straight line. */
    public static final float PER_EXCESS_BLOCK = 0.02f;
    /** A path never occludes more than this, so it is always lighter than one wall (0.6). */
    public static final float MAX_PATH = 0.55f;
    /** Occlusion cycles (4 ticks each) after which a cached search is repeated, since doors and blocks change. */
    public static final int REFRESH_CYCLES = 5;
    /** Searches the mixer runs per occlusion cycle across all sounds. */
    public static final int MAX_SEARCHES_PER_CYCLE = 2;
    /** Route code for a sound that is not occluded (nothing to show). */
    public static final int ROUTE_NONE = -1;
    /** Route code for an occluded sound heard straight through the wall (no path found). */
    public static final int ROUTE_DIRECT = 0;

    private PathOcclusion() {
    }

    /** Occlusion amount of a path of {@code length} steps and {@code turns} bends between ends {@code straight} apart. */
    public static float pathAmount(int length, int turns, double straight) {
        double excess = Math.max(0.0, length - straight);
        double amount = BASE + PER_TURN * turns + PER_EXCESS_BLOCK * excess;
        return (float) Math.min(MAX_PATH, amount);
    }

    /** The occlusion target: the straight-ray amount, lightened by a path when one was found. */
    public static float target(float rayAmount, boolean pathFound, int length, int turns, double straight) {
        return pathFound ? Math.min(rayAmount, pathAmount(length, turns, straight)) : rayAmount;
    }

    /** Cached result of the last path search of one sound. */
    public static final class State {
        private long listenerKey;
        private long sourceKey;
        private int rayCells = -1;
        private int age;
        private boolean valid;
        private boolean found;
        private int length;
        private int turns;

        /** One more occlusion cycle has passed. */
        public void tick() {
            age++;
        }

        /** True when the cache is for these cells and still fresh. */
        public boolean fresh(long listener, long source, int cells) {
            return valid && listener == listenerKey && source == sourceKey && cells == rayCells && age < REFRESH_CYCLES;
        }

        /** True when the cache is for these cells (possibly old): usable until a new search is allowed. */
        public boolean matches(long listener, long source) {
            return valid && listener == listenerKey && source == sourceKey;
        }

        public void store(long listener, long source, int cells, boolean pathFound, int pathLength, int pathTurns) {
            listenerKey = listener;
            sourceKey = source;
            rayCells = cells;
            age = 0;
            valid = true;
            found = pathFound;
            length = pathLength;
            turns = pathTurns;
        }

        /** Forget the result (the sound is not occluded any more). */
        public void clear() {
            valid = false;
            found = false;
        }

        public boolean found() {
            return valid && found;
        }

        public int length() {
            return length;
        }

        public int turns() {
            return turns;
        }
    }
}
