package net.acousticarchitect.client.ui;

import net.acousticarchitect.core.zone.Falloff;

/**
 * The arithmetic of the falloff curve editor ({@link AAFalloffGraph}): where a distance and a gain land in the plot,
 * what distance a dragged end point means, and the curve as one pixel row per plot column. No Minecraft classes.
 *
 * <p>The x axis runs from 0 to an {@link #axisMax axis maximum} that is the next power of two with some room past
 * the attenuation distance, so the curve fills a good part of the plot at 8 blocks as well as at 128 and its end
 * point always has room to be dragged outward. The axis holds still during a drag and is chosen again on release.
 */
public final class FalloffGraphMath {
    /** The attenuation distance range of zones and bindings. */
    public static final float MIN_DISTANCE = 4f, MAX_DISTANCE = 128f;
    /** How close (in pixels, horizontally) a press must be to the end point to grab it. */
    public static final int HANDLE_REACH = 5;

    private FalloffGraphMath() {
    }

    /** The distance at the right edge of the plot for an attenuation distance: 8, 16, 32, 64 or 128. */
    public static float axisMax(float distance) {
        float wanted = Math.min(MAX_DISTANCE, distance * 1.25f);
        float axis = 8f;
        while (axis < wanted) {
            axis *= 2f;
        }
        return axis;
    }

    /** The plot column (0..{@code plotW - 1}) of a distance. */
    public static int columnOf(float distance, float axisMax, int plotW) {
        float t = Math.max(0f, Math.min(1f, distance / axisMax));
        return Math.round(t * (plotW - 1));
    }

    /** The distance at a plot column's left edge. */
    public static float distanceOfColumn(int column, float axisMax, int plotW) {
        return plotW <= 1 ? 0f : column * axisMax / (plotW - 1);
    }

    /** The plot row (0 = full gain at the top, {@code plotH - 1} = silence at the bottom) of a gain. */
    public static int rowOf(float gain, int plotH) {
        float g = Math.max(0f, Math.min(1f, gain));
        return Math.round((1f - g) * (plotH - 1));
    }

    /**
     * The attenuation distance for the end point dragged to {@code mouseX}: whole blocks, within
     * {@link #MIN_DISTANCE}..{@link #MAX_DISTANCE} and never past the axis.
     *
     * @param plotX the screen x of plot column 0
     */
    public static float distanceAt(double mouseX, int plotX, float axisMax, int plotW) {
        double t = plotW <= 1 ? 0.0 : (mouseX - plotX) / (plotW - 1);
        float d = Math.round((float) (Math.max(0.0, Math.min(1.0, t)) * axisMax));
        return Math.max(MIN_DISTANCE, Math.min(Math.min(MAX_DISTANCE, axisMax), d));
    }

    /** True if a press at {@code mouseX} grabs the end point drawn at screen x {@code handleX}. */
    public static boolean grabsHandle(double mouseX, int handleX) {
        return Math.abs(mouseX - handleX) <= HANDLE_REACH;
    }

    /**
     * Writes the curve into {@code rows}: {@code rows[c]} is the plot row of the gain at column {@code c}. Columns
     * past the attenuation distance sit on the bottom row (silence). Allocation-free.
     *
     * @return the column of the curve's end point (where the gain reaches 0)
     */
    public static int curve(Falloff falloff, float distance, float axisMax, int plotW, int plotH, int[] rows) {
        int n = Math.min(plotW, rows.length);
        for (int c = 0; c < n; c++) {
            rows[c] = rowOf(falloff.gainAt(distanceOfColumn(c, axisMax, plotW), distance), plotH);
        }
        int end = Math.min(n - 1, columnOf(distance, axisMax, plotW));
        if (end >= 0) {
            rows[end] = plotH - 1;
        }
        return end;
    }

    /** The preset {@code steps} places after {@code falloff}, wrapping around (negative steps go back). */
    public static Falloff cycle(Falloff falloff, int steps) {
        Falloff[] all = Falloff.values();
        return all[Math.floorMod(falloff.ordinal() + steps, all.length)];
    }
}
