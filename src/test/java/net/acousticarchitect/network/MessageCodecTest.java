package net.acousticarchitect.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.network.c2s.CreateFloodRoom;
import net.acousticarchitect.network.c2s.DeleteBinding;
import net.acousticarchitect.network.c2s.DeleteZone;
import net.acousticarchitect.network.c2s.RequestAudio;
import net.acousticarchitect.network.c2s.RequestLibrary;
import net.acousticarchitect.network.c2s.UploadChunk;
import net.acousticarchitect.network.c2s.UploadInit;
import net.acousticarchitect.network.c2s.UpsertBinding;
import net.acousticarchitect.network.c2s.UpsertZone;
import net.acousticarchitect.network.s2c.AudioChunk;
import net.acousticarchitect.network.s2c.AudioUnavailable;
import net.acousticarchitect.network.s2c.BindingRemove;
import net.acousticarchitect.network.s2c.BindingUpsert;
import net.acousticarchitect.network.s2c.ChunkAcousticData;
import net.acousticarchitect.network.s2c.EditResult;
import net.acousticarchitect.network.s2c.EntityBindingsSync;
import net.acousticarchitect.network.s2c.LibraryList;
import net.acousticarchitect.network.s2c.OpenTutorial;
import net.acousticarchitect.network.s2c.PlayBindingCue;

import net.acousticarchitect.network.s2c.ServerSettings;
import net.acousticarchitect.network.s2c.StopBindingCue;
import net.acousticarchitect.network.s2c.UploadStatus;
import net.acousticarchitect.network.s2c.ZoneRemove;
import net.acousticarchitect.network.s2c.ZoneUpsert;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

/** Every message survives encode then decode, and decoders refuse oversized or malformed input. */
class MessageCodecTest {
    private static final String SHA = Fixtures.SHA;

    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    private static <T> T roundTrip(T message, BiConsumer<T, FriendlyByteBuf> encode,
                                   Function<FriendlyByteBuf, T> decode) {
        return Fixtures.wireRoundTrip(message, encode, decode);
    }

    private static List<AcousticZone> zones() {
        List<AcousticZone> out = new ArrayList<>();
        for (ZoneShape shape : Fixtures.allShapes()) {
            out.add(Fixtures.richZone(shape));
        }
        return out;
    }

    private static List<AcousticBinding> bindings() {
        List<AcousticBinding> out = new ArrayList<>();
        for (BindingTarget target : Fixtures.allTargets()) {
            out.add(Fixtures.richBinding(target));
        }
        return out;
    }

    @Test
    void chunkAcousticData() {
        ChunkAcousticData msg = new ChunkAcousticData(0x0000_0007_FFFF_FFF9L, zones(), bindings());
        assertEquals(msg, roundTrip(msg, ChunkAcousticData::encode, ChunkAcousticData::decode));
    }

    @Test
    void zoneAndBindingDeltas() {
        AcousticZone zone = zones().get(0);
        AcousticBinding binding = bindings().get(0);
        UUID id = new UUID(5, 6);
        assertEquals(new ZoneUpsert(zone), roundTrip(new ZoneUpsert(zone), ZoneUpsert::encode, ZoneUpsert::decode));
        assertEquals(new ZoneRemove(id), roundTrip(new ZoneRemove(id), ZoneRemove::encode, ZoneRemove::decode));
        assertEquals(new BindingUpsert(binding),
                roundTrip(new BindingUpsert(binding), BindingUpsert::encode, BindingUpsert::decode));
        assertEquals(new BindingRemove(id),
                roundTrip(new BindingRemove(id), BindingRemove::encode, BindingRemove::decode));
    }

    @Test
    void entityBindingsSync() {
        EntityBindingsSync msg = new EntityBindingsSync(true, bindings());
        assertEquals(msg, roundTrip(msg, EntityBindingsSync::encode, EntityBindingsSync::decode));
        EntityBindingsSync empty = new EntityBindingsSync(false, List.of());
        assertEquals(empty, roundTrip(empty, EntityBindingsSync::encode, EntityBindingsSync::decode));
    }

