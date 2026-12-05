package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** The jukebox at {@code pos} ({@code BlockPos#asLong}) stopped its custom disc: fade the track out. */
public record DiscStop(long pos) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeLong(pos);
    }

    public static DiscStop decode(FriendlyByteBuf buf) {
        return new DiscStop(buf.readLong());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onDiscStop(this));
    }
}
