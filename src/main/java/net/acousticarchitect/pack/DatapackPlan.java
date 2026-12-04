package net.acousticarchitect.pack;

import net.acousticarchitect.core.CoreCodec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/**
 * Pure planning for datapack zones: which zones and bindings every dimension should hold according to the loaded
 * {@code acoustic_zones} files, and how that differs from what it holds now. Ids are deterministic
 * ({@code UUID.nameUUIDFromBytes("<ns>:<path>#<index>")}), so a reload updates entries in place.
 */
public final class DatapackPlan {
    public static final ResourceLocation DEFAULT_DIMENSION = CoreCodec.parseId("minecraft:overworld");

    /** What one dimension should contain. */
    public record Desired(Map<UUID, AcousticZone> zones, Map<UUID, AcousticBinding> bindings) {
        public static final Desired EMPTY = new Desired(Map.of(), Map.of());
    }

    /** The changes needed to turn {@code existing} into {@code desired}. */
    public record Diff<T>(List<T> added, List<T> updated, List<UUID> removed) {
        public boolean isEmpty() {
            return added.isEmpty() && updated.isEmpty() && removed.isEmpty();
        }
    }

    private DatapackPlan() {
    }

    /**
     * Places every file's pack at its own (absolute) origin with deterministic ids and the datapack owner, grouped
     * by dimension. Files are processed in key order, so the result does not depend on map iteration order.
     */
    public static Map<ResourceLocation, Desired> compute(Map<ResourceLocation, ZonePack> files, UUID owner,
                                                         String ownerName) {
        Map<ResourceLocation, Map<UUID, AcousticZone>> zones = new HashMap<>();
        Map<ResourceLocation, Map<UUID, AcousticBinding>> bindings = new HashMap<>();
        for (Map.Entry<ResourceLocation, ZonePack> file : new TreeMap<>(files).entrySet()) {
            ZonePack pack = file.getValue();
            ResourceLocation dimension = pack.dimension() == null ? DEFAULT_DIMENSION : pack.dimension();
            BlockPos at = pack.origin();
            ZonePack.Placed placed = pack.place(at, ZonePack.deterministicIds(file.getKey().toString()), owner,
                    ownerName);
            Map<UUID, AcousticZone> z = zones.computeIfAbsent(dimension, k -> new LinkedHashMap<>());
            for (AcousticZone zone : placed.zones()) {
                z.put(zone.id(), zone.sanitized());
            }
            Map<UUID, AcousticBinding> b = bindings.computeIfAbsent(dimension, k -> new LinkedHashMap<>());
            for (AcousticBinding binding : placed.bindings()) {
                b.put(binding.id(), binding.sanitized());
            }
        }
        Map<ResourceLocation, Desired> out = new HashMap<>();
        for (ResourceLocation dimension : zones.keySet()) {
            out.put(dimension, new Desired(zones.get(dimension), bindings.get(dimension)));
        }
        return out;
    }

    /** Added = in desired only, updated = in both but different, removed = in existing only. */
    public static <T> Diff<T> diff(Map<UUID, T> existing, Map<UUID, T> desired) {
        List<T> added = new ArrayList<>();
        List<T> updated = new ArrayList<>();
        for (Map.Entry<UUID, T> e : desired.entrySet()) {
            T old = existing.get(e.getKey());
            if (old == null) {
                added.add(e.getValue());
            } else if (!old.equals(e.getValue())) {
                updated.add(e.getValue());
            }
        }
        List<UUID> removed = new ArrayList<>();
        for (UUID id : existing.keySet()) {
            if (!desired.containsKey(id)) {
                removed.add(id);
            }
        }
        return new Diff<>(added, updated, removed);
    }
}