    @Test
    void cues() {
        AcousticBinding binding = bindings().get(1);
        PlayBindingCue play = new PlayBindingCue(binding, BindingTrigger.REDSTONE_ANALOG, 10.5, 64.0, -3.25, 77, 9);
        assertEquals(play, roundTrip(play, PlayBindingCue::encode, PlayBindingCue::decode));
        PlayBindingCue block = new PlayBindingCue(binding, BindingTrigger.BLOCK_OPEN, 1, 2, 3, -1, -1);
        assertEquals(block, roundTrip(block, PlayBindingCue::encode, PlayBindingCue::decode));
        StopBindingCue stop = new StopBindingCue(new UUID(3, 4));
        assertEquals(stop, roundTrip(stop, StopBindingCue::encode, StopBindingCue::decode));
    }

    @Test
    void nonFiniteCuePositionBecomesZero() {
        FriendlyByteBuf b = buf();
        PlayBindingCue ok = new PlayBindingCue(bindings().get(0), BindingTrigger.BLOCK_OPEN, 0, 0, 0, -1, -1);
        ok.encode(b);
        // Overwrite the x double (after the binding, enum ordinal) is awkward; build the tail by hand instead.
        FriendlyByteBuf manual = buf();
        bindings().get(0).write(manual);
        manual.writeVarInt(BindingTrigger.BLOCK_OPEN.ordinal());
        manual.writeDouble(Double.NaN);
        manual.writeDouble(Double.POSITIVE_INFINITY);
        manual.writeDouble(1.0);
        manual.writeVarInt(0);
        manual.writeVarInt(0);
        PlayBindingCue decoded = PlayBindingCue.decode(manual);
        assertEquals(0.0, decoded.x());
        assertEquals(0.0, decoded.y());
        assertEquals(1.0, decoded.z());
    }

    @Test
    void settingsAndResults() {
        ServerSettings settings = new ServerSettings(true, true, 8_388_608, 52_428_800L, 1234L, 65536, false);
        assertEquals(settings, roundTrip(settings, ServerSettings::encode, ServerSettings::decode));
        EditResult result = new EditResult(42, false, "error.acoustic_architect.not_owner", List.of("a", "b"));
        assertEquals(result, roundTrip(result, EditResult::encode, EditResult::decode));
    }

    @Test
    void openTutorial() {
        assertEquals(new OpenTutorial("door_binding"),
                roundTrip(new OpenTutorial("door_binding"), OpenTutorial::encode, OpenTutorial::decode));
        assertEquals("", roundTrip(new OpenTutorial(""), OpenTutorial::encode, OpenTutorial::decode).chapter());
    }

