package net.acousticarchitect.server.audio;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.c2s.RequestAudio;
import net.acousticarchitect.network.c2s.UploadChunk;
import net.acousticarchitect.network.c2s.UploadInit;
import net.acousticarchitect.network.s2c.AudioChunk;
import net.acousticarchitect.network.s2c.AudioUnavailable;
import net.acousticarchitect.network.s2c.LibraryList;
import net.acousticarchitect.network.s2c.ServerSettings;
import net.acousticarchitect.network.s2c.UploadStatus;
import net.acousticarchitect.server.Perms;
import net.acousticarchitect.storage.AudioFileStore;
import net.acousticarchitect.storage.QuotaLedger;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Per-world custom audio: the file store at {@code <world>/acoustic_architect/audio/}, the quota ledger, the library
 * index, the upload sessions and the paced downloads. Created when the server starts, dropped when it stops.
 * All members are used on the server thread only.
 */
public final class AudioService implements UploadService.Host {
    private static final Logger LOG = LoggerFactory.getLogger(AudioService.class);
    private static final int LIBRARY_MIN_TICKS = 20;
    private static final int SWEEP_PERIOD_TICKS = 20;

    @Nullable
    private static AudioService current;

    private final MinecraftServer server;
    private final Path root;
    private final AudioFileStore store;
    private final QuotaLedger ledger;
    private final LibraryIndex library;
    private final UploadService uploads;
    private final DownloadPacer pacer = new DownloadPacer();
    private final Map<UUID, Set<String>> readsInFlight = new HashMap<>();
    private final Object2LongOpenHashMap<UUID> lastLibraryRequest = new Object2LongOpenHashMap<>();
    private int tickCounter;

    private AudioService(MinecraftServer server, Path root, AudioFileStore store, QuotaLedger ledger,
                         LibraryIndex library) {
        this.server = server;
        this.root = root;
        this.store = store;
        this.ledger = ledger;
        this.library = library;
        this.uploads = new UploadService(store, ledger, library, AudioService::limits, System::nanoTime,
                Util.ioPool(), server::execute, this);
    }

    /** The service for the running server, or null if audio storage could not be opened. */
    @Nullable
    public static AudioService current() {
        return current;
    }

    /** Opens the world's audio storage. On failure custom audio stays disabled for this session. */
    public static void open(MinecraftServer server) {
        Path root = server.getWorldPath(LevelResource.ROOT).resolve("acoustic_architect").resolve("audio");
        try {
            AudioFileStore store = new AudioFileStore(root);
            QuotaLedger ledger = store.loadLedger();
            LibraryIndex library = LibraryIndex.loadFrom(root);
            current = new AudioService(server, root, store, ledger, library);
        } catch (IOException | RuntimeException e) {
            LOG.error("Custom audio storage at {} could not be opened; custom audio is disabled until restart", root, e);
            current = null;
        }
    }

    public static void close() {
        current = null;
    }

    private static UploadService.Limits limits() {
        AAConfig.Server cfg = AAConfig.SERVER;
        return new UploadService.Limits(cfg.allowCustomUploads.get(), cfg.uploadPermissionLevel.get(),
                cfg.maxSingleFileBytes.get(), cfg.maxStorageQuotaPerPlayerBytes.get(), cfg.uploadBytesPerSecond.get());
    }

    private static UploadService.Actor actor(ServerPlayer player) {
        return new UploadService.Actor(player.getUUID(), player.getGameProfile().getName(), Perms.level(player));
    }

    // ---- handlers (called from the C2S messages, on the server thread) ----

    public static void onUploadInit(ServerPlayer player, UploadInit msg) {
        AudioService service = current;
        if (service == null) {
            AANetwork.sendTo(player, new UploadStatus(msg.sha256(), UploadStatus.Status.REJECTED,
                    "error.acoustic_architect.upload_unavailable", 0));
            return;
        }
        service.uploads.init(actor(player), msg.sha256(), msg.byteSize(), msg.format(), msg.displayName());
    }

    public static void onUploadChunk(ServerPlayer player, UploadChunk msg) {
        AudioService service = current;
        if (service == null) {
            AANetwork.sendTo(player, new UploadStatus(msg.sha256(), UploadStatus.Status.REJECTED,
                    "error.acoustic_architect.upload_unavailable", 0));
            return;
        }
        service.uploads.chunk(actor(player), msg.sha256(), msg.index(), msg.bytes());
    }

