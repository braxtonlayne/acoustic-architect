package net.acousticarchitect.client.audio;

import net.acousticarchitect.AcousticArchitect;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge-bus hooks of the client audio: one mixer tick per client tick. */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AcousticAudioClientEvents {
    private AcousticAudioClientEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            AcousticMixer.get().tick(Minecraft.getInstance());
        }
    }
}
