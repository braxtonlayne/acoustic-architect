package net.acousticarchitect.network.s2c;

import java.util.UUID;
import java.util.function.Supplier;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Stop (fade out) playback started by a binding, e.g. boss music when the boss loses its target or dies. */
public record StopBindingCue(UUID bindingId) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(bindingId);
    }

    public static StopBindingCue decode(FriendlyByteBuf buf) {
        return new StopBindingCue(buf.readUUID());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onStopCue(this));
    }
}