    public static void onRequestAudio(ServerPlayer player, RequestAudio msg) {
        AudioService service = current;
        if (service == null) {
            AANetwork.sendTo(player, new AudioUnavailable(msg.sha256()));
            return;
        }
        service.requestAudio(player, msg.sha256());
    }

    public static void onRequestLibrary(ServerPlayer player) {
        AudioService service = current;
        if (service != null) {
            service.sendLibrary(player);
        }
    }

    // ---- downloads ----

    private void requestAudio(ServerPlayer player, String sha) {
        UUID id = player.getUUID();
        Set<String> reading = readsInFlight.get(id);
        if (reading != null && reading.contains(sha)) {
            return;
        }
        int inFlight = reading == null ? 0 : reading.size();
        if (!store.exists(sha) || inFlight + pacer.queuedCount(id) >= DownloadPacer.MAX_QUEUED_PER_PLAYER) {
            AANetwork.sendTo(player, new AudioUnavailable(sha));
            return;
        }
        if (reading == null) {
            reading = new HashSet<>();
            readsInFlight.put(id, reading);
        }
        reading.add(sha);
        Util.ioPool().execute(() -> {
            byte[] data;
            try {
                data = store.read(sha);
            } catch (IOException | RuntimeException e) {
                LOG.warn("Could not read stored audio {} for download", sha, e);
                data = null;
            }
            byte[] bytes = data;
            server.execute(() -> {
                Set<String> set = readsInFlight.get(id);
                if (set != null) {
                    set.remove(sha);
                    if (set.isEmpty()) {
                        readsInFlight.remove(id);
                    }
                }
                ServerPlayer target = server.getPlayerList().getPlayer(id);
                if (target == null) {
                    return;
                }
                if (bytes == null || bytes.length == 0 || !pacer.enqueue(id, sha, bytes)) {
                    AANetwork.sendTo(target, new AudioUnavailable(sha));
                }
            });
        });
    }

    /** Server tick: send due download chunks and sweep idle uploads. Does nothing when idle. */
    public void tick() {
        if (!pacer.isIdle()) {
            pacer.tick(AAConfig.SERVER.downloadBytesPerSecond.get(), this::sendChunk);
        }
        if (uploads.hasSessions() && ++tickCounter >= SWEEP_PERIOD_TICKS) {
            tickCounter = 0;
            uploads.sweep();
        }
    }

    private boolean sendChunk(UUID player, String sha, int index, int total, byte[] bytes) {
        ServerPlayer target = server.getPlayerList().getPlayer(player);
        if (target == null) {
            return false;
        }
        AANetwork.sendTo(target, new AudioChunk(sha, index, total, bytes));
        return true;
    }

    // ---- library and settings ----

    private void sendLibrary(ServerPlayer player) {
        long now = server.getTickCount();
        if (now - lastLibraryRequest.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < LIBRARY_MIN_TICKS) {
            return;
        }
        lastLibraryRequest.put(player.getUUID(), now);
        Set<String> own = ledger.filesOf(player.getUUID());
        List<LibraryList.Entry> entries = new ArrayList<>();
        for (LibraryIndex.Entry e : library.values()) {
            if (entries.size() >= LibraryList.MAX_ENTRIES) {
                break;
            }
            entries.add(new LibraryList.Entry(e.sha256(), e.displayName(), e.format(), e.sampleRate(), e.channels(),
                    e.totalFrames(), e.ownerName(), e.sizeBytes(), own.contains(e.sha256())));
        }
        AANetwork.sendTo(player, new LibraryList(entries));
    }

    /** Settings message for one player. */
    public static ServerSettings settingsFor(ServerPlayer player) {
        AAConfig.Server cfg = AAConfig.SERVER;
        AudioService service = current;
        int level = Perms.level(player);
        boolean canUpload = service != null && cfg.allowCustomUploads.get() && level >= cfg.uploadPermissionLevel.get();
        long used = service == null ? 0L : service.ledger.usage(player.getUUID());
        return new ServerSettings(cfg.allowCustomUploads.get(), canUpload, cfg.maxSingleFileBytes.get(),
                cfg.maxStorageQuotaPerPlayerBytes.get(), used, cfg.maxZoneVolumeBlocks.get(),
                level >= Perms.OP_LEVEL);
    }

    // ---- UploadService.Host ----

