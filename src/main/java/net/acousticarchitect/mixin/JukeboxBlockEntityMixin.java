package net.acousticarchitect.mixin;

import net.acousticarchitect.disc.DiscData;
import net.acousticarchitect.item.CustomDiscItem;
import net.acousticarchitect.server.disc.JukeboxDiscs;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets a vanilla jukebox play a {@link CustomDiscItem}: reports when a custom disc starts and stops, ends the song
 * after the disc's own length instead of the item's fixed one, and picks a playing disc back up after a chunk load.
 * Nothing here ticks by itself: it rides on the jukebox's own tick, and for any other disc it is a type check.
 */
@Mixin(JukeboxBlockEntity.class)
public abstract class JukeboxBlockEntityMixin {
    @Shadow
    private long tickCount;
    @Shadow
    private long recordStartedTick;

    @Inject(method = "startPlaying()V", at = @At("TAIL"))
    private void acoustic_architect$started(CallbackInfo ci) {
        JukeboxBlockEntity self = (JukeboxBlockEntity) (Object) this;
        if (self.getLevel() instanceof ServerLevel level) {
            JukeboxDiscs.onStart(level, self.getBlockPos(), self.getFirstItem());
        }
    }

    @Inject(method = "stopPlaying()V", at = @At("TAIL"))
    private void acoustic_architect$stopped(CallbackInfo ci) {
        JukeboxBlockEntity self = (JukeboxBlockEntity) (Object) this;
        if (self.getLevel() instanceof ServerLevel level) {
            JukeboxDiscs.onStop(level, self.getBlockPos());
        }
    }

    @Inject(method = "tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/state/BlockState;)V", at = @At("HEAD"))
    private void acoustic_architect$tick(Level level, BlockPos pos, BlockState state, CallbackInfo ci) {
        if (level instanceof ServerLevel serverLevel) {
            JukeboxBlockEntity self = (JukeboxBlockEntity) (Object) this;
            ItemStack stack = self.getFirstItem();
            if (stack.getItem() instanceof CustomDiscItem && self.isRecordPlaying()) {
                JukeboxDiscs.onTick(serverLevel, pos, stack, tickCount - recordStartedTick);
            }
        }
    }

    @Inject(method = "shouldRecordStopPlaying(Lnet/minecraft/world/item/RecordItem;)Z", at = @At("HEAD"),
            cancellable = true)
    private void acoustic_architect$length(RecordItem record, CallbackInfoReturnable<Boolean> cir) {
        if (record instanceof CustomDiscItem) {
            JukeboxBlockEntity self = (JukeboxBlockEntity) (Object) this;
            long length = DiscData.lengthTicksOf(self.getFirstItem().getTag());
            cir.setReturnValue(tickCount >= recordStartedTick + length + 20L);
        }
    }
}
