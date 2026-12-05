package net.acousticarchitect.network.client;

import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.client.ClientPredicates;
import net.acousticarchitect.client.ClientSelection;
import net.acousticarchitect.client.ClientZoneCache;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client-side events that keep {@link ClientZoneCache} in step with the world the server is showing. */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, value = Dist.CLIENT)
public final class ClientNetEvents {
    private ClientNetEvents() {
    }

    /** The client stopped tracking a chunk. */
    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            ClientZoneCache.get().unloadChunk(event.getChunk().getPos().toLong());
        }
    }

    /** Respawn or dimension change: the server re-sends chunk data and entity bindings for the new world. */
    @SubscribeEvent
    public static void onRespawn(ClientPlayerNetworkEvent.Clone event) {
        ClientZoneCache.get().clear();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientZoneCache.get().clear();
        ClientPredicates.get().clear();
        ClientSelection.clearAll();
        ClientNetState.reset();
        NetworkAudioFetcher.disconnectCurrent();
    }
}
