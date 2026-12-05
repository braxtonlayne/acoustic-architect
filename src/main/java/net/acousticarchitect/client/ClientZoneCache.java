package net.acousticarchitect.client;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.core.spatial.ChunkSpatialIndex;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Client-side mirror of the zones and bindings in the chunks the server has sent for the current dimension.
 *
 * <p>Fed only by the network handlers ({@link #acceptChunk}, {@link #putZone}, ...); read by the presence tracker,
 * the mixer, the vanilla-mute mixin and the world overlay. A zone spanning several chunks arrives once per chunk; it is
 * kept while at least one of those chunks is loaded. Client thread only (not thread-safe).
 */
public final class ClientZoneCache {
    private static final ClientZoneCache INSTANCE = new ClientZoneCache();
    /** Vanilla sounds within this distance of a muted block position are cancelled (doors, chests, ...). */
    public static final double MUTE_RADIUS = 1.25;
    private static final double MUTE_RADIUS_SQ = MUTE_RADIUS * MUTE_RADIUS;
    /** Categories a zone with {@code muteVanillaSound} silences: all but MASTER and MUSIC. */
    static final int MUTE_ZONE_MASK = AcousticZone.ALL_CATEGORIES_MASK
            & ~(1 << SoundSource.MASTER.ordinal()) & ~(1 << SoundSource.MUSIC.ordinal());

    private final ChunkSpatialIndex<AcousticZone> zones =
            new ChunkSpatialIndex<>(AcousticZone::id, AcousticZone::shape, AcousticZone.PRIORITY_ORDER);
    private final BindingIndex bindings = new BindingIndex();
    /** Disabled zone/binding groups of the current dimension (filled by a group sync; empty = all enabled). */
    private final GroupState groups = new GroupState();
    /** zone id -> chunk keys the zone was received for. */
    private final Object2ObjectOpenHashMap<UUID, LongOpenHashSet> zoneChunks = new Object2ObjectOpenHashMap<>();
    /** chunk key -> zone ids received for it. */
    private final Long2ObjectOpenHashMap<ObjectArrayList<UUID>> chunkZones = new Long2ObjectOpenHashMap<>();
    /** chunk key -> block binding ids received for it (block bindings live in exactly one chunk). */
    private final Long2ObjectOpenHashMap<ObjectArrayList<UUID>> chunkBindings = new Long2ObjectOpenHashMap<>();
    /** chunk key -> positions (BlockPos.asLong) of bindings with muteVanillaSound. */
    private final Long2ObjectOpenHashMap<LongOpenHashSet> mutedByChunk = new Long2ObjectOpenHashMap<>();
    private final ObjectArrayList<AcousticZone> scratch = new ObjectArrayList<>();
    /** Zones that mute vanilla sound: silence zones, and zones with muteVanillaSound. */
    private int silenceZoneCount;
    private long revision;
    private static long muteCancellations;

    private ClientZoneCache() {
    }

    /** Called by the sound-engine mixin each time it cancels a vanilla sound (a plain counter; client thread). */
    public static void noteMuteCancelled() {
        muteCancellations++;
    }

    /** How many vanilla sounds the mute mixin has cancelled since the game started (diagnostics, end-to-end test). */
    public static long muteCancellations() {
        return muteCancellations;
    }

    public static ClientZoneCache get() {
        return INSTANCE;
    }

    public ChunkSpatialIndex<AcousticZone> zones() {
        return zones;
    }

    public BindingIndex bindings() {
        return bindings;
    }

    /**
     * World event bindings of the current dimension (synced whole by {@code WorldBindingsSync}, edited by the usual
     * binding deltas). Live, read-only view; allocation-free.
     */
    public ObjectArrayList<AcousticBinding> worldBindings() {
        return bindings.worldBindings();
    }

    /** Drops every world event binding (the first message of a world binding sync). */
    public void clearWorldBindings() {
        ObjectArrayList<AcousticBinding> world = bindings.worldBindings();
        while (!world.isEmpty()) {
            bindings.remove(world.get(world.size() - 1).id());
        }
        revision++;
    }

    /** Disabled groups of the current dimension; {@link GroupState#isEnabled} is allocation-free. */
    public GroupState groups() {
        return groups;
    }

    /** Increases on every change, so readers can cheaply detect that cached derived data is stale. */
    public long revision() {
        return revision;
    }

    /** Full contents of one chunk, sent when the client starts tracking it. Replaces what was known for that chunk. */
    public void acceptChunk(long chunkKey, List<AcousticZone> chunkZoneList, List<AcousticBinding> chunkBindingList) {
        unloadChunk(chunkKey);
        for (int i = 0; i < chunkZoneList.size(); i++) {
            addZoneForChunk(chunkZoneList.get(i), chunkKey);
        }
        for (int i = 0; i < chunkBindingList.size(); i++) {
            putBinding(chunkBindingList.get(i));
        }
        revision++;
    }

    /** The client stopped tracking a chunk. */
    public void unloadChunk(long chunkKey) {
        ObjectArrayList<UUID> ids = chunkZones.remove(chunkKey);
        if (ids != null) {
            for (int i = 0; i < ids.size(); i++) {
                UUID id = ids.get(i);
                LongOpenHashSet chunks = zoneChunks.get(id);
                if (chunks != null) {
                    chunks.remove(chunkKey);
                    if (chunks.isEmpty()) {
                        zoneChunks.remove(id);
                        dropZone(id);
                    }
                }
            }
        }
        ObjectArrayList<UUID> bindingIds = chunkBindings.remove(chunkKey);
        if (bindingIds != null) {
            for (int i = 0; i < bindingIds.size(); i++) {
                bindings.remove(bindingIds.get(i));
            }
        }
        mutedByChunk.remove(chunkKey);
        revision++;
    }

    /** Delta: a zone was created or edited. Recorded against every chunk its bounds touch. */
    public void putZone(AcousticZone zone) {
        zones.forEachChunkKey(zone, key -> addZoneForChunk(zone, key));
        revision++;
    }

    /** Delta: a zone was deleted. */
    public void removeZone(UUID id) {
        LongOpenHashSet chunks = zoneChunks.remove(id);
        if (chunks != null) {
            for (long key : chunks) {
                ObjectArrayList<UUID> list = chunkZones.get(key);
                if (list != null) {
                    list.remove(id);
                }
            }
        }
        dropZone(id);
        revision++;
    }

    /** Delta or chunk content: a binding was created or edited. */
    public void putBinding(AcousticBinding binding) {
        removeBinding(binding.id());
        bindings.put(binding);
        if (binding.target() instanceof BindingTarget.Block block) {
            long chunkKey = block.chunkKey();
            chunkBindings.computeIfAbsent(chunkKey, k -> new ObjectArrayList<>(2)).add(binding.id());
            if (binding.muteVanillaSound()) {
                mutedByChunk.computeIfAbsent(chunkKey, k -> new LongOpenHashSet(4)).add(block.pos());
            }
        }
        revision++;
    }

    /** Delta: a binding was deleted. */
    public void removeBinding(UUID id) {
        AcousticBinding old = bindings.remove(id);
        if (old != null && old.target() instanceof BindingTarget.Block block) {
            long chunkKey = block.chunkKey();
            ObjectArrayList<UUID> list = chunkBindings.get(chunkKey);
            if (list != null) {
                list.remove(id);
            }
            rebuildMuted(chunkKey);
        }
        revision++;
    }

    /** Logout or dimension change. */
    public void clear() {
        zones.clear();
        bindings.clear();
        zoneChunks.clear();
        chunkZones.clear();
        chunkBindings.clear();
        mutedByChunk.clear();
        silenceZoneCount = 0;
        groups.clear();
        revision++;
    }

    /**
     * True when a vanilla sound at (x, y, z) should be cancelled: it is within {@link #MUTE_RADIUS} of a block whose
     * binding mutes vanilla sound, inside a silence zone that silences the sound's category, or inside a zone with
     * {@code muteVanillaSound} (which mutes every category except music and master: vanilla music is handled by
     * the music ducking instead). Allocation-free.
     *
     * @param soundSourceOrdinal {@code SoundSource#ordinal()} of the sound
     */
    public boolean shouldMuteVanilla(double x, double y, double z, int soundSourceOrdinal) {
        if (!mutedByChunk.isEmpty()) {
            int bx0 = Mth.floor(x - MUTE_RADIUS);
            int bx1 = Mth.floor(x + MUTE_RADIUS);
            int by0 = Mth.floor(y - MUTE_RADIUS);
            int by1 = Mth.floor(y + MUTE_RADIUS);
            int bz0 = Mth.floor(z - MUTE_RADIUS);
            int bz1 = Mth.floor(z + MUTE_RADIUS);
            for (int bx = bx0; bx <= bx1; bx++) {
                for (int bz = bz0; bz <= bz1; bz++) {
                    LongOpenHashSet muted = mutedByChunk.get(net.minecraft.world.level.ChunkPos.asLong(bx >> 4, bz >> 4));
                    if (muted == null) {
                        continue;
                    }
                    for (int by = by0; by <= by1; by++) {
                        if (muted.contains(BlockPos.asLong(bx, by, bz))) {
                            double dx = x - (bx + 0.5);
                            double dy = y - (by + 0.5);
                            double dz = z - (bz + 0.5);
                            if (dx * dx + dy * dy + dz * dz <= MUTE_RADIUS_SQ + 0.75) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        if (silenceZoneCount > 0) {
            int n = zones.collectAt(x, y, z, scratch);
            int bit = 1 << soundSourceOrdinal;
            for (int i = 0; i < n; i++) {
                AcousticZone zone = scratch.get(i);
                int mask = zone.silenceZone() ? zone.silencedCategoriesMask() : 0;
                if (zone.muteVanillaSound()) {
                    mask |= MUTE_ZONE_MASK;
                }
                if ((mask & bit) != 0) {
                    scratch.clear();
                    return true;
                }
            }
            scratch.clear();
        }
        return false;
    }

    @Nullable
    public AcousticZone zone(UUID id) {
        return zones.get(id);
    }

    private void addZoneForChunk(AcousticZone zone, long chunkKey) {
        AcousticZone old = zones.get(zone.id());
        if (old != null && mutes(old)) {
            silenceZoneCount--;
        }
        zones.put(zone);
        if (mutes(zone)) {
            silenceZoneCount++;
        }
        if (zoneChunks.computeIfAbsent(zone.id(), k -> new LongOpenHashSet(4)).add(chunkKey)) {
            chunkZones.computeIfAbsent(chunkKey, k -> new ObjectArrayList<>(2)).add(zone.id());
        }
    }

    private void dropZone(UUID id) {
        AcousticZone old = zones.remove(id);
        if (old != null && mutes(old)) {
            silenceZoneCount--;
        }
    }

    private static boolean mutes(AcousticZone zone) {
        return zone.silenceZone() || zone.muteVanillaSound();
    }

    private void rebuildMuted(long chunkKey) {
        mutedByChunk.remove(chunkKey);
        ObjectArrayList<UUID> ids = chunkBindings.get(chunkKey);
        if (ids == null) {
            return;
        }
        for (int i = 0; i < ids.size(); i++) {
            AcousticBinding b = bindings.get(ids.get(i));
            if (b != null && b.muteVanillaSound() && b.target() instanceof BindingTarget.Block block) {
                mutedByChunk.computeIfAbsent(chunkKey, k -> new LongOpenHashSet(4)).add(block.pos());
            }
        }
    }
}
