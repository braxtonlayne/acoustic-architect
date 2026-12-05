package net.acousticarchitect.client.audio;

/**
 * Bounded A* through sound-passable cells from the listener's cell to a sound's cell: the way a sound can get around
 * a wall through a doorway. It runs on a small window of cells around the two ends (6 neighbours, no diagonals),
 * prefers fewer bends among equally short paths (best effort, not guaranteed minimal) (cost = steps x 128 + bends), gives up after {@link #MAX_EXPANSIONS} cells or a path longer than {@code 2 x straight distance + 8}, and allocates
 * nothing per search: every array is made once in the constructor and reused through generation stamps.
 *
 * <p>One instance is used by one thread (the client thread). Cells are tested with {@link OcclusionRay.Solids}, the
 * same test the straight ray uses, so a cell that blocks the ray also blocks the path. The two end cells themselves
 * are never tested (the listener may stand in a doorway, the source may be inside a block).
 */
public final class SoundPathFinder {
    /** Most cells a search may expand before it gives up. */
    public static final int MAX_EXPANSIONS = 2048;
    /** Cells of room around the box spanned by the two ends. */
    public static final int MARGIN = 6;
    /** Largest window edge; the ends may be at most {@code MAX_DIM - 2 * MARGIN - 1} cells apart on each axis. */
    public static final int MAX_DIM = 40;
    /** Added to twice the straight distance to get the longest path searched. */
    public static final int EXTRA_LENGTH = 8;

    private static final int[] DX = {1, -1, 0, 0, 0, 0};
    private static final int[] DY = {0, 0, 1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 0, 0, 1, -1};
    /** Cost of one step; a bend costs 1, so bends only break ties between paths of equal length. */
    private static final int STEP = 128;
    private static final int HEAP_CAPACITY = 6 * MAX_EXPANSIONS + 16;

    private final int[] seen = new int[MAX_DIM * MAX_DIM * MAX_DIM];
    private final int[] closed = new int[MAX_DIM * MAX_DIM * MAX_DIM];
    private final int[] cost = new int[MAX_DIM * MAX_DIM * MAX_DIM];
    private final byte[] came = new byte[MAX_DIM * MAX_DIM * MAX_DIM];
    private final long[] heap = new long[HEAP_CAPACITY];
    private int heapSize;
    private int generation;

    private int ox;
    private int oy;
    private int oz;
    private int ny;
    private int nz;
    private int dimX;
    private int dimY;
    private int dimZ;

    private int length;
    private int turns;
    private int expansions;

    /** Steps of the last path found (the number of moves from the listener's cell to the source's cell). */
    public int length() {
        return length;
    }

    /** Direction changes along the last path found. */
    public int turns() {
        return turns;
    }

    /** Cells the last search expanded (for tests and diagnostics). */
    public int expansions() {
        return expansions;
    }

    /**
     * Looks for a path from {@code (lx, ly, lz)} to {@code (sx, sy, sz)} (cell coordinates). Returns true and sets
     * {@link #length()} and {@link #turns()} when one is found within the budget.
     *
     * @param straight straight-line distance of the two ends in blocks; the longest path searched is derived from it
     */
    public boolean find(OcclusionRay.Solids solids, int lx, int ly, int lz, int sx, int sy, int sz, double straight) {
        length = 0;
        turns = 0;
        expansions = 0;
        if (lx == sx && ly == sy && lz == sz) {
            return true;
        }
        int minX = Math.min(lx, sx) - MARGIN;
        int minY = Math.min(ly, sy) - MARGIN;
        int minZ = Math.min(lz, sz) - MARGIN;
        dimX = Math.max(lx, sx) + MARGIN - minX + 1;
        dimY = Math.max(ly, sy) + MARGIN - minY + 1;
        dimZ = Math.max(lz, sz) + MARGIN - minZ + 1;
        if (dimX > MAX_DIM || dimY > MAX_DIM || dimZ > MAX_DIM) {
            return false;
        }
        ox = minX;
        oy = minY;
        oz = minZ;
        ny = dimY;
        nz = dimZ;
        int maxLength = (int) Math.ceil(2.0 * straight) + EXTRA_LENGTH;
        if (++generation == Integer.MAX_VALUE) {
            java.util.Arrays.fill(seen, 0);
            java.util.Arrays.fill(closed, 0);
            generation = 1;
        }
        int start = index(lx, ly, lz);
        seen[start] = generation;
        cost[start] = 0;
        came[start] = -1;
        heapSize = 0;
        push(manhattan(lx, ly, lz, sx, sy, sz) * STEP, start);
        while (heapSize > 0) {
            int cell = pop();
            if (closed[cell] == generation) {
                continue;
            }
            closed[cell] = generation;
            if (++expansions > MAX_EXPANSIONS) {
                return false;
            }
            int z = cell % nz;
            int rest = cell / nz;
            int y = rest % ny;
            int x = rest / ny;
            int g = cost[cell];
            int heading = came[cell];
            for (int d = 0; d < 6; d++) {
                int cx = x + DX[d];
                int cy = y + DY[d];
                int cz = z + DZ[d];
                if (cx < 0 || cy < 0 || cz < 0 || cx >= dimX || cy >= dimY || cz >= dimZ) {
                    continue;
                }
                int wx = cx + ox;
                int wy = cy + oy;
                int wz = cz + oz;
                if (wx == sx && wy == sy && wz == sz) {
                    int total = g + STEP + (heading >= 0 && heading != d ? 1 : 0);
                    length = total / STEP;
                    turns = total % STEP;
                    return length <= maxLength;
                }
                int next = (cx * ny + cy) * nz + cz;
                int ng = g + STEP + (heading >= 0 && heading != d ? 1 : 0);
                if (closed[next] == generation || (seen[next] == generation && cost[next] <= ng)) {
                    continue;
                }
                int f = ng + manhattan(wx, wy, wz, sx, sy, sz) * STEP;
                if (f / STEP > maxLength || solids.blocksSound(wx, wy, wz)) {
                    continue;
                }
                if (heapSize >= HEAP_CAPACITY) {
                    return false;
                }
                seen[next] = generation;
                cost[next] = ng;
                came[next] = (byte) d;
                push(f, next);
            }
        }
        return false;
    }

    private int index(int wx, int wy, int wz) {
        return ((wx - ox) * ny + (wy - oy)) * nz + (wz - oz);
    }

    private static int manhattan(int ax, int ay, int az, int bx, int by, int bz) {
        return Math.abs(ax - bx) + Math.abs(ay - by) + Math.abs(az - bz);
    }

    // ---------------------------------------------------------------------------------------------- binary heap

    private void push(int f, int cell) {
        long key = ((long) f << 32) | cell;
        int i = heapSize++;
        while (i > 0) {
            int parent = (i - 1) >>> 1;
            if (heap[parent] <= key) {
                break;
            }
            heap[i] = heap[parent];
            i = parent;
        }
        heap[i] = key;
    }

    private int pop() {
        long top = heap[0];
        long last = heap[--heapSize];
        int i = 0;
        int half = heapSize >>> 1;
        while (i < half) {
            int child = 2 * i + 1;
            if (child + 1 < heapSize && heap[child + 1] < heap[child]) {
                child++;
            }
            if (last <= heap[child]) {
                break;
            }
            heap[i] = heap[child];
            i = child;
        }
        if (heapSize > 0) {
            heap[i] = last;
        }
        return (int) top;
    }
}
