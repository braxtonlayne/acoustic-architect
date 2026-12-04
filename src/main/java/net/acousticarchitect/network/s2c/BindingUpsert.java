package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Delta: a binding was created or edited. */
public record BindingUpsert(AcousticBinding binding) {
    public void encode(FriendlyByteBuf buf) {
        binding.write(buf);
    }

    public static BindingUpsert decode(FriendlyByteBuf buf) {
        return new BindingUpsert(AcousticBinding.read(buf).sanitized());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onBindingUpsert(this));
    }
}
