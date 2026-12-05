package net.acousticarchitect.client.ui;

/**
 * The geometry of the top-down sound cone diagram ({@link AAConeDiagram}). The diagram is a map seen from above with
 * north (-Z) at the top, so a Minecraft yaw of 0 (south, +Z) points down the screen, -90 (east, +X) right, 90 (west)
 * left and 180 (north) up: the same convention as {@code Directivity.directionFor}. No Minecraft classes.
 */
public final class ConeMath {
    /** Degrees between two rim points of a wedge. */
    public static final int SEGMENT_DEGREES = 15;
    /** The most points {@link #wedge} writes (a full circle): size a buffer as twice this. */
    public static final int MAX_POINTS = 360 / SEGMENT_DEGREES + 1;

    private ConeMath() {
    }

    /** Screen x of the point {@code radius} from {@code cx} along a yaw. */
    public static float rimX(float yaw, float radius, float cx) {
        return cx - (float) Math.sin(Math.toRadians(yaw)) * radius;
    }

    /** Screen y of the point {@code radius} from {@code cy} along a yaw. */
    public static float rimY(float yaw, float radius, float cy) {
        return cy + (float) Math.cos(Math.toRadians(yaw)) * radius;
    }

    /** The yaw (-180 exclusive .. 180 inclusive) that points from the centre toward the screen offset (dx, dy). */
    public static float yawAt(double dx, double dy) {
        if (dx == 0.0 && dy == 0.0) {
            return 0f;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dy));
        return yaw <= -180f ? 180f : yaw;
    }

    /** {@code degrees} rounded to a multiple of {@code step} and wrapped into -180 exclusive .. 180 inclusive. */
    public static float snapYaw(float degrees, float step) {
        float snapped = Math.round(degrees / step) * step;
        snapped %= 360f;
        if (snapped > 180f) {
            snapped -= 360f;
        } else if (snapped <= -180f) {
            snapped += 360f;
        }
        return snapped;
    }

    /**
     * Writes the rim of a wedge {@code angle} degrees wide (0..360) centred on {@code yaw} into {@code out} as x, y
     * pairs, one point every {@link #SEGMENT_DEGREES} or less. Allocation-free.
     *
     * @return the number of points (at least 2; consecutive points and the centre make the wedge's triangles)
     */
    public static int wedge(float yaw, float angle, float radius, float cx, float cy, float[] out) {
        float a = Math.max(0f, Math.min(360f, angle));
        int segments = Math.max(1, (int) Math.ceil(a / SEGMENT_DEGREES));
        segments = Math.min(segments, Math.min(MAX_POINTS, out.length / 2) - 1);
        float from = yaw - a * 0.5f;
        for (int i = 0; i <= segments; i++) {
            float at = from + a * i / segments;
            out[i * 2] = rimX(at, radius, cx);
            out[i * 2 + 1] = rimY(at, radius, cy);
        }
        return segments + 1;
    }
}
