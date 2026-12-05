package net.acousticarchitect.network.s2c;

import io.netty.handler.codec.DecoderException;
import java.util.function.Supplier;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.disc.DiscData;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * A custom disc started playing in the jukebox at {@code pos} ({@code BlockPos#asLong}), {@code offsetTicks} into the
 * track (0 when it was just inserted; more for a player who arrives while it plays).
 */
public record DiscPlay(long pos, AudioSourceRef.Custom source, int lengthTicks, int offsetTicks) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeLong(pos);
        source.write(buf);
        buf.writeVarInt(lengthTicks);
        buf.writeVarInt(offsetTicks);
    }

    public static DiscPlay decode(FriendlyByteBuf buf) {
        long pos = buf.readLong();
        if (!(AudioSourceRef.read(buf) instanceof AudioSourceRef.Custom custom)) {
            throw new DecoderException("A disc plays a custom track");
        }
        int length = CoreCodec.clamp(buf.readVarInt(), 0, DiscData.MAX_LENGTH_TICKS);
        int offset = CoreCodec.clamp(buf.readVarInt(), 0, DiscData.MAX_LENGTH_TICKS);
        return new DiscPlay(pos, custom.sanitized(), length, offset);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onDiscPlay(this));
    }
}
