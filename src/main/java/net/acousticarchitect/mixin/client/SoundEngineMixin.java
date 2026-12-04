package net.acousticarchitect.mixin.client;

import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.audio.AcousticSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Spec 5.2: cancels vanilla sounds that start next to a muted binding block or inside a silence zone of their
 * category. Our own sounds and relative sounds (UI clicks, music, ambience additions) are never touched. Runs for every
 * sound the game starts, so it allocates nothing.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("HEAD"), cancellable = true)
    private void acoustic_architect$muteVanilla(SoundInstance sound, CallbackInfo ci) {
        if (sound instanceof AcousticSoundInstance || sound.isRelative()) {
            return;
        }
        if (ClientZoneCache.get().shouldMuteVanilla(sound.getX(), sound.getY(), sound.getZ(),
                sound.getSource().ordinal())) {
            ClientZoneCache.noteMuteCancelled();
            ci.cancel();
        }
    }
}
