package net.acousticarchitect.server.sync;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.spatial.ChunkSpatialIndex;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.BindingRemove;
import net.acousticarchitect.network.s2c.BindingUpsert;
import net.acousticarchitect.network.s2c.ChunkAcousticData;
import net.acousticarchitect.network.s2c.EntityBindingsSync;
import net.acousticarchitect.network.s2c.WorldBindingsSync;
import net.acousticarchitect.network.s2c.ZoneRemove;
import net.acousticarchitect.network.s2c.ZoneUpsert;
import net.acousticarchitect.server.AcousticSavedData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/**
 * Sends zones and bindings to the players that need them: full chunk contents when a player starts tracking a
 * chunk, and deltas on every edit, only to players tracking a chunk the entry touches. Entity-UUID, entity-rule and
 * world event bindings are not located in a chunk; they go to every player in the dimension.
 */
public final class ZoneSync {
    private ZoneSync() {
    }

    // ---- full sync ----

    /** Sends one chunk's zones and block bindings to a player; sends nothing if the chunk has no data. */
    public static void sendChunk(ServerPlayer player, AcousticSavedData data, long chunkKey) {
        ChunkSpatialIndex<AcousticZone> zoneIndex = data.zones();
        List<AcousticZone> zones = new ArrayList<>(zoneIndex.bucket(chunkKey));
        List<AcousticBinding> bindings = new ArrayList<>();
        data.bindings().forEachInChunk(chunkKey, bindings::add);
        if (zones.isEmpty() && bindings.isEmpty()) {
            return;
        }
        int zoneCut = Math.min(zones.size(), ChunkAcousticData.MAX_ZONES);
        int bindingCut = Math.min(bindings.size(), ChunkAcousticData.MAX_BINDINGS);
        AANetwork.sendTo(player, new ChunkAcousticData(chunkKey, zones.subList(0, zoneCut),
                bindings.subList(0, bindingCut)));
        for (int i = zoneCut; i < zones.size(); i++) {
            AANetwork.sendTo(player, new ZoneUpsert(zones.get(i)));
        }
        for (int i = bindingCut; i < bindings.size(); i++) {
            AANetwork.sendTo(player, new BindingUpsert(bindings.get(i)));
        }
    }

    /** Sends every entity-UUID and entity-rule binding of the dimension (replacing what the client had). */
    public static void sendEntityBindings(ServerPlayer player, AcousticSavedData data) {
        List<AcousticBinding> all = new ArrayList<>();
        for (AcousticBinding b : data.bindings().values()) {
            if (b.target() instanceof BindingTarget.Entity || b.target() instanceof BindingTarget.EntityRule) {
                all.add(b);
            }
        }
        if (all.isEmpty()) {
            AANetwork.sendTo(player, new EntityBindingsSync(true, List.of()));
            return;
        }
        for (int from = 0; from < all.size(); from += EntityBindingsSync.MAX_BINDINGS) {
            int to = Math.min(all.size(), from + EntityBindingsSync.MAX_BINDINGS);
            AANetwork.sendTo(player, new EntityBindingsSync(from == 0, all.subList(from, to)));
        }
    }

    /** Sends every world event binding of the dimension (replacing what the client had). */
    public static void sendWorldBindings(ServerPlayer player, AcousticSavedData data) {
        List<AcousticBinding> all = data.bindings().worldBindings();
        if (all.isEmpty()) {
            AANetwork.sendTo(player, new WorldBindingsSync(true, List.of()));
            return;
        }
        for (int from = 0; from < all.size(); from += WorldBindingsSync.MAX_BINDINGS) {
            int to = Math.min(all.size(), from + WorldBindingsSync.MAX_BINDINGS);
            AANetwork.sendTo(player, new WorldBindingsSync(from == 0, all.subList(from, to)));
        }
    }

    // ---- deltas ----

