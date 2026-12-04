package net.acousticarchitect.client.render;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.Iterator;
import java.util.UUID;
import net.acousticarchitect.core.spatial.ChunkSpatialIndex;
import net.acousticarchitect.core.zone.AcousticZone;

/**
 * Overlay meshes keyed by zone id. A lookup is one primitive-hash probe plus an identity and revision check; a mesh is
 * rebuilt only when its zone object or the client cache revision has changed. Client thread only.
 */
public final class ZoneMeshCache {
    private final Object2ObjectOpenHashMap<UUID, ZoneMesh> meshes = new Object2ObjectOpenHashMap<>();

    /**
     * The up-to-date mesh for a zone. Allocates only the first time a zone is seen, and when a zone or the revision
     * has changed.
     */
    public ZoneMesh meshFor(AcousticZone zone, long revision) {
        ZoneMesh mesh = meshes.get(zone.id());
        if (mesh == null) {
            mesh = new ZoneMesh();
            meshes.put(zone.id(), mesh);
        }
        if (!mesh.isCurrent(zone, revision)) {
            mesh.rebuild(zone, revision);
        }
        return mesh;
    }

    /** Drops meshes for zones no longer present in the live index. */
    public void prune(ChunkSpatialIndex<AcousticZone> live) {
        Iterator<UUID> ids = meshes.keySet().iterator();
        while (ids.hasNext()) {
            if (live.get(ids.next()) == null) {
                ids.remove();
            }
        }
    }

    public int size() {
        return meshes.size();
    }

    public void clear() {
        meshes.clear();
    }
}
