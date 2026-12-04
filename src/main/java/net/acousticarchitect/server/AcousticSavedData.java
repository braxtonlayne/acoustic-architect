package net.acousticarchitect.server;

import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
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
                data.zones.put(AcousticZone.load(zoneList.getCompound(i)).sanitized());
            } catch (RuntimeException e) {
                LOG.warn("Skipping corrupt acoustic zone #{}: {}", i, e.toString());
            }
        }
        ListTag bindingList = tag.getList("bindings", Tag.TAG_COMPOUND);
        for (int i = 0; i < bindingList.size(); i++) {
            try {
                data.bindings.put(AcousticBinding.load(bindingList.getCompound(i)).sanitized());
            } catch (RuntimeException e) {
                LOG.warn("Skipping corrupt acoustic binding #{}: {}", i, e.toString());
            }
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

    @Nullable
    public AcousticZone getZone(UUID id) {
        return zones.get(id);
    }

    @Nullable
    public AcousticBinding getBinding(UUID id) {
        return bindings.get(id);
    }

    public void putZone(AcousticZone zone) {
        zones.put(zone);
        setDirty();
    }

    @Nullable
    public AcousticZone removeZone(UUID id) {
        AcousticZone removed = zones.remove(id);
        if (removed != null) {
            setDirty();
        }
        return removed;
    }

    public void putBinding(AcousticBinding binding) {
        bindings.put(binding);
        setDirty();
    }

    @Nullable
    public AcousticBinding removeBinding(UUID id) {
        AcousticBinding removed = bindings.remove(id);
        if (removed != null) {
            setDirty();
        }
        return removed;
    }
}
