package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Delta: a zone was created or edited. Sent to players tracking a chunk the zone touches. */
public record ZoneUpsert(AcousticZone zone) {
    public void encode(FriendlyByteBuf buf) {
        zone.write(buf);
    }

    public static ZoneUpsert decode(FriendlyByteBuf buf) {
        return new ZoneUpsert(AcousticZone.read(buf).sanitized());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onZoneUpsert(this));
    }
}