    /**
     * A zone was created or edited. Players tracking its new chunks get the zone; players that only tracked its old
     * chunks (the shape moved away from them) get a removal.
     */
    public static void zoneUpserted(ServerLevel level, @Nullable ZoneShape oldShape, AcousticZone zone) {
        ReferenceOpenHashSet<ServerPlayer> now = trackers(level, zone.shape());
        ZoneUpsert upsert = new ZoneUpsert(zone);
        for (ServerPlayer p : now) {
            AANetwork.sendTo(p, upsert);
        }
        if (oldShape != null) {
            ReferenceOpenHashSet<ServerPlayer> before = trackers(level, oldShape);
            before.removeAll(now);
            ZoneRemove remove = new ZoneRemove(zone.id());
            for (ServerPlayer p : before) {
                AANetwork.sendTo(p, remove);
            }
        }
    }

    public static void zoneRemoved(ServerLevel level, AcousticZone zone) {
        ZoneRemove remove = new ZoneRemove(zone.id());
        for (ServerPlayer p : trackers(level, zone.shape())) {
            AANetwork.sendTo(p, remove);
        }
    }

    /** A binding was created or edited ({@code old} is the previous version, or null for a new binding). */
    public static void bindingUpserted(ServerLevel level, @Nullable AcousticBinding old, AcousticBinding binding) {
        BindingUpsert upsert = new BindingUpsert(binding);
        if (binding.target() instanceof BindingTarget.Block block) {
            ReferenceOpenHashSet<ServerPlayer> now = chunkTrackers(level, block.chunkKey());
            for (ServerPlayer p : now) {
                AANetwork.sendTo(p, upsert);
            }
            if (old != null && old.target() instanceof BindingTarget.Block oldBlock
                    && oldBlock.chunkKey() != block.chunkKey()) {
                ReferenceOpenHashSet<ServerPlayer> before = chunkTrackers(level, oldBlock.chunkKey());
                before.removeAll(now);
                BindingRemove remove = new BindingRemove(binding.id());
                for (ServerPlayer p : before) {
                    AANetwork.sendTo(p, remove);
                }
            } else if (old != null && !(old.target() instanceof BindingTarget.Block)) {
                BindingRemove remove = new BindingRemove(binding.id());
                for (ServerPlayer p : level.players()) {
                    if (!now.contains(p)) {
                        AANetwork.sendTo(p, remove);
                    }
                }
            }
        } else {
            for (ServerPlayer p : level.players()) {
                AANetwork.sendTo(p, upsert);
            }
        }
    }

    public static void bindingRemoved(ServerLevel level, AcousticBinding binding) {
        BindingRemove remove = new BindingRemove(binding.id());
        if (binding.target() instanceof BindingTarget.Block block) {
            for (ServerPlayer p : chunkTrackers(level, block.chunkKey())) {
                AANetwork.sendTo(p, remove);
            }
        } else {
            for (ServerPlayer p : level.players()) {
                AANetwork.sendTo(p, remove);
            }
        }
    }

    // ---- tracking ----

    /** Players tracking one chunk column, each once. */
    public static ReferenceOpenHashSet<ServerPlayer> chunkTrackers(ServerLevel level, long chunkKey) {
        ReferenceOpenHashSet<ServerPlayer> out = new ReferenceOpenHashSet<>();
        out.addAll(level.getChunkSource().chunkMap.getPlayers(new ChunkPos(chunkKey), false));
        return out;
    }

    /** Players tracking at least one chunk column the shape's bounds touch, each once. */
    public static ReferenceOpenHashSet<ServerPlayer> trackers(ServerLevel level, ZoneShape shape) {
        ReferenceOpenHashSet<ServerPlayer> out = new ReferenceOpenHashSet<>();
        int cx0 = shape.minX() >> 4;
        int cx1 = shape.maxX() >> 4;
        int cz0 = shape.minZ() >> 4;
        int cz1 = shape.maxZ() >> 4;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                out.addAll(level.getChunkSource().chunkMap.getPlayers(new ChunkPos(cx, cz), false));
            }
        }
        return out;
    }
}
