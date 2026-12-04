package net.acousticarchitect.network.s2c;

import java.util.List;
import java.util.function.Supplier;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.network.NetIo;
import net.acousticarchitect.network.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** The custom clips this player can use. {@code own} marks clips the player has claimed. */
public record LibraryList(List<Entry> entries) {
    /** Most entries in one message. */
    public static final int MAX_ENTRIES = 2048;

    /** One stored clip. */
    public record Entry(String sha256, String displayName, AudioFormat format, int sampleRate, int channels,
                        long totalFrames, String ownerName, long sizeBytes, boolean own) {
        public void write(FriendlyByteBuf buf) {
            NetIo.writeSha(buf, sha256);
            buf.writeUtf(displayName, AudioSourceRef.MAX_NAME);
            CoreCodec.writeEnum(buf, format);
            buf.writeVarInt(sampleRate);
            buf.writeVarInt(channels);
            buf.writeVarLong(totalFrames);
            buf.writeUtf(ownerName, 16);
            buf.writeVarLong(sizeBytes);
            buf.writeBoolean(own);
        }

        public static Entry read(FriendlyByteBuf buf) {
            return new Entry(NetIo.readSha(buf), buf.readUtf(AudioSourceRef.MAX_NAME),
                    CoreCodec.readEnum(buf, AudioFormat.values()), CoreCodec.clamp(buf.readVarInt(), 1, 192_000),
                    CoreCodec.clamp(buf.readVarInt(), 1, 2), Math.max(0L, buf.readVarLong()), buf.readUtf(16),
                    Math.max(0L, buf.readVarLong()), buf.readBoolean());
        }
    }

    public LibraryList {
        entries = List.copyOf(entries);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entries.size());
        for (Entry entry : entries) {
            entry.write(buf);
        }
    }

    public static LibraryList decode(FriendlyByteBuf buf) {
        return new LibraryList(NetIo.readList(buf, MAX_ENTRIES, Entry::read));
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlers.onLibraryList(this));
    }
}
