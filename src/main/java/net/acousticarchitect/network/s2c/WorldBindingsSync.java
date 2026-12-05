package net.acousticarchitect.network.s2c;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * World event bindings ({@link BindingTarget.World}) are dimension-wide, so the server sends all of them for the
 * dimension on login, respawn and dimension change, like {@link EntityBindingsSync}. {@code replace} is true on the
 * first message of a sync (the client drops the world bindings it had); later messages of the same sync append.
 * Edits travel as the usual {@link BindingUpsert}/{@link BindingRemove} deltas to every player of the dimension.
 */
public record WorldBindingsSync(boolean replace, List<AcousticBinding> bindings) {
    /** Most bindings per message. */
    public static final int MAX_BINDINGS = 128;

    public WorldBindingsSync {
        bindings = List.copyOf(bindings);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(replace);
        buf.writeVarInt(bindings.size());
        for (AcousticBinding binding : bindings) {
            binding.write(buf);
        }
    }

    /** Decodes and sanitizes; anything that is not a world binding is dropped. */
    public static WorldBindingsSync decode(FriendlyByteBuf buf) {
        boolean replace = buf.readBoolean();
        List<AcousticBinding> list = NetIo.readList(buf, MAX_BINDINGS, AcousticBinding::read);
        List<AcousticBinding> out = new ArrayList<>(list.size());
        for (AcousticBinding b : list) {
            if (b.target() instanceof BindingTarget.World) {
                out.add(b.sanitized());
            }
        }
        return new WorldBindingsSync(replace, out);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onWorldBindings(this));
    }
}
