package net.acousticarchitect.client.studio.impl;

import net.acousticarchitect.AcousticArchitect;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Installs the Studio audio provider and ticks it. */
public final class StudioAudioEvents {
    private StudioAudioEvents() {
    }

    /** Mod-bus hook: install during client setup. */
    @Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {
        }

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(StudioAudioProvider::install);
        }
    }

    /** Game-bus hook: one tick per client tick. */
    @Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, value = Dist.CLIENT)
    public static final class GameBus {
        private GameBus() {
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END) {
                StudioAudioProvider.tickAll();
            }
        }
    }
}
