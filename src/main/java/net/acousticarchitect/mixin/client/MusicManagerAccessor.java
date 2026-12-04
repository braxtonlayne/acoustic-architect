package net.acousticarchitect.mixin.client;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read access to the vanilla music instance so zone music can duck it instead of cutting it off. */
@Mixin(MusicManager.class)
public interface MusicManagerAccessor {
    @Accessor("currentMusic")
    @Nullable
    SoundInstance acoustic_architect$getCurrentMusic();

    @Accessor("nextSongDelay")
    int acoustic_architect$getNextSongDelay();

    @Accessor("nextSongDelay")
    void acoustic_architect$setNextSongDelay(int delay);
}
