package net.acousticarchitect.mixin;

import net.acousticarchitect.disc.DiscData;
import net.acousticarchitect.item.CustomDiscItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A comparator reads a custom disc as 1 to 15, fixed by its track, instead of the item's single fixed level. */
@Mixin(JukeboxBlock.class)
public abstract class JukeboxBlockMixin {
    @Inject(method = "getAnalogOutputSignal(Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)I", at = @At("HEAD"), cancellable = true)
    private void acoustic_architect$comparator(BlockState state, Level level, BlockPos pos,
                                               CallbackInfoReturnable<Integer> cir) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof JukeboxBlockEntity jukebox) {
            ItemStack stack = jukebox.getFirstItem();
            if (stack.getItem() instanceof CustomDiscItem) {
                cir.setReturnValue(DiscData.comparatorOf(stack.getTag()));
            }
        }
    }
}
