package net.acousticarchitect.network.c2s;

import java.util.function.Supplier;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.server.audio.AudioService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** One piece (at most {@link AANetwork#UPLOAD_CHUNK_BYTES} bytes) of the file announced by {@link UploadInit}. */
public record UploadChunk(String sha256, int index, byte[] bytes) {
    public void encode(FriendlyByteBuf buf) {
        NetIo.writeSha(buf, sha256);
        buf.writeVarInt(index);
        buf.writeByteArray(bytes);
    }

    public static UploadChunk decode(FriendlyByteBuf buf) {
        return new UploadChunk(NetIo.readSha(buf), buf.readVarInt(), buf.readByteArray(AANetwork.UPLOAD_CHUNK_BYTES));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            AudioService.onUploadChunk(sender, this);
        }
    }
}
