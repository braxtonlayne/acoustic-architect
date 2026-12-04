package net.acousticarchitect.network.c2s;

import java.util.function.Supplier;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.server.EditHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Create or edit a zone. The server forces the owner fields and re-validates everything. */
public record UpsertZone(int requestId, AcousticZone zone) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(requestId);
        zone.write(buf);
    }

    public static UpsertZone decode(FriendlyByteBuf buf) {
        return new UpsertZone(buf.readVarInt(), AcousticZone.read(buf));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            EditHandlers.upsertZone(sender, this);
        }
    }
}
