package net.acousticarchitect.item;

import net.acousticarchitect.AcousticArchitect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Event-side handling of the Tuning Baton: left-click selects PosA instead of breaking the block, and
 * shift+right-click on a mob goes to the Baton before the mob's own interaction (trading, riding, armour stands).
 */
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

    /**
     * The first event of an entity right-click on both sides. Cancelling it with the Baton's own result means a
     * villager does not open its trades and an armour stand does not take the Baton when the player is sneaking.
     */
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getItemStack().getItem() instanceof TuningBatonItem baton && event.getEntity().isShiftKeyDown()
                && event.getTarget() instanceof LivingEntity target && !(target instanceof Player)) {
            event.setCancellationResult(baton.interactLivingEntity(event.getItemStack(), event.getEntity(), target,
                    event.getHand()));
            event.setCanceled(true);
        }
    }
}
