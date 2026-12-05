package net.acousticarchitect.network.s2c;

import java.util.function.Supplier;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.predicate.PredicateBits;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** Which predicate ids of the {@link PredicateTableSync} are true for this player (bit {@code id}); sent on change. */
public record PredicateBitsSync(long[] words) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(words.length);
        for (long w : words) {
            buf.writeLong(w);
        }
    }

    public static PredicateBitsSync decode(FriendlyByteBuf buf) {
        int n = CoreCodec.readCount(buf, 0, PredicateBits.WORDS);
        long[] words = new long[n];
        for (int i = 0; i < n; i++) {
            words[i] = buf.readLong();
        }
        return new PredicateBitsSync(words);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onPredicateBits(this));
    }
}