    @Test
    void uploadMessages() {
        UploadInit init = new UploadInit(SHA, 176_478, AudioFormat.WAV, "Tone");
        assertEquals(init, roundTrip(init, UploadInit::encode, UploadInit::decode));
        for (UploadStatus.Status status : UploadStatus.Status.values()) {
            UploadStatus s = new UploadStatus(SHA, status, "error.acoustic_architect.upload_rate", 3);
            assertEquals(s, roundTrip(s, UploadStatus::encode, UploadStatus::decode));
        }
        byte[] data = new byte[AANetwork.UPLOAD_CHUNK_BYTES];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) i;
        }
        UploadChunk chunk = roundTrip(new UploadChunk(SHA, 7, data), UploadChunk::encode, UploadChunk::decode);
        assertEquals(7, chunk.index());
        assertArrayEquals(data, chunk.bytes());
    }

    @Test
    void uploadChunkFitsInOneCustomPayload() {
        // A serverbound custom payload may be at most 32767 bytes; the largest legal chunk message must fit.
        FriendlyByteBuf b = buf();
        new UploadChunk(SHA, Integer.MAX_VALUE, new byte[AANetwork.UPLOAD_CHUNK_BYTES]).encode(b);
        assertEquals(true, b.readableBytes() <= 32767, "payload is " + b.readableBytes());
    }

    @Test
    void downloadAndLibraryMessages() {
        byte[] data = {1, 2, 3, 4, 5};
        AudioChunk chunk = roundTrip(new AudioChunk(SHA, 2, 100_000, data), AudioChunk::encode, AudioChunk::decode);
        assertEquals(2, chunk.index());
        assertEquals(100_000, chunk.totalBytes());
        assertArrayEquals(data, chunk.bytes());
        assertEquals(new AudioUnavailable(SHA),
                roundTrip(new AudioUnavailable(SHA), AudioUnavailable::encode, AudioUnavailable::decode));
        assertEquals(new RequestAudio(SHA), roundTrip(new RequestAudio(SHA), RequestAudio::encode, RequestAudio::decode));
        roundTrip(new RequestLibrary(), RequestLibrary::encode, RequestLibrary::decode);
        LibraryList list = new LibraryList(List.of(
                new LibraryList.Entry(SHA, "Song", AudioFormat.OGG, 44100, 2, 441000L, "Steve", 12345L, true),
                new LibraryList.Entry("f".repeat(64), "Beep", AudioFormat.WAV, 22050, 1, 8000L, "Alex", 99L, false)));
        assertEquals(list, roundTrip(list, LibraryList::encode, LibraryList::decode));
    }

    @Test
    void editRequests() {
        AcousticZone zone = zones().get(1);
        AcousticBinding binding = bindings().get(0);
        UUID id = new UUID(1, 1);
        assertEquals(new UpsertZone(5, zone), roundTrip(new UpsertZone(5, zone), UpsertZone::encode, UpsertZone::decode));
        assertEquals(new DeleteZone(6, id), roundTrip(new DeleteZone(6, id), DeleteZone::encode, DeleteZone::decode));
        assertEquals(new UpsertBinding(7, binding),
                roundTrip(new UpsertBinding(7, binding), UpsertBinding::encode, UpsertBinding::decode));
        assertEquals(new DeleteBinding(8, id),
                roundTrip(new DeleteBinding(8, id), DeleteBinding::encode, DeleteBinding::decode));
        CreateFloodRoom flood = new CreateFloodRoom(9, new BlockPos(-5, 70, 12), zone);
        assertEquals(flood, roundTrip(flood, CreateFloodRoom::encode, CreateFloodRoom::decode));
    }

    // ---- malicious input ----

    @Test
    void oversizedZoneListIsRejected() {
        FriendlyByteBuf b = buf();
        b.writeLong(0L);
        b.writeVarInt(ChunkAcousticData.MAX_ZONES + 1);
        assertThrows(DecoderException.class, () -> ChunkAcousticData.decode(b));
        FriendlyByteBuf huge = buf();
        huge.writeLong(0L);
        huge.writeVarInt(Integer.MAX_VALUE);
        assertThrows(DecoderException.class, () -> ChunkAcousticData.decode(huge));
        FriendlyByteBuf negative = buf();
        negative.writeLong(0L);
        negative.writeVarInt(-1);
        assertThrows(DecoderException.class, () -> ChunkAcousticData.decode(negative));
    }

    @Test
    void oversizedBindingListIsRejected() {
        FriendlyByteBuf b = buf();
        b.writeLong(0L);
        b.writeVarInt(0);
        b.writeVarInt(ChunkAcousticData.MAX_BINDINGS + 1);
        assertThrows(DecoderException.class, () -> ChunkAcousticData.decode(b));
        FriendlyByteBuf sync = buf();
        sync.writeBoolean(true);
        sync.writeVarInt(EntityBindingsSync.MAX_BINDINGS + 1);
        assertThrows(DecoderException.class, () -> EntityBindingsSync.decode(sync));
    }

    @Test
    void oversizedByteArraysAreRejected() {
        FriendlyByteBuf up = buf();
        up.writeUtf(SHA);
        up.writeVarInt(0);
        up.writeVarInt(AANetwork.UPLOAD_CHUNK_BYTES + 1);
        up.writeBytes(new byte[AANetwork.UPLOAD_CHUNK_BYTES + 1]);
        assertThrows(DecoderException.class, () -> UploadChunk.decode(up));
        FriendlyByteBuf down = buf();
        down.writeUtf(SHA);
        down.writeVarInt(0);
        down.writeVarInt(1);
        down.writeVarInt(AudioChunk.MAX_CHUNK_BYTES + 1);
        down.writeBytes(new byte[AudioChunk.MAX_CHUNK_BYTES + 1]);
        assertThrows(DecoderException.class, () -> AudioChunk.decode(down));
        FriendlyByteBuf lying = buf();
        lying.writeUtf(SHA);
        lying.writeVarInt(0);
        lying.writeVarInt(Integer.MAX_VALUE);
        assertThrows(DecoderException.class, () -> UploadChunk.decode(lying));
    }

    @Test
    void oversizedStringsAreRejected() {
        FriendlyByteBuf name = buf();
        name.writeUtf(SHA);
        name.writeVarInt(10);
        name.writeVarInt(AudioFormat.OGG.ordinal());
        name.writeUtf("x".repeat(500), 1000);
        assertThrows(DecoderException.class, () -> UploadInit.decode(name));
        FriendlyByteBuf key = buf();
        key.writeVarInt(1);
        key.writeBoolean(true);
        key.writeUtf("k".repeat(500), 1000);
        key.writeVarInt(0);
        assertThrows(DecoderException.class, () -> EditResult.decode(key));
    }

    @Test
    void tooManyEditResultArgsAreRejected() {
        FriendlyByteBuf b = buf();
        b.writeVarInt(1);
        b.writeBoolean(false);
        b.writeUtf("k");
        b.writeVarInt(EditResult.MAX_ARGS + 1);
        assertThrows(DecoderException.class, () -> EditResult.decode(b));
    }

    @Test
    void oversizedLibraryIsRejected() {
        FriendlyByteBuf b = buf();
        b.writeVarInt(LibraryList.MAX_ENTRIES + 1);
        assertThrows(DecoderException.class, () -> LibraryList.decode(b));
    }

    @Test
    void malformedHashesAreRejected() {
        for (String bad : new String[] {"", "abc", "G".repeat(64), "A".repeat(64), "../".repeat(21) + "a"}) {
            FriendlyByteBuf b = buf();
            b.writeUtf(bad);
            assertThrows(DecoderException.class, () -> RequestAudio.decode(b), bad);
        }
        FriendlyByteBuf tooLong = buf();
        tooLong.writeUtf("a".repeat(65), 200);
        assertThrows(DecoderException.class, () -> AudioUnavailable.decode(tooLong));
    }

    @Test
    void outOfRangeEnumsAreRejected() {
        FriendlyByteBuf status = buf();
        status.writeUtf(SHA);
        status.writeVarInt(UploadStatus.Status.values().length);
        assertThrows(DecoderException.class, () -> UploadStatus.decode(status));
        FriendlyByteBuf format = buf();
        format.writeUtf(SHA);
        format.writeVarInt(1);
        format.writeVarInt(7);
        assertThrows(DecoderException.class, () -> UploadInit.decode(format));
    }

    @Test
    void truncatedMessagesAreRejected() {
        FriendlyByteBuf b = buf();
        new UpsertZone(1, zones().get(0)).encode(b);
        FriendlyByteBuf cut = new FriendlyByteBuf(b.copy(0, b.readableBytes() / 2));
        assertThrows(RuntimeException.class, () -> UpsertZone.decode(cut));
    }

    @Test
    void entityRuleWithNeitherTypeNorNameIsRejected() {
        FriendlyByteBuf b = buf();
        b.writeUUID(new UUID(1, 2));
        b.writeUUID(Fixtures.OWNER);
        b.writeUtf("Alex");
        b.writeUtf("x");
        b.writeByte(2);
        b.writeBoolean(false);
        b.writeBoolean(false);
        assertThrows(RuntimeException.class, () -> AcousticBinding.read(b));
    }
}
