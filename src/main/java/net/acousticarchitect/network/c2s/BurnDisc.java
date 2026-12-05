package net.acousticarchitect.network.c2s;

import java.util.function.Supplier;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.server.EditHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Burn the track {@code sha256} onto a blank disc the player holds. Answered with an {@code EditResult}. */
public record BurnDisc(int requestId, String sha256) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(requestId);
        NetIo.writeSha(buf, sha256);
    }

    public static BurnDisc decode(FriendlyByteBuf buf) {
        return new BurnDisc(buf.readVarInt(), NetIo.readSha(buf));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            EditHandlers.burnDisc(sender, this);
        }
    }
}
