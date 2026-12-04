package net.acousticarchitect.client;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.network.client.NetworkAudioFetcher;
import net.acousticarchitect.storage.ClientAudioCache;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLPaths;

/** Client-only registration done at startup: installs the network-backed {@link AudioFetcher}. */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(ClientSetup::installAudioFetcher);
    }

    private static void installAudioFetcher() {
        Path dir = FMLPaths.GAMEDIR.get().resolve("cache").resolve(AcousticArchitect.MOD_ID);
        long maxBytes = AAConfig.CLIENT.maxClientCacheMB.get() * 1024L * 1024L;
        try {
            NetworkAudioFetcher.install(new ClientAudioCache(dir, maxBytes), Minecraft.getInstance());
        } catch (IOException e) {
            AcousticArchitect.LOG.error("Custom audio cache {} could not be opened; custom audio will not play", dir,
                    e);
            AudioFetcher.install(new AudioFetcher() {
                @Override
                public Optional<Path> cached(String sha256) {
                    return Optional.empty();
                }

                @Override
                public void request(String sha256) {
                    // No cache directory: nothing can be stored, so there is nothing to request.
                }

                @Override
                public boolean isDownloading(String sha256) {
                    return false;
                }
            });
        }
    }
}
