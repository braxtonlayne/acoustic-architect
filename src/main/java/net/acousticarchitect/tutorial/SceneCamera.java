package net.acousticarchitect.tutorial;

/**
 * Projects scene points (block units) to screen pixels for the tutorial viewport: an orthographic view turned by
 * {@code yaw} around the vertical axis and tipped down by {@code pitch}, looking at the centre of the stage. It is
 * the same transform the screen gives the block renderer, so 2D overlays (outlines, callouts) land on the 3D scene.
 * Mutable and reused; {@link #project} writes {@link #sx}/{@link #sy}/{@link #depth} and allocates nothing.
 */
public final class SceneCamera {
    /** Height of the point the camera looks at, in blocks above the floor's underside. */
    public static final float LOOK_AT_Y = 1.75f;

    private float cx, cy, scale, centre;
    private float cosYaw, sinYaw, cosPitch, sinPitch;
    private float yawDegrees, pitchDegrees;

    /** Screen x and y of the last projected point. */
    public float sx, sy;
    /** How near the last projected point is (larger is nearer the viewer), in pixels. */
    public float depth;

    /**
     * @param viewX,viewY,viewW,viewH the viewport in GUI pixels
     * @param size the stage's floor size in blocks
     * @param zoom 1 fits the whole stage
     */
    public void set(int viewX, int viewY, int viewW, int viewH, int size, float yaw, float pitch, float zoom) {
        cx = viewX + viewW * 0.5f;
        cy = viewY + viewH * 0.5f;
        centre = size * 0.5f;
        scale = fitScale(viewW, viewH, size) * zoom;
        yawDegrees = yaw;
        pitchDegrees = pitch;
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        cosYaw = (float) Math.cos(y);
        sinYaw = (float) Math.sin(y);
        cosPitch = (float) Math.cos(p);
        sinPitch = (float) Math.sin(p);
    }

    /** Pixels per block at zoom 1: the stage's diagonal fits the width and a few blocks of height fit above it. */
    public static float fitScale(int viewW, int viewH, int size) {
        float byWidth = viewW / (size * 1.5f);
        float byHeight = viewH / (size * 0.74f + 2.8f);

        return Math.max(4f, Math.min(byWidth, byHeight));
    }

    public void project(float x, float y, float z) {
        float dx = x - centre, dy = y - LOOK_AT_Y, dz = z - centre;
        float rx = cosYaw * dx + sinYaw * dz;
        float rz = -sinYaw * dx + cosYaw * dz;
        float ry = cosPitch * dy - sinPitch * rz;
        sx = cx + scale * rx;
        sy = cy - scale * ry;
        depth = scale * (sinPitch * dy + cosPitch * rz);
    }

    public float scale() {
        return scale;
    }

    public float centerX() {
        return cx;
    }

    public float centerY() {
        return cy;
    }

    public float centre() {
        return centre;
    }

    public float yawDegrees() {
        return yawDegrees;
    }

    public float pitchDegrees() {
        return pitchDegrees;
    }
}
