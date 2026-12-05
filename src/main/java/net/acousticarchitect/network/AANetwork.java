package net.acousticarchitect.network;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.network.c2s.BurnDisc;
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
import net.acousticarchitect.network.s2c.DiscPlay;
import net.acousticarchitect.network.s2c.DiscStop;
import net.acousticarchitect.network.s2c.EditResult;
import net.acousticarchitect.network.s2c.EntityBindingsSync;
import net.acousticarchitect.network.s2c.LibraryList;
import net.acousticarchitect.network.s2c.OpenTutorial;
import net.acousticarchitect.network.s2c.PlayBindingCue;
import net.acousticarchitect.network.s2c.PredicateBitsSync;
import net.acousticarchitect.network.s2c.PredicateTableSync;
import net.acousticarchitect.network.s2c.ServerSettings;
import net.acousticarchitect.network.s2c.StopBindingCue;
import net.acousticarchitect.network.s2c.UploadStatus;
import net.acousticarchitect.network.s2c.GroupSync;
import net.acousticarchitect.network.s2c.WorldBindingsSync;
import net.acousticarchitect.network.s2c.ZoneRemove;
import net.acousticarchitect.network.s2c.ZoneUpsert;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** The mod's single {@link SimpleChannel} and the registration of every message. */
public final class AANetwork {
    /** Bump when any message layout changes; client and server must match exactly. */
    public static final String PROTOCOL_VERSION = "3";
    /**
     * Upload chunk payload size. A C2S custom payload is capped at 32767 bytes in 1.20.1, so the 32 KiB
     * {@code ChunkedTransferAssembler.CHUNK_SIZE} cannot be used for uploads (downloads, S2C, use it).
     */
    public static final int UPLOAD_CHUNK_BYTES = 32_000;

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            CoreCodec.parseId(AcousticArchitect.MOD_ID + ":main"), () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private static boolean registered;

    private AANetwork() {
    }

    /** Registers all messages. Call once from common setup. */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        int id = 0;
        s2c(id++, ChunkAcousticData.class, ChunkAcousticData::encode, ChunkAcousticData::decode, ChunkAcousticData::handle);
        s2c(id++, ZoneUpsert.class, ZoneUpsert::encode, ZoneUpsert::decode, ZoneUpsert::handle);
        s2c(id++, ZoneRemove.class, ZoneRemove::encode, ZoneRemove::decode, ZoneRemove::handle);
        s2c(id++, BindingUpsert.class, BindingUpsert::encode, BindingUpsert::decode, BindingUpsert::handle);
        s2c(id++, BindingRemove.class, BindingRemove::encode, BindingRemove::decode, BindingRemove::handle);
        s2c(id++, EntityBindingsSync.class, EntityBindingsSync::encode, EntityBindingsSync::decode, EntityBindingsSync::handle);
        s2c(id++, PlayBindingCue.class, PlayBindingCue::encode, PlayBindingCue::decode, PlayBindingCue::handle);
        s2c(id++, StopBindingCue.class, StopBindingCue::encode, StopBindingCue::decode, StopBindingCue::handle);
        s2c(id++, ServerSettings.class, ServerSettings::encode, ServerSettings::decode, ServerSettings::handle);
        s2c(id++, EditResult.class, EditResult::encode, EditResult::decode, EditResult::handle);
        s2c(id++, UploadStatus.class, UploadStatus::encode, UploadStatus::decode, UploadStatus::handle);
        s2c(id++, AudioChunk.class, AudioChunk::encode, AudioChunk::decode, AudioChunk::handle);
        s2c(id++, AudioUnavailable.class, AudioUnavailable::encode, AudioUnavailable::decode, AudioUnavailable::handle);
        s2c(id++, LibraryList.class, LibraryList::encode, LibraryList::decode, LibraryList::handle);
        c2s(id++, UpsertZone.class, UpsertZone::encode, UpsertZone::decode, UpsertZone::handle);
        c2s(id++, DeleteZone.class, DeleteZone::encode, DeleteZone::decode, DeleteZone::handle);
        c2s(id++, UpsertBinding.class, UpsertBinding::encode, UpsertBinding::decode, UpsertBinding::handle);
        c2s(id++, DeleteBinding.class, DeleteBinding::encode, DeleteBinding::decode, DeleteBinding::handle);
        c2s(id++, CreateFloodRoom.class, CreateFloodRoom::encode, CreateFloodRoom::decode, CreateFloodRoom::handle);
        c2s(id++, UploadInit.class, UploadInit::encode, UploadInit::decode, UploadInit::handle);
        c2s(id++, UploadChunk.class, UploadChunk::encode, UploadChunk::decode, UploadChunk::handle);
        c2s(id++, RequestAudio.class, RequestAudio::encode, RequestAudio::decode, RequestAudio::handle);
        c2s(id++, RequestLibrary.class, RequestLibrary::encode, RequestLibrary::decode, RequestLibrary::handle);
        // Added after the first release of the list above: new messages go at the end so existing ids never move.
        s2c(id++, OpenTutorial.class, OpenTutorial::encode, OpenTutorial::decode, OpenTutorial::handle);
        s2c(id++, PredicateTableSync.class, PredicateTableSync::encode, PredicateTableSync::decode, PredicateTableSync::handle);
        s2c(id++, PredicateBitsSync.class, PredicateBitsSync::encode, PredicateBitsSync::decode, PredicateBitsSync::handle);
        // Wave J: custom discs.
        s2c(id++, DiscPlay.class, DiscPlay::encode, DiscPlay::decode, DiscPlay::handle);
        s2c(id++, DiscStop.class, DiscStop::encode, DiscStop::decode, DiscStop::handle);
        c2s(id++, BurnDisc.class, BurnDisc::encode, BurnDisc::decode, BurnDisc::handle);
        // Protocol 3 (wave J).
        s2c(id++, WorldBindingsSync.class, WorldBindingsSync::encode, WorldBindingsSync::decode, WorldBindingsSync::handle);
        s2c(id, GroupSync.class, GroupSync::encode, GroupSync::decode, GroupSync::handle);
    }

    /** Sends a message to one player without allocating a distributor. */
    public static void sendTo(ServerPlayer player, Object message) {
        CHANNEL.sendTo(message, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
    }

    /** Sends a message from the client to the server. */
    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    private static <M> void s2c(int id, Class<M> type, BiConsumer<M, FriendlyByteBuf> encoder,
                                Function<FriendlyByteBuf, M> decoder,
                                BiConsumer<M, Supplier<NetworkEvent.Context>> handler) {
        CHANNEL.messageBuilder(type, id, NetworkDirection.PLAY_TO_CLIENT).encoder(encoder).decoder(decoder)
                .consumerMainThread(handler).add();
    }

    private static <M> void c2s(int id, Class<M> type, BiConsumer<M, FriendlyByteBuf> encoder,
                                Function<FriendlyByteBuf, M> decoder,
                                BiConsumer<M, Supplier<NetworkEvent.Context>> handler) {
        CHANNEL.messageBuilder(type, id, NetworkDirection.PLAY_TO_SERVER).encoder(encoder).decoder(decoder)
                .consumerMainThread(handler).add();
    }
}
