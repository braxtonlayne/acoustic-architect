package net.acousticarchitect.tutorial;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * The animation state of one step of a chapter: which blocks stand where (and how far through their drop-in or
 * removal they are), which visuals are on screen and how faded, and where the camera is, for any time in the step.
 *
 * <p>{@link #enter} does all the work once per step change: it replays every earlier step to find the blocks, kept
 * visuals and camera the step starts with, then lays the step's own actions out in arrays. The per-frame queries
 * ({@link #cellSpec}, {@link #cellScale}, {@link #visualAlpha}, {@link #yaw}...) only read those arrays and allocate
 * nothing. No game classes, so tests walk every shipped chapter through it.
 */
public final class SceneTimeline {
    /** Ticks a placed block takes to drop in. */
    public static final float DROP_TICKS = 8f;
    /** Ticks a removed block takes to shrink away. */
    public static final float SHRINK_TICKS = 5f;
    /** Ticks a visual takes to fade in or out. */
    public static final float FADE_TICKS = 5f;
    /** Blocks above its place a dropping block starts. */
    public static final float DROP_HEIGHT = 1.25f;
    public static final int DEFAULT_CAMERA_TICKS = 20;
    private static final float FOREVER = 1.0e9f;

    private static final class Cell {
        int x, y, z;
        /** Segment i holds from times[i] until times[i + 1]; specs[i] null means no block. times[0] is "always". */
        float[] times = new float[2];
        BlockSpec[] specs = new BlockSpec[2];
        int n;

        void add(float time, @Nullable BlockSpec spec) {
            if (n == times.length) {
                times = java.util.Arrays.copyOf(times, n * 2);
                specs = java.util.Arrays.copyOf(specs, n * 2);
            }
            times[n] = time;
            specs[n++] = spec;
        }

        @Nullable
        BlockSpec last() {
            return specs[n - 1];
        }
    }

    private Cell[] cells = new Cell[0];
    private int cellCount;

    private TutorialAction[] visuals = new TutorialAction[8];
    private float[] visualStart = new float[8];
    private float[] visualEnd = new float[8];
    private int visualCount;

    private TutorialAction[] cameraMoves = new TutorialAction[4];
    private int cameraCount;
    private float baseYaw, basePitch, baseZoom;
    private int stepDuration;

    /** Prepares step {@code stepIndex} of {@code chapter}. Allocates; call on step change only. */
    public void enter(TutorialChapter chapter, int stepIndex) {
        if (stepIndex < 0 || stepIndex >= chapter.steps().size()) {
            throw new IndexOutOfBoundsException("step " + stepIndex + " of " + chapter.steps().size());
        }
        Long2ObjectLinkedOpenHashMap<Cell> map = new Long2ObjectLinkedOpenHashMap<>();
        for (TutorialChapter.Placement p : chapter.scene().blocks()) {
            cell(map, p.x(), p.y(), p.z()).specs[0] = p.spec();
        }
        baseYaw = chapter.scene().yaw();
        basePitch = chapter.scene().pitch();
        baseZoom = chapter.scene().zoom();
        List<TutorialAction> carried = new ArrayList<>();

        // Earlier steps, played to their end.
        for (int s = 0; s < stepIndex; s++) {
            for (TutorialAction a : sorted(chapter.steps().get(s).actions())) {
                switch (a.type) {
                    case PLACE -> cell(map, a.blockX(), a.blockY(), a.blockZ()).specs[0] = a.block;
                    case REMOVE -> cell(map, a.blockX(), a.blockY(), a.blockZ()).specs[0] = null;
                    case BLOCKSTATE -> {
                        Cell c = cell(map, a.blockX(), a.blockY(), a.blockZ());
                        c.specs[0] = c.specs[0] == null ? null : c.specs[0].with(a.state);
                    }
                    case CAMERA -> {
                        baseYaw = Float.isNaN(a.yaw) ? baseYaw : a.yaw;
                        basePitch = Float.isNaN(a.pitch) ? basePitch : a.pitch;
                        baseZoom = Float.isNaN(a.zoom) ? baseZoom : a.zoom;
                    }
                    case CLEAR -> carried.removeIf(k -> a.target.equals(k.id));
                    default -> {
                        if (a.keep) {
                            carried.add(a);
                        }
                    }
                }
            }
        }

        // This step.
        TutorialChapter.Step step = chapter.steps().get(stepIndex);
        stepDuration = step.duration();
        visualCount = 0;
        cameraCount = 0;
        for (TutorialAction k : carried) {
            addVisual(k, -FOREVER, FOREVER);
        }
        for (TutorialAction a : sorted(step.actions())) {
            switch (a.type) {
                case PLACE -> cell(map, a.blockX(), a.blockY(), a.blockZ()).add(a.at, a.block);
                case REMOVE -> cell(map, a.blockX(), a.blockY(), a.blockZ()).add(a.at, null);
                case BLOCKSTATE -> {
                    Cell c = cell(map, a.blockX(), a.blockY(), a.blockZ());
                    c.add(a.at, c.last() == null ? null : c.last().with(a.state));
                }
                case CAMERA -> {
                    if (cameraCount == cameraMoves.length) {
                        cameraMoves = java.util.Arrays.copyOf(cameraMoves, cameraCount * 2);
                    }
                    cameraMoves[cameraCount++] = a;
                }
                case CLEAR -> {
                    for (int i = 0; i < visualCount; i++) {
                        if (a.target.equals(visuals[i].id) && visualEnd[i] >= FOREVER) {
                            visualEnd[i] = a.at + FADE_TICKS;
                        }
                    }
                }
                default -> addVisual(a, a.at, a.duration < 0 ? FOREVER : a.at + a.duration);
            }
        }

        cellCount = 0;
        if (cells.length < map.size()) {
            cells = new Cell[map.size()];
        }
        for (Cell c : map.values()) {
            boolean any = false;
            for (int i = 0; i < c.n; i++) {
                any |= c.specs[i] != null;
            }
            if (any) {
                cells[cellCount++] = c;
            }
        }
    }

    private static Cell cell(Long2ObjectLinkedOpenHashMap<Cell> map, int x, int y, int z) {
        long key = TutorialParser.key(x, y, z);
        Cell c = map.get(key);
        if (c == null) {
            c = new Cell();
            c.x = x;
            c.y = y;
            c.z = z;
            c.times[0] = -FOREVER;
            c.n = 1;
            map.put(key, c);
        }
        return c;
    }

    /** A step's actions in time order (stable, so equal times keep file order). */
    private static List<TutorialAction> sorted(List<TutorialAction> actions) {
        List<TutorialAction> out = new ArrayList<>(actions);
        out.sort((a, b) -> Integer.compare(a.at, b.at));
        return out;
    }

    private void addVisual(TutorialAction a, float start, float end) {
        if (visualCount == visuals.length) {
            visuals = java.util.Arrays.copyOf(visuals, visualCount * 2);
            visualStart = java.util.Arrays.copyOf(visualStart, visualCount * 2);
            visualEnd = java.util.Arrays.copyOf(visualEnd, visualCount * 2);
        }
        visuals[visualCount] = a;
        visualStart[visualCount] = start;
        visualEnd[visualCount++] = end;
    }

    // ---- per-frame queries: no allocation -------------------------------------------------------------------------

    public int stepDuration() {
        return stepDuration;
    }

    public int cellCount() {
        return cellCount;
    }

    public int cellX(int i) {
        return cells[i].x;
    }

    public int cellY(int i) {
        return cells[i].y;
    }

    public int cellZ(int i) {
        return cells[i].z;
    }

    private static int segment(Cell c, float time) {
        int k = 0;
        for (int i = 1; i < c.n && c.times[i] <= time; i++) {
            k = i;
        }
        return k;
    }

    /** The block to draw in cell {@code i} at {@code time}: a block being removed is still drawn while it shrinks. */
    @Nullable
    public BlockSpec cellSpec(int i, float time) {
        Cell c = cells[i];
        int k = segment(c, time);
        BlockSpec now = c.specs[k];
        if (now == null && k > 0 && time - c.times[k] < SHRINK_TICKS) {
            return c.specs[k - 1];
        }
        return now;
    }

    /** Size of the cell's block, 0..1: below 1 only while it shrinks away. */
    public float cellScale(int i, float time) {
        Cell c = cells[i];
        int k = segment(c, time);
        if (c.specs[k] == null && k > 0) {
            return Math.max(0f, 1f - (time - c.times[k]) / SHRINK_TICKS);
        }
        return 1f;
    }

    /** How far above its place the cell's block is, in blocks: above 0 only while it drops in. */
    public float cellDrop(int i, float time) {
        Cell c = cells[i];
        int k = segment(c, time);
        if (k > 0 && c.specs[k] != null && c.specs[k - 1] == null) {
            float t = Math.min(1f, (time - c.times[k]) / DROP_TICKS);
            return DROP_HEIGHT * (1f - easeOut(t));
        }
        return 0f;
    }

    public int visualCount() {
        return visualCount;
    }

    public TutorialAction visual(int i) {
        return visuals[i];
    }

    /** Opacity of visual {@code i} at {@code time}, 0..1: it fades in when it starts and out before it ends. */
    public float visualAlpha(int i, float time) {
        float in = (time - visualStart[i]) / FADE_TICKS;
        float out = (visualEnd[i] - time) / FADE_TICKS;
        return Math.max(0f, Math.min(1f, Math.min(in, out)));
    }

    /** Ticks since visual {@code i} started; for a visual carried over from an earlier step, since this step did. */
    public float visualAge(int i, float time) {
        return visualStart[i] <= -FOREVER ? time + 1000f : time - visualStart[i];
    }

    /** 0..1 through visual {@code i}'s life when it has a fixed length ({@code for}); otherwise through the step. */
    public float visualProgress(int i, float time) {
        float start = Math.max(0f, visualStart[i]);
        float end = visualEnd[i] >= FOREVER ? stepDuration : visualEnd[i];
        return end <= start ? 1f : Math.max(0f, Math.min(1f, (time - start) / (end - start)));
    }

    public float yaw(float time) {
        float v = baseYaw;
        for (int i = 0; i < cameraCount; i++) {
            TutorialAction a = cameraMoves[i];
            if (!Float.isNaN(a.yaw)) {
                v += (a.yaw - v) * moved(a, time);
            }
        }
        return v;
    }

    public float pitch(float time) {
        float v = basePitch;
        for (int i = 0; i < cameraCount; i++) {
            TutorialAction a = cameraMoves[i];
            if (!Float.isNaN(a.pitch)) {
                v += (a.pitch - v) * moved(a, time);
            }
        }
        return v;
    }

    public float zoom(float time) {
        float v = baseZoom;
        for (int i = 0; i < cameraCount; i++) {
            TutorialAction a = cameraMoves[i];
            if (!Float.isNaN(a.zoom)) {
                v += (a.zoom - v) * moved(a, time);
            }
        }
        return v;
    }

    private static float moved(TutorialAction a, float time) {
        int length = a.duration < 0 ? DEFAULT_CAMERA_TICKS : a.duration;
        float t = Math.max(0f, Math.min(1f, (time - a.at) / length));
        return t * t * (3f - 2f * t);
    }

    /** Decelerating ease, 0..1. */
    public static float easeOut(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }
}
