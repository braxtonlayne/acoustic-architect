package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** The server does not have (or will not send) the requested file. */
public record AudioUnavailable(String sha256) {
    public void encode(FriendlyByteBuf buf) {
        NetIo.writeSha(buf, sha256);
    }

    public static AudioUnavailable decode(FriendlyByteBuf buf) {
        return new AudioUnavailable(NetIo.readSha(buf));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onAudioUnavailable(this));
    }
}
