package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** What this player may do on this server; sent on login and whenever a relevant value changes. */
public record ServerSettings(boolean allowCustomUploads, boolean canUpload, int maxSingleFileBytes, long quotaBytes,
                             long usedBytes, int maxZoneVolume, boolean opBypass) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(allowCustomUploads);
        buf.writeBoolean(canUpload);
        buf.writeVarInt(maxSingleFileBytes);
        buf.writeVarLong(quotaBytes);
        buf.writeVarLong(usedBytes);
        buf.writeVarInt(maxZoneVolume);
        buf.writeBoolean(opBypass);
    }

    public static ServerSettings decode(FriendlyByteBuf buf) {
        return new ServerSettings(buf.readBoolean(), buf.readBoolean(), Math.max(0, buf.readVarInt()),
                Math.max(0L, buf.readVarLong()), Math.max(0L, buf.readVarLong()), Math.max(0, buf.readVarInt()),
                buf.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onServerSettings(this));
    }
}
