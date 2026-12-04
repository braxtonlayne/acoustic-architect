package net.acousticarchitect.item;

import net.acousticarchitect.AcousticArchitect;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Left-click handling of the Tuning Baton: select PosA instead of breaking the block, on both sides. */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID)
public final class BatonEvents {
    private BatonEvents() {
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getItemStack().getItem() instanceof TuningBatonItem)) {
            return;
        }
        event.setCanceled(true);
        if (event.getLevel().isClientSide() && event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START) {
            TuningBatonItem.setPosAOnClient(event.getPos(), event.getEntity());
        }
    }
}
