package net.acousticarchitect.core.spatial;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import it.unimi.dsi.fastutil.objects.ObjectList;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Comparator;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongConsumer;
import javax.annotation.Nullable;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

/**
 * Chunk-column bucketed spatial index plus an id map. Every entry is listed in each chunk column its shape's block
 * bounds touch, so a point query is one primitive-map lookup plus a scan of a small bucket.
 *
 * <p><b>Not thread-safe.</b> The query methods reuse internal scratch state and the returned buckets are live views:
 * use them from one thread only (the server thread, or the client thread for a client-side cache) and do not mutate
 * the index while iterating a bucket.
 */
public final class ChunkSpatialIndex<T> {
    /** Largest number of chunk columns one entry may span; larger shapes are rejected by {@link #put}. */
    public static final int MAX_COLUMNS_PER_ENTRY = 65536;
    /** Largest radius honoured by {@link #collectNear}. */
    public static final double MAX_NEAR_RADIUS = 1024.0;

    private final Function<T, UUID> idOf;
    private final Function<T, ZoneShape> shapeOf;
    @Nullable
    private final Comparator<? super T> order;
    private final Long2ObjectOpenHashMap<ObjectArrayList<T>> byChunk = new Long2ObjectOpenHashMap<>();
    private final Object2ObjectOpenHashMap<UUID, T> byId = new Object2ObjectOpenHashMap<>();
    private final ReferenceOpenHashSet<T> seen = new ReferenceOpenHashSet<>();

    /**
     * @param idOf    extracts the unique id of an entry
     * @param shapeOf extracts the shape whose block bounds decide the buckets
     * @param order   sort order of query results, or null for unsorted (insertion order within a bucket)
     */
    public ChunkSpatialIndex(Function<T, UUID> idOf, Function<T, ZoneShape> shapeOf,
                             @Nullable Comparator<? super T> order) {
        this.idOf = idOf;
        this.shapeOf = shapeOf;
        this.order = order;
    }

