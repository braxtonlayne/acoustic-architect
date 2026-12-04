package net.acousticarchitect.network.s2c;

import java.util.List;
import java.util.function.Supplier;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * Entity-UUID and entity-rule bindings are not tied to a chunk, so the server sends all of them for the dimension on
 * login, respawn and dimension change. {@code replace} is true on the first message of a sync (the client drops the
 * entity bindings it had); later messages of the same sync append.
 */
public record EntityBindingsSync(boolean replace, List<AcousticBinding> bindings) {
    /** Most bindings per message. */
    public static final int MAX_BINDINGS = 128;

    public EntityBindingsSync {
        bindings = List.copyOf(bindings);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(replace);
        buf.writeVarInt(bindings.size());
        for (AcousticBinding binding : bindings) {
            binding.write(buf);
        }
    }

    public static EntityBindingsSync decode(FriendlyByteBuf buf) {
        boolean replace = buf.readBoolean();
        List<AcousticBinding> list = NetIo.readList(buf, MAX_BINDINGS, AcousticBinding::read);
        return new EntityBindingsSync(replace, list.stream().map(AcousticBinding::sanitized).toList());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onEntityBindings(this));
    }
}
