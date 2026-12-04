package net.acousticarchitect.client.render;

import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.world.phys.AABB;

/**
 * Cached overlay geometry of one zone. Vertices are relative to {@link #originX()}, {@link #originY()},
 * {@link #originZ()} (kept as doubles so far-away zones keep their precision when the camera offset is applied).
 * Rebuilt only by {@link #rebuild}, never per frame.
 */
public final class ZoneMesh {
    final OverlayVertices lines = new OverlayVertices();
    final OverlayVertices faces = new OverlayVertices();
    private AcousticZone zone;
    private long revision = Long.MIN_VALUE;
    private double originX;
    private double originY;
    private double originZ;
    private AABB bounds = new AABB(0, 0, 0, 0, 0, 0);

    /** True if this mesh was built from exactly this zone object at this cache revision. */
    boolean isCurrent(AcousticZone candidate, long candidateRevision) {
        return zone == candidate && revision == candidateRevision;
    }

    /**
     * Regenerates the geometry for a zone. Zone records are immutable, so a changed zone is always a new object; the
     * identity check in {@link #isCurrent} therefore stands in for comparing a zone hash.
     */
    void rebuild(AcousticZone newZone, long newRevision) {
        zone = newZone;
        revision = newRevision;
        lines.clear();
        faces.clear();
        ZoneShape shape = newZone.shape();
        if (shape instanceof ZoneShape.Box) {
            originX = shape.minX();
            originY = shape.minY();
            originZ = shape.minZ();
            float sx = shape.maxX() - shape.minX() + 1F;
            float sy = shape.maxY() - shape.minY() + 1F;
            float sz = shape.maxZ() - shape.minZ() + 1F;
            OverlayGeometry.boxEdges(lines, 0F, 0F, 0F, sx, sy, sz);
            OverlayGeometry.boxFaces(faces, 0F, 0F, 0F, sx, sy, sz);
        } else if (shape instanceof ZoneShape.Sphere sphere) {
            originX = sphere.center().x;
            originY = sphere.center().y;
            originZ = sphere.center().z;
            OverlayGeometry.sphereLines(lines, sphere.radius());
        } else if (shape instanceof ZoneShape.Cylinder cylinder) {
            originX = cylinder.center().x;
            originY = 0.0;
            originZ = cylinder.center().z;
            OverlayGeometry.cylinderLines(lines, cylinder.radius(), cylinder.bottomY(), cylinder.topY());
        } else if (shape instanceof ZoneShape.FloodRoom room) {
            originX = room.minX();
            originY = room.minY();
            originZ = room.minZ();
            OverlayGeometry.floodFaces(faces, room);
        }
        bounds = new AABB(shape.minX(), shape.minY(), shape.minZ(),
                shape.maxX() + 1.0, shape.maxY() + 1.0, shape.maxZ() + 1.0);
    }

    public AcousticZone zone() {
        return zone;
    }

    public OverlayVertices lines() {
        return lines;
    }

    public OverlayVertices faces() {
        return faces;
    }

    public double originX() {
        return originX;
    }

    public double originY() {
        return originY;
    }

    public double originZ() {
        return originZ;
    }

    /** Cached world-space box used for frustum culling. */
    public AABB bounds() {
        return bounds;
    }
}
