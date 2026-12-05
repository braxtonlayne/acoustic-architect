package net.acousticarchitect;

import net.acousticarchitect.block.AABlocks;
import net.acousticarchitect.item.AAItems;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.server.ServerEvents;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(AcousticArchitect.MOD_ID)
public final class AcousticArchitect {
    public static final String MOD_ID = "acoustic_architect";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    public AcousticArchitect(FMLJavaModLoadingContext context) {
        AAConfig.register(context);
        IEventBus modBus = context.getModEventBus();
        AABlocks.register(modBus);
        AAItems.register(modBus);
        modBus.addListener(AcousticArchitect::onCommonSetup);
        modBus.addListener(AcousticArchitect::onConfigReloaded);
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(AANetwork::register);
    }

    /** A server config value changed (file edit or /reload): tell players what they may do now. */
    private static void onConfigReloaded(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == AAConfig.SERVER_SPEC && ServerLifecycleHooks.getCurrentServer() != null) {
            var server = ServerLifecycleHooks.getCurrentServer();
            server.execute(() -> ServerEvents.broadcastSettings(server));
        }
    }
}
