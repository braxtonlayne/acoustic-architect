package net.acousticarchitect.network.s2c;

import java.util.UUID;
import java.util.function.Supplier;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Delta: a binding was deleted. */
public record BindingRemove(UUID id) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(id);
    }

    public static BindingRemove decode(FriendlyByteBuf buf) {
        return new BindingRemove(buf.readUUID());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onBindingRemove(this));
    }
}
