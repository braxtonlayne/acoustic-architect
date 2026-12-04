package net.acousticarchitect.client.audio;

import net.acousticarchitect.AcousticArchitect;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Mod-bus hooks of the client audio: installs the mixer as the {@code CueSink} (client setup may do the same; it is
 * idempotent) and, only when the dev system property {@code acoustic_architect.audioSmoke=true} is set, registers
 * {@link AudioSmoke}.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AcousticAudioModEvents {
    private AcousticAudioModEvents() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            AcousticMixer.install();
            AcousticArchitect.LOG.info("Client audio mixer installed (dev audio smoke test: {})", Boolean.getBoolean(AudioSmoke.PROPERTY));
            if (Boolean.getBoolean(AudioSmoke.PROPERTY)) {
                MinecraftForge.EVENT_BUS.register(new AudioSmoke());
            }
        });
    }
}
