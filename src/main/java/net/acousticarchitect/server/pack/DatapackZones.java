package net.acousticarchitect.server.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.pack.DatapackPlan;
import net.acousticarchitect.pack.PackException;
import net.acousticarchitect.pack.ZonePack;
import net.acousticarchitect.server.AcousticSavedData;
import net.acousticarchitect.server.ZoneRules;
import net.acousticarchitect.server.ZoneService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Zones defined by datapacks: {@code data/<ns>/acoustic_zones/<name>.json} in the zone pack format (positions
 * relative to the file's {@code origin}, a {@code dimension} id, default the overworld). They are applied when the
 * server has started and after every {@code /reload}. Entries get deterministic ids and the nil "datapack" owner, so
 * a reload updates them in place, entries removed from the datapack disappear, and players cannot edit them.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID)
public final class DatapackZones extends SimpleJsonResourceReloadListener {
    private static final Logger LOG = LoggerFactory.getLogger(DatapackZones.class);
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "acoustic_zones";

    private static volatile Map<ResourceLocation, ZonePack> loaded = Map.of();

    public DatapackZones() {
        super(GSON, DIRECTORY);
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new DatapackZones());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        applyTo(event.getServer());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, ZonePack> parsed = new HashMap<>();
        for (Map.Entry<ResourceLocation, JsonElement> file : files.entrySet()) {
            try {
                parsed.put(file.getKey(), ZonePack.fromJson(file.getValue()));
            } catch (PackException e) {
                LOG.warn("Ignoring acoustic zone file {}: {}", file.getKey(), e.getMessage());
            }
        }
        loaded = parsed;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.getLevel(Level.OVERWORLD) != null) {
            applyTo(server);
        }
    }

    /** Brings every dimension's datapack-owned zones and bindings in line with the loaded files. Server thread. */
    public static void applyTo(MinecraftServer server) {
        Map<ResourceLocation, DatapackPlan.Desired> plan = DatapackPlan.compute(loaded, ZoneRules.DATAPACK_OWNER,
                ZoneRules.DATAPACK_OWNER_NAME);
        for (ServerLevel level : server.getAllLevels()) {
            DatapackPlan.Desired desired = plan.getOrDefault(level.dimension().location(), DatapackPlan.Desired.EMPTY);
            AcousticSavedData data = AcousticSavedData.get(level);
            Map<UUID, AcousticZone> zones = new HashMap<>();
            for (AcousticZone zone : data.zones().values()) {
                if (ZoneRules.DATAPACK_OWNER.equals(zone.ownerUuid())) {
                    zones.put(zone.id(), zone);
                }
            }
            Map<UUID, AcousticBinding> bindings = new HashMap<>();
            for (AcousticBinding binding : data.bindings().values()) {
                if (ZoneRules.DATAPACK_OWNER.equals(binding.ownerUuid())) {
                    bindings.put(binding.id(), binding);
                }
            }
            DatapackPlan.Diff<AcousticZone> zoneDiff = DatapackPlan.diff(zones, desired.zones());
            DatapackPlan.Diff<AcousticBinding> bindingDiff = DatapackPlan.diff(bindings, desired.bindings());
            for (UUID id : zoneDiff.removed()) {
                ZoneService.removeZoneById(level, id);
            }
            for (UUID id : bindingDiff.removed()) {
                ZoneService.removeBindingById(level, id);
            }
            for (AcousticZone zone : concat(zoneDiff)) {
                ZoneService.Result result = ZoneService.placeZone(level, zone, false);
                if (!result.success()) {
                    LOG.warn("Datapack zone '{}' was not placed: {}", zone.label(), result.key());
                }
            }
            for (AcousticBinding binding : concat(bindingDiff)) {
                ZoneService.Result result = ZoneService.placeBinding(level, binding, false);
                if (!result.success()) {
                    LOG.warn("Datapack binding '{}' was not placed: {}", binding.label(), result.key());
                }
            }
            if (!zoneDiff.isEmpty() || !bindingDiff.isEmpty()) {
                LOG.info("Datapack zones in {}: zones +{} ~{} -{}, bindings +{} ~{} -{}", level.dimension().location(),
                        zoneDiff.added().size(), zoneDiff.updated().size(), zoneDiff.removed().size(),
                        bindingDiff.added().size(), bindingDiff.updated().size(), bindingDiff.removed().size());
            }
        }
    }

    private static <T> java.util.List<T> concat(DatapackPlan.Diff<T> diff) {
        java.util.List<T> out = new java.util.ArrayList<>(diff.added());
        out.addAll(diff.updated());
        return out;
    }
}