    /**
     * Adds or replaces (same id) an entry.
     *
     * @throws IllegalArgumentException if the shape spans more than {@link #MAX_COLUMNS_PER_ENTRY} chunk columns
     */
    public void put(T entry) {
        ZoneShape shape = shapeOf.apply(entry);
        int cx0 = shape.minX() >> 4;
        int cx1 = shape.maxX() >> 4;
        int cz0 = shape.minZ() >> 4;
        int cz1 = shape.maxZ() >> 4;
        long columns = (long) (cx1 - cx0 + 1) * (cz1 - cz0 + 1);
        if (columns > MAX_COLUMNS_PER_ENTRY) {
            throw new IllegalArgumentException("Shape spans " + columns + " chunk columns");
        }
        UUID id = idOf.apply(entry);
        T old = byId.put(id, entry);
        if (old != null) {
            unbucket(old);
        }
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                long key = ChunkPos.asLong(cx, cz);
                ObjectArrayList<T> list = byChunk.get(key);
                if (list == null) {
                    list = new ObjectArrayList<>(2);
                    byChunk.put(key, list);
                }
                list.add(entry);
            }
        }
    }

    /** Removes the entry with this id; returns it or null. */
    @Nullable
    public T remove(UUID id) {
        T old = byId.remove(id);
        if (old != null) {
            unbucket(old);
        }
        return old;
    }

    private void unbucket(T entry) {
        ZoneShape shape = shapeOf.apply(entry);
        for (int cx = shape.minX() >> 4; cx <= shape.maxX() >> 4; cx++) {
            for (int cz = shape.minZ() >> 4; cz <= shape.maxZ() >> 4; cz++) {
                long key = ChunkPos.asLong(cx, cz);
                ObjectArrayList<T> list = byChunk.get(key);
                if (list == null) {
                    continue;
                }
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i) == entry) {
                        list.remove(i);
                        break;
                    }
                }
                if (list.isEmpty()) {
                    byChunk.remove(key);
                }
            }
        }
    }

    @Nullable
    public T get(UUID id) {
        return byId.get(id);
    }

    public int size() {
        return byId.size();
    }

    public void clear() {
        byId.clear();
        byChunk.clear();
    }

    /** Live view of all entries. */
    public ObjectCollection<T> values() {
        return byId.values();
    }

    /** Calls {@code action} with the key of every chunk column the entry is listed in. */
    public void forEachChunkKey(T entry, LongConsumer action) {
        ZoneShape shape = shapeOf.apply(entry);
        for (int cx = shape.minX() >> 4; cx <= shape.maxX() >> 4; cx++) {
            for (int cz = shape.minZ() >> 4; cz <= shape.maxZ() >> 4; cz++) {
                action.accept(ChunkPos.asLong(cx, cz));
            }
        }
    }

    public boolean hasAnyInChunk(long chunkKey) {
        return byChunk.containsKey(chunkKey);
    }

    /** The entries listed in a chunk column (a shared empty list if none). Read-only; do not modify. */
    public ObjectList<T> bucket(long chunkKey) {
        ObjectArrayList<T> list = byChunk.get(chunkKey);
        return list == null ? ObjectLists.emptyList() : list;
    }

    /** Number of entries listed in a chunk column. */
    public int countInChunk(long chunkKey) {
        ObjectArrayList<T> list = byChunk.get(chunkKey);
        return list == null ? 0 : list.size();
    }

    /**
     * Clears {@code out} and fills it with every entry whose shape contains the point, sorted by the constructor's
     * comparator if any. Allocation-free once {@code out} has capacity.
     *
     * @return the number of entries found
     */
    public int collectAt(double x, double y, double z, ObjectArrayList<T> out) {
        out.clear();
        ObjectArrayList<T> list = byChunk.get(ChunkPos.asLong(Mth.floor(x) >> 4, Mth.floor(z) >> 4));
        if (list == null) {
            return 0;
        }
        for (int i = 0; i < list.size(); i++) {
            T t = list.get(i);
            if (shapeOf.apply(t).contains(x, y, z)) {
                addSorted(out, t);
            }
        }
        return out.size();
    }

    /**
     * Clears {@code out} and fills it with every entry whose block bounds come within {@code radius} of the point,
     * deduplicated across chunk columns and sorted like {@link #collectAt}. The dedupe set is reused, so it only
     * allocates while it grows. Radius is capped at {@link #MAX_NEAR_RADIUS}.
     */
    public void collectNear(double x, double y, double z, double radius, ObjectArrayList<T> out) {
        out.clear();
        double r = Math.min(Math.max(radius, 0.0), MAX_NEAR_RADIUS);
        double r2 = r * r;
        int cx0 = Mth.floor(x - r) >> 4;
        int cx1 = Mth.floor(x + r) >> 4;
        int cz0 = Mth.floor(z - r) >> 4;
        int cz1 = Mth.floor(z + r) >> 4;
        seen.clear();
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                ObjectArrayList<T> list = byChunk.get(ChunkPos.asLong(cx, cz));
                if (list == null) {
                    continue;
                }
                for (int i = 0; i < list.size(); i++) {
                    T t = list.get(i);
                    if (!seen.add(t)) {
                        continue;
                    }
                    ZoneShape s = shapeOf.apply(t);
                    double dx = axisGap(x, s.minX(), s.maxX() + 1.0);
                    double dy = axisGap(y, s.minY(), s.maxY() + 1.0);
                    double dz = axisGap(z, s.minZ(), s.maxZ() + 1.0);
                    if (dx * dx + dy * dy + dz * dz <= r2) {
                        addSorted(out, t);
                    }
                }
            }
        }
        seen.clear();
    }

    private static double axisGap(double v, double lo, double hi) {
        return v < lo ? lo - v : (v > hi ? v - hi : 0.0);
    }

    private void addSorted(ObjectArrayList<T> out, T t) {
        out.add(t);
        if (order == null) {
            return;
        }
        int i = out.size() - 1;
        while (i > 0 && order.compare(t, out.get(i - 1)) < 0) {
            out.set(i, out.get(i - 1));
            i--;
        }
        out.set(i, t);
    }
}
