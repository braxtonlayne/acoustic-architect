package net.acousticarchitect.network.c2s;

import java.util.UUID;
import java.util.function.Supplier;
import net.acousticarchitect.server.EditHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Delete a zone by id (owner or permission level 2). */
public record DeleteZone(int requestId, UUID id) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(requestId);
        buf.writeUUID(id);
    }

    public static DeleteZone decode(FriendlyByteBuf buf) {
        return new DeleteZone(buf.readVarInt(), buf.readUUID());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            EditHandlers.deleteZone(sender, this);
        }
    }
}
