package net.acousticarchitect.network.c2s;

import java.util.function.Supplier;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.server.EditHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Create or edit a block or entity binding. */
public record UpsertBinding(int requestId, AcousticBinding binding) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(requestId);
        binding.write(buf);
    }

    public static UpsertBinding decode(FriendlyByteBuf buf) {
        return new UpsertBinding(buf.readVarInt(), AcousticBinding.read(buf));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            EditHandlers.upsertBinding(sender, this);
        }
    }
}
