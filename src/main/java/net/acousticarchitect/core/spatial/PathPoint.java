package net.acousticarchitect.core.spatial;

/** One corner of a {@link MotionPath}, in blocks relative to the owner's anchor. */
public record PathPoint(float x, float y, float z) {
    public static final PathPoint ORIGIN = new PathPoint(0f, 0f, 0f);
}
