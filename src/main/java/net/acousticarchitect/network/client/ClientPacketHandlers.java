package net.acousticarchitect.network.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.audio.DiscClient;
import net.acousticarchitect.client.ClientPredicates;
import net.acousticarchitect.client.CueSink;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.network.s2c.AudioChunk;
import net.acousticarchitect.network.s2c.AudioUnavailable;
import net.acousticarchitect.network.s2c.BindingRemove;
import net.acousticarchitect.network.s2c.BindingUpsert;
import net.acousticarchitect.network.s2c.ChunkAcousticData;
import net.acousticarchitect.network.s2c.DiscPlay;
import net.acousticarchitect.network.s2c.DiscStop;
import net.acousticarchitect.network.s2c.EditResult;
import net.acousticarchitect.network.s2c.EntityBindingsSync;
import net.acousticarchitect.network.s2c.GroupSync;
import net.acousticarchitect.network.s2c.LibraryList;
import net.acousticarchitect.network.s2c.PlayBindingCue;
import net.acousticarchitect.network.s2c.PredicateBitsSync;
import net.acousticarchitect.network.s2c.PredicateTableSync;
import net.acousticarchitect.network.s2c.ServerSettings;
import net.acousticarchitect.network.s2c.StopBindingCue;
import net.acousticarchitect.network.s2c.UploadStatus;
import net.acousticarchitect.network.s2c.WorldBindingsSync;
import net.acousticarchitect.network.s2c.ZoneRemove;
import net.acousticarchitect.network.s2c.ZoneUpsert;

/**
 * Client-thread handlers of every server-to-client message. Referenced only from the messages' client-side
 * dispatch, so a dedicated server never loads it.
 */
public final class ClientPacketHandlers {
    private ClientPacketHandlers() {
    }

    public static void onChunkData(ChunkAcousticData message) {
        ClientZoneCache.get().acceptChunk(message.chunkKey(), message.zones(), message.bindings());
    }

    public static void onZoneUpsert(ZoneUpsert message) {
        ClientZoneCache.get().putZone(message.zone());
    }

    public static void onZoneRemove(ZoneRemove message) {
        ClientZoneCache.get().removeZone(message.id());
    }

    public static void onBindingUpsert(BindingUpsert message) {
        ClientZoneCache.get().putBinding(message.binding());
    }

    public static void onBindingRemove(BindingRemove message) {
        ClientZoneCache.get().removeBinding(message.id());
    }

    public static void onEntityBindings(EntityBindingsSync message) {
        ClientZoneCache cache = ClientZoneCache.get();
        if (message.replace()) {
            List<UUID> stale = new ArrayList<>();
            for (AcousticBinding b : cache.bindings().values()) {
                if (b.target() instanceof BindingTarget.Entity || b.target() instanceof BindingTarget.EntityRule) {
                    stale.add(b.id());
                }
            }
            for (UUID id : stale) {
                cache.removeBinding(id);
            }
        }
        for (AcousticBinding binding : message.bindings()) {
            cache.putBinding(binding);
        }
    }

    public static void onWorldBindings(WorldBindingsSync message) {
        ClientZoneCache cache = ClientZoneCache.get();
        if (message.replace()) {
            cache.clearWorldBindings();
        }
        for (AcousticBinding binding : message.bindings()) {
            cache.putBinding(binding);
        }
    }

    /** Disabled groups changed: the mixer sees the new state on its next presence update and fades out what is off. */
    public static void onGroupSync(GroupSync message) {
        message.applyTo(ClientZoneCache.get().groups());
    }

    public static void onPlayCue(PlayBindingCue message) {
        CueSink.get().fire(message.binding(), message.trigger(), message.x(), message.y(), message.z(),
                message.entityId(), message.analogPower());
    }

    public static void onStopCue(StopBindingCue message) {
        CueSink.get().stop(message.bindingId());
    }

    public static void onDiscPlay(DiscPlay message) {
        DiscClient.play(message);
    }

    public static void onDiscStop(DiscStop message) {
        DiscClient.stop(message);
    }

    public static void onServerSettings(ServerSettings message) {
        ClientNetState.setSettings(message);
    }

    public static void onEditResult(EditResult message) {
        ClientNetState.completeEdit(message);
    }

    public static void onUploadStatus(UploadStatus message) {
        ClientNetState.uploadStatus(message);
    }

    public static void onAudioChunk(AudioChunk message) {
        NetworkAudioFetcher fetcher = NetworkAudioFetcher.current();
        if (fetcher != null) {
            fetcher.onChunk(message);
        }
    }

    public static void onAudioUnavailable(AudioUnavailable message) {
        NetworkAudioFetcher fetcher = NetworkAudioFetcher.current();
        if (fetcher != null) {
            fetcher.onUnavailable(message.sha256());
        }
    }

    public static void onPredicateTable(PredicateTableSync message) {
        ClientPredicates.get().replace(message.ids(), message.predicates());
    }

    public static void onPredicateBits(PredicateBitsSync message) {
        ClientPredicates.get().setBits(message.words());
    }

    public static void onLibraryList(LibraryList message) {
        ClientNetState.setLibrary(message.entries());
    }
}
