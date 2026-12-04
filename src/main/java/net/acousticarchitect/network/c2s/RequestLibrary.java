package net.acousticarchitect.network.c2s;

import java.util.function.Supplier;
import net.acousticarchitect.server.audio.AudioService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Ask for the list of custom clips this player can use. */
public record RequestLibrary() {
    public void encode(FriendlyByteBuf buf) {
        // No fields.
    }

    public static RequestLibrary decode(FriendlyByteBuf buf) {
        return new RequestLibrary();
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            AudioService.onRequestLibrary(sender);
        }
    }
}
