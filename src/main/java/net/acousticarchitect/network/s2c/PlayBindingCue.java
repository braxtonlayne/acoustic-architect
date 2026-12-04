package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * A binding trigger fired on the server. Carries the full binding (its id is {@code binding.id()}) so the client
 * can play it even if the binding's chunk is not in its cache. {@code entityId} is -1 for block triggers and
 * {@code analogPower} is -1 unless the trigger is REDSTONE_ANALOG.
 */
public record PlayBindingCue(AcousticBinding binding, BindingTrigger trigger, double x, double y, double z,
                             int entityId, int analogPower) {
    public void encode(FriendlyByteBuf buf) {
        binding.write(buf);
        CoreCodec.writeEnum(buf, trigger);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeVarInt(entityId + 1);
        buf.writeVarInt(analogPower + 1);
    }

    public static PlayBindingCue decode(FriendlyByteBuf buf) {
        AcousticBinding binding = AcousticBinding.read(buf).sanitized();
        BindingTrigger trigger = CoreCodec.readEnum(buf, BindingTrigger.values());
        double x = buf.readDouble();
        double y = buf.readDouble();
        double z = buf.readDouble();
        int entityId = buf.readVarInt() - 1;
        int analog = CoreCodec.clamp(buf.readVarInt() - 1, -1, 15);
        return new PlayBindingCue(binding, trigger, finite(x), finite(y), finite(z), Math.max(-1, entityId), analog);
    }

    private static double finite(double v) {
        return Double.isFinite(v) ? v : 0.0;
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onPlayCue(this));
    }
}
