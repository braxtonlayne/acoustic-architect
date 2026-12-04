package net.acousticarchitect.mixin.client;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The OpenAL source id behind a channel, needed to attach an EFX low-pass filter for occlusion. */
@Mixin(Channel.class)
public interface ChannelAccessor {
    @Accessor("source")
    int acoustic_architect$getSource();
}
