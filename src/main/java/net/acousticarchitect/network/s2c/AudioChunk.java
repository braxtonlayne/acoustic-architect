package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.acousticarchitect.storage.ChunkedTransferAssembler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** One piece of a custom audio file (chunk {@code index} of {@code totalBytes} bytes, 32 KiB pieces). */
public record AudioChunk(String sha256, int index, int totalBytes, byte[] bytes) {
    public static final int MAX_CHUNK_BYTES = ChunkedTransferAssembler.CHUNK_SIZE;

    public void encode(FriendlyByteBuf buf) {
        NetIo.writeSha(buf, sha256);
        buf.writeVarInt(index);
        buf.writeVarInt(totalBytes);
        buf.writeByteArray(bytes);
    }

    public static AudioChunk decode(FriendlyByteBuf buf) {
        String sha = NetIo.readSha(buf);
        int index = Math.max(0, buf.readVarInt());
        int total = Math.max(0, buf.readVarInt());
        return new AudioChunk(sha, index, total, buf.readByteArray(MAX_CHUNK_BYTES));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onAudioChunk(this));
    }
}
