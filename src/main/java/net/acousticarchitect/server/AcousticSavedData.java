package net.acousticarchitect.server;

import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.predicate.PredicateIndex;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.core.spatial.ChunkSpatialIndex;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Per-dimension persistent store of zones and bindings with their chunk indexes. */
public final class AcousticSavedData extends SavedData {
    public static final String DATA_NAME = "acoustic_architect";
    public static final int SCHEMA_VERSION = 1;
    private static final Logger LOG = LoggerFactory.getLogger(AcousticSavedData.class);

    private final ChunkSpatialIndex<AcousticZone> zones =
            new ChunkSpatialIndex<>(AcousticZone::id, AcousticZone::shape, AcousticZone.PRIORITY_ORDER);
    private final BindingIndex bindings = new BindingIndex();
    /** The score and advancement conditions of every zone and binding here, with their sync ids. */
    private final PredicateIndex predicates = new PredicateIndex();
    /** Groups switched off in this dimension; saved under {@code "groups"} only when any is off. */
    private final GroupState groups = new GroupState();

    public AcousticSavedData() {
    }

    public static AcousticSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(AcousticSavedData::load, AcousticSavedData::new, DATA_NAME);
    }

    /** Reads saved data; entries that fail to parse are logged and skipped, all values are sanitized. */
    public static AcousticSavedData load(CompoundTag tag) {
        AcousticSavedData data = new AcousticSavedData();
        ListTag zoneList = tag.getList("zones", Tag.TAG_COMPOUND);
        for (int i = 0; i < zoneList.size(); i++) {
            try {
                data.indexPut(AcousticZone.load(zoneList.getCompound(i)).sanitized());
            } catch (RuntimeException e) {
                LOG.warn("Skipping corrupt acoustic zone #{}: {}", i, e.toString());
            }
        }
        ListTag bindingList = tag.getList("bindings", Tag.TAG_COMPOUND);
        for (int i = 0; i < bindingList.size(); i++) {
            try {
                data.indexPut(AcousticBinding.load(bindingList.getCompound(i)).sanitized());
            } catch (RuntimeException e) {
                LOG.warn("Skipping corrupt acoustic binding #{}: {}", i, e.toString());
            }
        }
        if (tag.contains("groups", Tag.TAG_COMPOUND)) {
            data.groups.replaceWith(GroupState.load(tag.getCompound("groups")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("version", SCHEMA_VERSION);
        ListTag zoneList = new ListTag();
        for (AcousticZone zone : zones.values()) {
            zoneList.add(zone.save());
        }
        tag.put("zones", zoneList);
        ListTag bindingList = new ListTag();
        for (AcousticBinding binding : bindings.values()) {
            bindingList.add(binding.save());
        }
        tag.put("bindings", bindingList);
        if (!groups.allEnabled()) {
            tag.put("groups", groups.save());
        }
        return tag;
    }

    /** The zone index (read-only use; mutate through the put/remove methods so the data is marked dirty). */
    public ChunkSpatialIndex<AcousticZone> zones() {
        return zones;
    }

    /** The binding index (read-only use; mutate through the put/remove methods). */
    public BindingIndex bindings() {
        return bindings;
    }

    /** Disabled groups of this dimension (read-only use; change them through {@link #setGroupEnabled}). */
    public GroupState groups() {
        return groups;
    }

    /** Switches a group on or off; returns true (and marks the data dirty) if that changed anything. */
    public boolean setGroupEnabled(String group, boolean enabled) {
        boolean changed = groups.setEnabled(group, enabled);
        if (changed) {
            setDirty();
        }
        return changed;
    }

    /** The distinct score and advancement conditions in use here (mutated only by the put/remove methods). */
    public PredicateIndex predicates() {
        return predicates;
    }

    private void indexPut(AcousticZone zone) {
        AcousticZone old = zones.get(zone.id());
        if (old != null) {
            predicates.remove(old.conditions());
        }
        predicates.add(zone.conditions());
        zones.put(zone);
    }

    private void indexPut(AcousticBinding binding) {
        AcousticBinding old = bindings.get(binding.id());
        if (old != null) {
            predicates.remove(old.conditions());
        }
        predicates.add(binding.conditions());
        bindings.put(binding);
    }

    @Nullable
    public AcousticZone getZone(UUID id) {
        return zones.get(id);
    }

    @Nullable
    public AcousticBinding getBinding(UUID id) {
        return bindings.get(id);
    }

    public void putZone(AcousticZone zone) {
        indexPut(zone);
        setDirty();
    }

    @Nullable
    public AcousticZone removeZone(UUID id) {
        AcousticZone removed = zones.remove(id);
        if (removed != null) {
            predicates.remove(removed.conditions());
            setDirty();
        }
        return removed;
    }

    public void putBinding(AcousticBinding binding) {
        indexPut(binding);
        setDirty();
    }

    @Nullable
    public AcousticBinding removeBinding(UUID id) {
        AcousticBinding removed = bindings.remove(id);
        if (removed != null) {
            predicates.remove(removed.conditions());
            setDirty();
        }
        return removed;
    }
}
