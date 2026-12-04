package net.acousticarchitect.network.c2s;

import java.util.function.Supplier;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.server.EditHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/**
 * Create a flood-room zone: the server fills outward from {@code origin} through passable blocks and uses the result
 * as the shape of {@code zoneTemplate} (whose own shape is ignored).
 */
public record CreateFloodRoom(int requestId, BlockPos origin, AcousticZone zoneTemplate) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(requestId);
        buf.writeBlockPos(origin);
        zoneTemplate.write(buf);
    }

    public static CreateFloodRoom decode(FriendlyByteBuf buf) {
        return new CreateFloodRoom(buf.readVarInt(), buf.readBlockPos(), AcousticZone.read(buf));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        if (sender != null) {
            EditHandlers.createFloodRoom(sender, this);
        }
    }
}
