package net.acousticarchitect.server;

import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.server.audio.AudioService;
import net.acousticarchitect.server.sync.ZoneSync;
import net.acousticarchitect.server.trigger.TriggerEvents;
import net.acousticarchitect.server.trigger.TriggerRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server lifecycle, player join/leave and chunk-tracking hooks that keep clients in sync. */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID)
public final class ServerEvents {
    private ServerEvents() {
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        AudioService.open(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        AudioService.close();
        TriggerRegistry.clear();
        EditHandlers.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            TriggerRegistry.remove(level);
        }
    }

    /** Download pacing and upload timeouts; returns at once when nothing is queued. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            AudioService audio = AudioService.current();
            if (audio != null) {
                audio.tick();
            }
        }
    }

    /** A player started tracking a chunk: send its zones and bindings (nothing if it has none). */
    @SubscribeEvent
    public static void onChunkWatch(ChunkWatchEvent.Watch event) {
        ServerLevel level = event.getLevel();
        long key = event.getPos().toLong();
        AcousticSavedData data = AcousticSavedData.get(level);
        if (data.zones().hasAnyInChunk(key) || data.bindings().hasAnyInChunk(key)) {
            ZoneSync.sendChunk(event.getPlayer(), data, key);
            TriggerEvents.seedWatchedChunk(level, key);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AANetwork.sendTo(player, AudioService.settingsFor(player));
            sendEntityBindings(player);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendEntityBindings(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            AANetwork.sendTo(player, AudioService.settingsFor(player));
            sendEntityBindings(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        java.util.UUID id = event.getEntity().getUUID();
        AudioService audio = AudioService.current();
        if (audio != null) {
            audio.disconnect(id);
        }
        EditHandlers.forget(id);
        TriggerEvents.forgetPlayer(id);
    }

    /** Pushes the dimension's entity-bound and world event bindings (each as one replace-sync) to a player. */
    private static void sendEntityBindings(ServerPlayer player) {
        AcousticSavedData data = AcousticSavedData.get(player.serverLevel());
        ZoneSync.sendEntityBindings(player, data);
        ZoneSync.sendWorldBindings(player, data);
    }

    /** Re-sends settings to every online player (config changed). */
    public static void broadcastSettings(net.minecraft.server.MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            AANetwork.sendTo(player, AudioService.settingsFor(player));
        }
    }

}
