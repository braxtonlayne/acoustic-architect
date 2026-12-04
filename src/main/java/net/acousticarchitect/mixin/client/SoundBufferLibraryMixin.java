package net.acousticarchitect.mixin.client;

import com.mojang.blaze3d.audio.SoundBuffer;
import java.util.concurrent.CompletableFuture;
import net.acousticarchitect.client.audio.StaticPcmCache;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Static sounds are loaded through {@code getCompleteBuffer(path)}. Paths of our synthetic clips
 * ({@code acoustic_architect:sounds/pcm/<key>.ogg}) are answered with the PCM prepared by {@link StaticPcmCache};
 * every other path falls through to vanilla untouched. {@code clear()} runs when the sound engine is reset (resource
 * reload): the prepared clips are dropped and their OpenAL buffers freed with it.
 */
@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin {
    @Inject(method = "getCompleteBuffer(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"), cancellable = true)
    private void acoustic_architect$servePreparedPcm(ResourceLocation soundId,
                                                     CallbackInfoReturnable<CompletableFuture<SoundBuffer>> cir) {
        CompletableFuture<SoundBuffer> ours = StaticPcmCache.get().serve(soundId);
        if (ours != null) {
            cir.setReturnValue(ours);
        }
    }

    @Inject(method = "clear()V", at = @At("HEAD"))
    private void acoustic_architect$dropPreparedPcm(CallbackInfo ci) {
        StaticPcmCache.get().clearNow();
    }
}
