package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * The server's answer to an upload step. {@code nextChunk} is the chunk the client should send next (for
 * RETRY_LATER, the chunk that was refused and must be sent again after a short wait).
 */
public record UploadStatus(String sha256, Status status, String reasonKey, int nextChunk) {
    /** Outcome of an upload step. */
    public enum Status {
        /** Send chunks starting at {@code nextChunk}. */
        NEED_CHUNKS,
        /** The server already has this file; nothing to send (it now counts against your quota). */
        ALREADY_EXISTS,
        /** The upload was refused; {@code reasonKey} says why. */
        REJECTED,
        /** The chunk exceeded your rate budget: wait a moment and send {@code nextChunk} again. */
        RETRY_LATER,
        /** The file was verified and stored. */
        COMPLETE
    }

    public void encode(FriendlyByteBuf buf) {
        NetIo.writeSha(buf, sha256);
        CoreCodec.writeEnum(buf, status);
        buf.writeUtf(reasonKey, NetIo.MAX_KEY);
        buf.writeVarInt(nextChunk);
    }

    public static UploadStatus decode(FriendlyByteBuf buf) {
        String sha = NetIo.readSha(buf);
        Status status = CoreCodec.readEnum(buf, Status.values());
        String key = buf.readUtf(NetIo.MAX_KEY);
        return new UploadStatus(sha, status, key, Math.max(0, buf.readVarInt()));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onUploadStatus(this));
    }
}
