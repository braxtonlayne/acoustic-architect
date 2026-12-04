package net.acousticarchitect.network.s2c;

import java.util.List;
import java.util.function.Supplier;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * Everything the server knows for one chunk column, sent when a player starts tracking it. A chunk with no data is
 * never sent. Entries past the per-message caps follow as {@link ZoneUpsert}/{@link BindingUpsert} messages.
 */
public record ChunkAcousticData(long chunkKey, List<AcousticZone> zones, List<AcousticBinding> bindings) {
    /** Most zones in one message (a flood room is up to about 8 KiB, and a payload is capped at 1 MiB). */
    public static final int MAX_ZONES = 32;
    /** Most bindings in one message. */
    public static final int MAX_BINDINGS = 128;

    public ChunkAcousticData {
        zones = List.copyOf(zones);
        bindings = List.copyOf(bindings);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeLong(chunkKey);
        buf.writeVarInt(zones.size());
        for (AcousticZone zone : zones) {
            zone.write(buf);
        }
        buf.writeVarInt(bindings.size());
        for (AcousticBinding binding : bindings) {
            binding.write(buf);
        }
    }

    public static ChunkAcousticData decode(FriendlyByteBuf buf) {
        long key = buf.readLong();
        List<AcousticZone> zones = NetIo.readList(buf, MAX_ZONES, AcousticZone::read);
        List<AcousticBinding> bindings = NetIo.readList(buf, MAX_BINDINGS, AcousticBinding::read);
        return new ChunkAcousticData(key, zones.stream().map(AcousticZone::sanitized).toList(),
                bindings.stream().map(AcousticBinding::sanitized).toList());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onChunkData(this));
    }

    /** True if there is nothing to send. */
    public boolean isEmpty() {
        return zones.isEmpty() && bindings.isEmpty();
    }

}
