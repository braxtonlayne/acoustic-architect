package net.acousticarchitect.network.c2s;

import java.util.function.Supplier;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.server.audio.AudioService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Ask the server to stream a stored file. Answered with AudioChunk messages or AudioUnavailable. */
public record RequestAudio(String sha256) {
    public void encode(FriendlyByteBuf buf) {
        NetIo.writeSha(buf, sha256);
    }

    public static RequestAudio decode(FriendlyByteBuf buf) {
        return new RequestAudio(NetIo.readSha(buf));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            AudioService.onRequestAudio(sender, this);
        }
    }
}