    @Override
    public void reply(UUID player, UploadStatus status) {
        ServerPlayer target = server.getPlayerList().getPlayer(player);
        if (target != null) {
            AANetwork.sendTo(target, status);
        }
    }

    @Override
    public void persist() {
        try {
            store.saveLedger(ledger);
            library.saveTo(root);
        } catch (IOException e) {
            LOG.error("Could not save the audio ledger/library in {}", root, e);
        }
    }

    @Override
    public void usageChanged(UUID player) {
        ServerPlayer target = server.getPlayerList().getPlayer(player);
        if (target != null) {
            AANetwork.sendTo(target, settingsFor(target));
        }
    }

    // ---- queries and maintenance used by zone validation and commands ----

    /** True if a file with this hash is stored. */
    public boolean hasFile(String sha256) {
        return store.exists(sha256);
    }

    /** Library metadata for a stored clip, or null. */
    @Nullable
    public LibraryIndex.Entry libraryEntry(String sha256) {
        return library.get(sha256);
    }

    public long usage(UUID owner) {
        return ledger.usage(owner);
    }

    public int fileCount(UUID owner) {
        return ledger.filesOf(owner).size();
    }

    /**
     * Removes every claim the player has and deletes files nobody else references.
     *
     * @return the number of files deleted from disk
     */
    public int purgePlayer(UUID owner) {
        Set<String> unreferenced = ledger.purge(owner);
        int deleted = 0;
        for (String sha : unreferenced) {
            try {
                if (store.delete(sha)) {
                    deleted++;
                }
            } catch (IOException e) {
                LOG.warn("Could not delete purged audio {}", sha, e);
            }
            library.remove(sha);
        }
        persist();
        usageChanged(owner);
        return deleted;
    }

    /** Library entries for every stored clip (a copy). */
    public List<LibraryIndex.Entry> libraryEntries() {
        return library.snapshot();
    }

    /** Hashes {@code owner} has claimed. */
    public Set<String> claimedBy(UUID owner) {
        return ledger.filesOf(owner);
    }

    /** Every stored hash this service knows about: the library plus anything the quota ledger charges for. */
    public Set<String> storedHashes() {
        Set<String> out = new HashSet<>(ledger.claimedFiles());
        for (LibraryIndex.Entry e : library.values()) {
            out.add(e.sha256());
        }
        return out;
    }

    /** Hashes of uploads in progress. */
    public Set<String> activeUploadHashes() {
        return uploads.activeHashes();
    }

    /** Size of a stored clip, or 0 if unknown. */
    public long sizeOf(String sha) {
        long size = ledger.sizeOf(sha);
        if (size == 0) {
            LibraryIndex.Entry e = library.get(sha);
            size = e == null ? 0L : e.sizeBytes();
        }
        return size;
    }

    /** Outcome of {@link #deleteFiles}. */
    public record GcResult(int deleted, int failed, long freedBytes) {
    }

    /**
     * Garbage-collects stored clips: releases every quota claim and library entry now (server thread), deletes the
     * files on the IO pool, then calls {@code done} back on the server thread. The caller decides which hashes are
     * safe to delete.
     */
    public void deleteFiles(java.util.Collection<String> shas, java.util.function.Consumer<GcResult> done) {
        List<String> list = new ArrayList<>(shas);
        long bytes = 0;
        Set<UUID> affected = new HashSet<>();
        for (String sha : list) {
            bytes += sizeOf(sha);
            affected.addAll(ledger.release(sha));
            library.remove(sha);
        }
        persist();
        for (UUID owner : affected) {
            usageChanged(owner);
        }
        long freed = bytes;
        Util.ioPool().execute(() -> {
            int deleted = 0;
            int failed = 0;
            for (String sha : list) {
                try {
                    if (store.delete(sha)) {
                        deleted++;
                    }
                } catch (IOException | RuntimeException e) {
                    failed++;
                    LOG.warn("Could not delete unreferenced audio {}", sha, e);
                }
            }
            GcResult result = new GcResult(deleted, failed, freed);
            server.execute(() -> done.accept(result));
        });
    }

    /** A player left: drop their sessions and queued downloads. */
    public void disconnect(UUID player) {
        uploads.disconnect(player);
        pacer.remove(player);
        readsInFlight.remove(player);
        lastLibraryRequest.removeLong(player);
    }

    /** The upload state machine (exposed for tests and the server tick). */
    public UploadService uploads() {
        return uploads;
    }
}
