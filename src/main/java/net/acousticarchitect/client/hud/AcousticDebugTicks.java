package net.acousticarchitect.client.hud;

import net.acousticarchitect.AAConfig;
import net.acousticarchitect.AcousticArchitect;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client tick: handles the Debug HUD key and copies the {@code debugHud} config value to the panel. */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, value = Dist.CLIENT)
public final class AcousticDebugTicks {
    private AcousticDebugTicks() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        try {
            if (AcousticDebugHud.TOGGLE_KEY.consumeClick()) {
                AAConfig.CLIENT.debugHud.set(!AAConfig.CLIENT.debugHud.get());
                AAConfig.CLIENT_SPEC.save();
            }
            AcousticDebugHud.setVisible(AAConfig.CLIENT.debugHud.get());
        } catch (IllegalStateException e) {
            // config not loaded yet: the panel stays off
        }
    }
}
