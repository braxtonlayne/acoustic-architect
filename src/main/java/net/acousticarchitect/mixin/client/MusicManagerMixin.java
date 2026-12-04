package net.acousticarchitect.mixin.client;

import net.acousticarchitect.client.audio.MusicDucker;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Spec 5.1: while zone music that suppresses vanilla music is audible, the playing vanilla track is ducked and stopped
 * and {@code MusicManager#tick} is skipped, so vanilla cannot pick a new track until the zone music has faded out.
 */
@Mixin(MusicManager.class)
public abstract class MusicManagerMixin {
    @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true)
    private void acoustic_architect$duck(CallbackInfo ci) {
        if (MusicDucker.get().onMusicTick((MusicManager) (Object) this)) {
            ci.cancel();
        }
    }
}
