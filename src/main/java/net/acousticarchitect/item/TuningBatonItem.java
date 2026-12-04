package net.acousticarchitect.item;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.acousticarchitect.client.ClientSelection;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.screen.StudioOpener;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Selection tool. Left-click a block sets PosA (see {@link BatonEvents}), right-click a block sets PosB or selects
 * the zone around the clicked block. The selection lives on the client ({@link ClientSelection}); the server only
 * hears about it when the Studio saves a zone.
 *
 * <p>Shift+right-click opens the Studio on the client: on a block its block binding, on a mob its entity binding
 * (see {@link BatonEvents}, which gives this precedence over the mob's own interaction), on air a new zone from
 * the selection, the selected zone, or the library. The server side only consumes the click.
 */
public class TuningBatonItem extends Item {
    public TuningBatonItem(Properties properties) {
        super(properties);
    }

    /** The Baton never breaks blocks; left-click is for selecting. */
    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return false;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        Level level = context.getLevel();
        if (level.isClientSide) {
            if (player.isShiftKeyDown()) {
                StudioOpener.openForBlock(context.getClickedPos());
            } else {
                rightClickOnClient(context.getClickedPos(), player);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Shift+right-click on air opens the Studio; a plain right-click on air does nothing. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            return InteractionResultHolder.pass(stack);
        }
        if (level.isClientSide) {
            StudioOpener.openFromAir();
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Shift+right-click on a mob opens its entity binding. Players cannot be bound. */
    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
                                                  InteractionHand hand) {
        if (!player.isShiftKeyDown() || target instanceof Player) {
            return InteractionResult.PASS;
        }
        boolean client = player.level().isClientSide;
        if (client) {
            StudioOpener.openForEntity(target);
        }
        return InteractionResult.sidedSuccess(client);
    }

    /** Left-click on the client: PosA. */
    static void setPosAOnClient(BlockPos pos, Player player) {
        ClientSelection.setPosA(pos);
        player.displayClientMessage(Component.translatable("message.acoustic_architect.pos_a_set", pos.getX(),
                pos.getY(), pos.getZ()), true);
    }

    /**
     * Right-click on the client: PosB, or, when no new selection is being built (no PosA) and the block is inside a
     * known zone, select that zone for editing. With PosA set the click always extends the selection, so a new zone
     * can be drawn inside or across existing ones.
     */
    private static void rightClickOnClient(BlockPos pos, Player player) {
        if (ClientSelection.posA() == null) {
            ObjectArrayList<AcousticZone> found = new ObjectArrayList<>(4);
            ClientZoneCache.get().zones().collectAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, found);
            if (!found.isEmpty()) {
                AcousticZone zone = found.get(0);
                ClientSelection.selectZone(zone.id());
                player.displayClientMessage(Component.translatable("message.acoustic_architect.zone_selected",
                        zone.label()), true);
                return;
            }
        }
        ClientSelection.setPosB(pos);
        player.displayClientMessage(Component.translatable("message.acoustic_architect.pos_b_set", pos.getX(),
                pos.getY(), pos.getZ()), true);
    }
}
