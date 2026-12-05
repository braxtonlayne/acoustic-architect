package net.acousticarchitect.core.spatial;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/**
 * Index of bindings: block bindings by chunk column then position, entity bindings by UUID, entity rules, and world
 * event bindings (dimension-wide, never in the chunk index).
 * Lookups on the block path never allocate. Single-threaded; arrays returned by lookups are read-only.
 */
public final class BindingIndex {
    private final Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<AcousticBinding[]>> blocks =
            new Long2ObjectOpenHashMap<>();
    private final Object2ObjectOpenHashMap<UUID, AcousticBinding[]> entities = new Object2ObjectOpenHashMap<>();
    private final ObjectArrayList<AcousticBinding> rules = new ObjectArrayList<>();
    private final ObjectArrayList<AcousticBinding> world = new ObjectArrayList<>();
    private final Object2ObjectOpenHashMap<UUID, AcousticBinding> byId = new Object2ObjectOpenHashMap<>();

    /** Adds a binding, replacing any binding with the same id. */
    public void put(AcousticBinding binding) {
        remove(binding.id());
        byId.put(binding.id(), binding);
        BindingTarget target = binding.target();
        if (target instanceof BindingTarget.Block b) {
            long key = b.chunkKey();
            Long2ObjectOpenHashMap<AcousticBinding[]> inner = blocks.get(key);
            if (inner == null) {
                inner = new Long2ObjectOpenHashMap<>();
                blocks.put(key, inner);
            }
            inner.put(b.pos(), append(inner.get(b.pos()), binding));
        } else if (target instanceof BindingTarget.Entity e) {
            entities.put(e.uuid(), append(entities.get(e.uuid()), binding));
        } else if (target instanceof BindingTarget.World) {
            world.add(binding);
        } else {
            rules.add(binding);
        }
    }

    /** Removes the binding with this id; returns it or null. */
    @Nullable
    public AcousticBinding remove(UUID bindingId) {
        AcousticBinding old = byId.remove(bindingId);
        if (old == null) {
            return null;
        }
        BindingTarget target = old.target();
        if (target instanceof BindingTarget.Block b) {
            long key = b.chunkKey();
            Long2ObjectOpenHashMap<AcousticBinding[]> inner = blocks.get(key);
            if (inner != null) {
                AcousticBinding[] left = without(inner.get(b.pos()), old);
                if (left == null) {
                    inner.remove(b.pos());
                    if (inner.isEmpty()) {
                        blocks.remove(key);
                    }
                } else {
                    inner.put(b.pos(), left);
                }
            }
        } else if (target instanceof BindingTarget.Entity e) {
            AcousticBinding[] left = without(entities.get(e.uuid()), old);
            if (left == null) {
                entities.remove(e.uuid());
            } else {
                entities.put(e.uuid(), left);
            }
        } else {
            removeIdentity(target instanceof BindingTarget.World ? world : rules, old);
        }
        return old;
    }

    private static void removeIdentity(ObjectArrayList<AcousticBinding> list, AcousticBinding b) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == b) {
                list.remove(i);
                return;
            }
        }
    }

    private static AcousticBinding[] append(@Nullable AcousticBinding[] arr, AcousticBinding b) {
        if (arr == null) {
            return new AcousticBinding[] {b};
        }
        AcousticBinding[] out = new AcousticBinding[arr.length + 1];
        System.arraycopy(arr, 0, out, 0, arr.length);
        out[arr.length] = b;
        return out;
    }

    /** Array without {@code b} (by identity), or null if that leaves it empty. */
    @Nullable
    private static AcousticBinding[] without(@Nullable AcousticBinding[] arr, AcousticBinding b) {
        if (arr == null) {
            return null;
        }
        if (arr.length <= 1) {
            return null;
        }
        AcousticBinding[] out = new AcousticBinding[arr.length - 1];
        int n = 0;
        for (AcousticBinding x : arr) {
            if (x != b && n < out.length) {
                out[n++] = x;
            }
        }
        return out;
    }

    @Nullable
    public AcousticBinding get(UUID bindingId) {
        return byId.get(bindingId);
    }

    public int size() {
        return byId.size();
    }

    /** True if any block binding lives in this chunk column: one primitive-map lookup. */
    public boolean hasAnyInChunk(long chunkKey) {
        return blocks.containsKey(chunkKey);
    }

    /** Bindings at a block position ({@link BlockPos#asLong()}), or null. Read-only. Allocation-free. */
    @Nullable
    public AcousticBinding[] at(long posLong) {
        Long2ObjectOpenHashMap<AcousticBinding[]> inner =
                blocks.get(ChunkPos.asLong(BlockPos.getX(posLong) >> 4, BlockPos.getZ(posLong) >> 4));
        return inner == null ? null : inner.get(posLong);
    }

    /** Bindings attached to one specific entity, or null. Read-only. */
    @Nullable
    public AcousticBinding[] forEntity(UUID entityUuid) {
        return entities.get(entityUuid);
    }

    /** All entity-rule bindings. Live, read-only view. */
    public ObjectArrayList<AcousticBinding> entityRules() {
        return rules;
    }

    public boolean hasEntityBindings() {
        return !entities.isEmpty() || !rules.isEmpty();
    }

    /** All world event bindings of the dimension. Live, read-only view. */
    public ObjectArrayList<AcousticBinding> worldBindings() {
        return world;
    }

    /** True if any world event binding exists: the early return for world event hooks. */
    public boolean hasWorldBindings() {
        return !world.isEmpty();
    }

    /** Calls {@code action} for each block binding in the chunk column. */
    public void forEachInChunk(long chunkKey, Consumer<AcousticBinding> action) {
        Long2ObjectOpenHashMap<AcousticBinding[]> inner = blocks.get(chunkKey);
        if (inner == null) {
            return;
        }
        for (AcousticBinding[] arr : inner.values()) {
            for (AcousticBinding b : arr) {
                action.accept(b);
            }
        }
    }

    /** Live view of every binding. */
    public ObjectCollection<AcousticBinding> values() {
        return byId.values();
    }

    public void clear() {
        blocks.clear();
        entities.clear();
        rules.clear();
        world.clear();
        byId.clear();
    }
}
