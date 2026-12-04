package net.acousticarchitect.client.dev;

import net.acousticarchitect.AcousticArchitect;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Dev-only entry to {@link E2eScenario}: the only thing that always runs is one mod-bus listener that checks the
 * system property {@code acoustic_architect.e2e} (set by {@code runClient -Pe2e=<absolute dir>}) and returns.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class E2eHooks {
    private E2eHooks() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        if (!System.getProperty("acoustic_architect.e2e", "").isEmpty()) {
            MinecraftForge.EVENT_BUS.register(E2eScenario.class);
        }
    }
}
