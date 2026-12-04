package net.acousticarchitect.item;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javax.annotation.Nullable;
import net.acousticarchitect.server.ZoneService;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Copies a sound profile and pastes it. Shift+right-click a block with a binding (or inside a zone you may edit) or
 * an entity with a binding to copy; right-click a block or entity to paste. Pasting creates or updates a binding
 * owned by the player, through the same permission and claim checks as the Studio.
 */
public class AcousticReelItem extends Item {
    public AcousticReelItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && player instanceof ServerPlayer server) {
            ItemStack stack = context.getItemInHand();
            if (player.isShiftKeyDown()) {
                finishCopy(server, stack, ZoneService.copyFromBlock(server, context.getClickedPos()));
            } else {
                paste(server, stack, reel -> ZoneService.pasteToBlock(server, context.getClickedPos(), reel));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
                                                  InteractionHand hand) {
        if (target instanceof Player) {
            return InteractionResult.PASS;
        }
        if (!player.level().isClientSide && player instanceof ServerPlayer server) {
            if (player.isShiftKeyDown()) {
                finishCopy(server, stack, ZoneService.copyFromEntity(server, target));
            } else {
                paste(server, stack, reel -> ZoneService.pasteToEntity(server, target, reel));
            }
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    private static void finishCopy(ServerPlayer player, ItemStack stack, Optional<ReelData> copied) {
        if (copied.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.acoustic_architect.reel_nothing_to_copy"), true);
            return;
        }
        copied.get().writeTo(stack);
        player.displayClientMessage(Component.translatable("message.acoustic_architect.reel_copied",
                copied.get().cue().cueName()), true);
    }

    private static void paste(ServerPlayer player, ItemStack stack,
                              java.util.function.Function<ReelData, ZoneService.Result> action) {
        ReelData reel = ReelData.read(stack);
        if (reel == null) {
            player.displayClientMessage(Component.translatable("message.acoustic_architect.reel_empty"), true);
            return;
        }
        ZoneService.Result result = action.apply(reel);
        player.displayClientMessage(Component.translatable(result.key(), result.args().toArray()), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ReelData reel = ReelData.read(stack);
        if (reel == null) {
            tooltip.add(Component.translatable("item.acoustic_architect.acoustic_reel.empty")
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.translatable("item.acoustic_architect.acoustic_reel.cue", reel.cue().cueName())
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        MutableComponent triggers = Component.empty();
        List<String> names = reel.triggerNames();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                triggers.append(", ");
            }
            triggers.append(Component.translatable("item.acoustic_architect.acoustic_reel.trigger."
                    + names.get(i).toLowerCase(Locale.ROOT)));
        }
        tooltip.add(Component.translatable("item.acoustic_architect.acoustic_reel.triggers", triggers)
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
