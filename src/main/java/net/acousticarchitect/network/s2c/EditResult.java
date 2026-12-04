package net.acousticarchitect.network.s2c;

import java.util.List;
import java.util.function.Supplier;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** The server's answer to one edit request; {@code translationKey} and {@code args} describe the outcome. */
public record EditResult(int requestId, boolean success, String translationKey, List<String> args) {
    public static final int MAX_ARGS = 4;

    public EditResult {
        args = List.copyOf(args);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(requestId);
        buf.writeBoolean(success);
        buf.writeUtf(translationKey, NetIo.MAX_KEY);
        buf.writeVarInt(args.size());
        for (String arg : args) {
            buf.writeUtf(arg, NetIo.MAX_KEY);
        }
    }

    public static EditResult decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        boolean success = buf.readBoolean();
        String key = buf.readUtf(NetIo.MAX_KEY);
        List<String> args = NetIo.readList(buf, MAX_ARGS, b -> b.readUtf(NetIo.MAX_KEY));
        return new EditResult(id, success, key, args);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onEditResult(this));
    }
}
