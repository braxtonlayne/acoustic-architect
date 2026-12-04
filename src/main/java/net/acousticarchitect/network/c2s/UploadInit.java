package net.acousticarchitect.network.c2s;

import java.util.function.Supplier;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.server.audio.AudioService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Start uploading a file of {@code byteSize} bytes with the given SHA-256. */
public record UploadInit(String sha256, int byteSize, AudioFormat format, String displayName) {
    public void encode(FriendlyByteBuf buf) {
        NetIo.writeSha(buf, sha256);
        buf.writeVarInt(byteSize);
        CoreCodec.writeEnum(buf, format);
        buf.writeUtf(displayName, AudioSourceRef.MAX_NAME);
    }

    public static UploadInit decode(FriendlyByteBuf buf) {
        return new UploadInit(NetIo.readSha(buf), buf.readVarInt(), CoreCodec.readEnum(buf, AudioFormat.values()),
                buf.readUtf(AudioSourceRef.MAX_NAME));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            AudioService.onUploadInit(sender, this);
        }
    }
}
