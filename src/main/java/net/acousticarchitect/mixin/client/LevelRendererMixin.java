package net.acousticarchitect.mixin.client;

import net.acousticarchitect.item.CustomDiscItem;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.RecordItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla plays a record's sound event when the jukebox level event arrives. A custom disc's event is only a
 * placeholder (and would hold a streaming channel for nothing), so it is skipped: the mod plays the track itself
 * when the {@code DiscPlay} message arrives. The three-argument overload is added by Forge, so it has no obfuscated
 * name to remap.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = "playStreamingMusic(Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/item/RecordItem;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private void acoustic_architect$skipPlaceholder(SoundEvent sound, BlockPos pos, RecordItem disc, CallbackInfo ci) {
        if (disc instanceof CustomDiscItem) {
            ci.cancel();
        }
    }
}
