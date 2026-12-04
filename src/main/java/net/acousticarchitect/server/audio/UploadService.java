package net.acousticarchitect.server.audio;

import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.UploadStatus;
import net.acousticarchitect.network.s2c.UploadStatus.Status;
import net.acousticarchitect.storage.AudioFileStore;
import net.acousticarchitect.storage.AudioInfo;
import net.acousticarchitect.storage.AudioValidator;
import net.acousticarchitect.storage.ChunkedTransferAssembler;
import net.acousticarchitect.storage.ChunkedTransferAssembler.ChunkResult;
import net.acousticarchitect.storage.QuotaLedger;
import net.acousticarchitect.storage.Sha256;
import net.acousticarchitect.storage.StoredFormat;
import net.acousticarchitect.storage.TokenBucket;
import net.acousticarchitect.storage.ValidationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The server side of the upload protocol: one session per player at a time, a per-player token bucket on chunk
 * bytes, idle timeout, and the final hash and format check before a file is committed and charged to the uploader.
 *
 * <p>Everything except the final hash/validate/disk step runs on the server thread. That step runs on
 * {@code io} and finishes on {@code main}. Time and executors are injected so the state machine is testable.
 */
public final class UploadService {
    private static final Logger LOG = LoggerFactory.getLogger(UploadService.class);
    /** A session with no chunk for this long is dropped. */
    public static final long IDLE_TIMEOUT_NANOS = 60_000_000_000L;

    /** Config values the service needs, read fresh on every request so a reload takes effect. */
    public record Limits(boolean allowUploads, int permissionLevel, int maxSingleFileBytes, long quotaBytes,
                         int bytesPerSecond) {
    }

    /** The uploading player. */
    public record Actor(UUID id, String name, int permissionLevel) {
    }

    /** What happens around the service: sending replies and saving state. */
    public interface Host {
        void reply(UUID player, UploadStatus status);

        /** The ledger or library changed; write them to disk. */
        void persist();

        /** The player's quota usage changed (send fresh settings). */
        void usageChanged(UUID player);
    }

    private static final class Session {
        final String sha256;
        final int byteSize;
        final String displayName;
        final ChunkedTransferAssembler assembler;
        long lastActivityNanos;
        boolean finalizing;

        Session(String sha256, int byteSize, String displayName, ChunkedTransferAssembler assembler, long now) {
            this.sha256 = sha256;
            this.byteSize = byteSize;
            this.displayName = displayName;
            this.assembler = assembler;
            this.lastActivityNanos = now;
        }
    }

    private record BucketEntry(int rate, TokenBucket bucket) {
    }

    private final AudioFileStore store;
    private final QuotaLedger ledger;
    private final LibraryIndex library;
    private final Supplier<Limits> limits;
    private final LongSupplier nanoClock;
    private final Executor io;
    private final Executor main;
    private final Host host;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, BucketEntry> buckets = new HashMap<>();

    public UploadService(AudioFileStore store, QuotaLedger ledger, LibraryIndex library, Supplier<Limits> limits,
                         LongSupplier nanoClock, Executor io, Executor main, Host host) {
        this.store = store;
        this.ledger = ledger;
        this.library = library;
        this.limits = limits;
        this.nanoClock = nanoClock;
        this.io = io;
        this.main = main;
        this.host = host;
    }

    /** A player announces a file. */
    public void init(Actor actor, String sha, int byteSize, AudioFormat declaredFormat, String displayName) {
        Limits lim = limits.get();
        long now = nanoClock.getAsLong();
        if (!lim.allowUploads()) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_disabled");
            return;
        }
        if (actor.permissionLevel() < lim.permissionLevel()) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_no_permission");
            return;
        }
        if (!Sha256.isValidHex(sha)) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_bad_hash");
            return;
        }
        if (byteSize < 1) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_empty");
            return;
        }
        if (byteSize > lim.maxSingleFileBytes()) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_too_large");
            return;
        }
        Session existing = sessions.get(actor.id());
        if (existing != null) {
            if (!existing.finalizing && now - existing.lastActivityNanos > IDLE_TIMEOUT_NANOS) {
                sessions.remove(actor.id());
            } else if (!existing.finalizing && existing.sha256.equals(sha)) {
                existing.lastActivityNanos = now;
                host.reply(actor.id(), new UploadStatus(sha, Status.NEED_CHUNKS, "",
                        Math.max(0, existing.assembler.nextMissing())));
                return;
            } else {
                reject(actor.id(), sha, "error.acoustic_architect.upload_busy");
                return;
            }
        }
        if (store.exists(sha)) {
            claimExisting(actor, sha, displayName, lim);
            return;
        }
        if (ledger.check(actor.id(), sha, byteSize, lim.quotaBytes()) == QuotaLedger.CheckResult.OVER_QUOTA) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_quota");
            return;
        }
        ChunkedTransferAssembler assembler;
        try {
            assembler = new ChunkedTransferAssembler(sha, byteSize, AANetwork.UPLOAD_CHUNK_BYTES,
                    lim.maxSingleFileBytes());
        } catch (IllegalArgumentException e) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_too_large");
            return;
        }
        sessions.put(actor.id(), new Session(sha, byteSize, displayName, assembler, now));
        BucketEntry entry = buckets.get(actor.id());
        if (entry == null || entry.rate() != lim.bytesPerSecond()) {
            long burst = Math.max(lim.bytesPerSecond(), 2L * AANetwork.UPLOAD_CHUNK_BYTES);
            buckets.put(actor.id(), new BucketEntry(lim.bytesPerSecond(),
                    new TokenBucket(lim.bytesPerSecond(), burst, nanoClock)));
        }
        host.reply(actor.id(), new UploadStatus(sha, Status.NEED_CHUNKS, "", 0));
    }

    private void claimExisting(Actor actor, String sha, String displayName, Limits lim) {
        long size;
        try {
            size = store.find(sha).map(AudioFileStore.StoredFile::size).orElse(-1L);
        } catch (IOException e) {
            LOG.warn("Could not stat stored audio {}", sha, e);
            size = -1L;
        }
        if (size < 1) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_io");
            return;
        }
        QuotaLedger.CheckResult check = ledger.check(actor.id(), sha, size, lim.quotaBytes());
        if (check == QuotaLedger.CheckResult.OVER_QUOTA) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_quota");
            return;
        }
        if (check == QuotaLedger.CheckResult.OK) {
            ledger.claim(actor.id(), sha, size);
            host.persist();
            host.usageChanged(actor.id());
        }
        if (library.get(sha) == null) {
            describeStoredFile(actor, sha, displayName, size);
        }
        host.reply(actor.id(), new UploadStatus(sha, Status.ALREADY_EXISTS, "", 0));
    }

    /** A stored file without a library entry (lost index): read and validate it off-thread, then list it. */
    private void describeStoredFile(Actor actor, String sha, String displayName, long size) {
        int maxBytes = limits.get().maxSingleFileBytes();
        io.execute(() -> {
            try {
                byte[] data = store.read(sha);
                if (AudioValidator.validate(data, Math.max(maxBytes, data.length)) instanceof ValidationResult.Valid v) {
                    main.execute(() -> {
                        if (library.get(sha) == null) {
                            library.put(entryFor(actor, sha, displayName, v.info(), size));
                            host.persist();
                        }
                    });
                }
            } catch (IOException | RuntimeException e) {
                LOG.warn("Could not describe stored audio {}", sha, e);
            }
        });
    }

    /** One chunk of the player's current upload. */
    public void chunk(Actor actor, String sha, int index, byte[] data) {
        Session session = sessions.get(actor.id());
        if (session == null || !session.sha256.equals(sha)) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_no_session");
            return;
        }
        if (session.finalizing) {
            reject(actor.id(), sha, "error.acoustic_architect.upload_busy");
            return;
        }
        long now = nanoClock.getAsLong();
        session.lastActivityNanos = now;
        int chunkCount = session.assembler.chunkCount();
        long expected = index < 0 || index >= chunkCount ? -1
                : Math.min((long) AANetwork.UPLOAD_CHUNK_BYTES,
                        session.byteSize - (long) index * AANetwork.UPLOAD_CHUNK_BYTES);
        if (expected < 0 || data == null || data.length != expected) {
            sessions.remove(actor.id());
            reject(actor.id(), sha, "error.acoustic_architect.upload_bad_chunk");
            return;
        }
        BucketEntry bucket = buckets.get(actor.id());
        if (bucket != null && !bucket.bucket().tryConsume(data.length)) {
            host.reply(actor.id(), new UploadStatus(sha, Status.RETRY_LATER, "error.acoustic_architect.upload_rate",
                    index));
            return;
        }
        ChunkResult result = session.assembler.accept(index, data);
        switch (result) {
            case ACCEPTED, DUPLICATE -> host.reply(actor.id(), new UploadStatus(sha, Status.NEED_CHUNKS, "",
                    Math.max(0, session.assembler.nextMissing())));
            case COMPLETE -> finish(actor, session);
            case OUT_OF_RANGE, BAD_SIZE -> {
                sessions.remove(actor.id());
                reject(actor.id(), sha, "error.acoustic_architect.upload_bad_chunk");
            }
        }
    }

    private void finish(Actor actor, Session session) {
        session.finalizing = true;
        int maxBytes = limits.get().maxSingleFileBytes();
        io.execute(() -> {
            ChunkedTransferAssembler.FinishResult finished = session.assembler.finish();
            if (!(finished instanceof ChunkedTransferAssembler.FinishResult.Verified verified)) {
                main.execute(() -> abort(actor.id(), session, "error.acoustic_architect.upload_hash_mismatch"));
                return;
            }
            ValidationResult validation = AudioValidator.validate(verified.data(), maxBytes);
            if (!(validation instanceof ValidationResult.Valid valid)) {
                main.execute(() -> abort(actor.id(), session, "error.acoustic_architect.upload_invalid_audio"));
                return;
            }
            try {
                store.commit(session.sha256, valid.info().format(), verified.data());
            } catch (IOException | RuntimeException e) {
                LOG.warn("Could not store uploaded audio {}", session.sha256, e);
                main.execute(() -> abort(actor.id(), session, "error.acoustic_architect.upload_io"));
                return;
            }
            main.execute(() -> complete(actor, session, valid.info()));
        });
    }

    private void complete(Actor actor, Session session, AudioInfo info) {
        sessions.remove(actor.id());
        long size = session.byteSize;
        Limits lim = limits.get();
        if (ledger.check(actor.id(), session.sha256, size, lim.quotaBytes()) == QuotaLedger.CheckResult.OVER_QUOTA) {
            if (!ledger.isReferenced(session.sha256)) {
                try {
                    store.delete(session.sha256);
                } catch (IOException e) {
                    LOG.warn("Could not remove over-quota upload {}", session.sha256, e);
                }
            }
            reject(actor.id(), session.sha256, "error.acoustic_architect.upload_quota");
            return;
        }
        ledger.claim(actor.id(), session.sha256, size);
        if (library.get(session.sha256) == null) {
            library.put(entryFor(actor, session.sha256, session.displayName, info, size));
        }
        host.persist();
        host.usageChanged(actor.id());
        host.reply(actor.id(), new UploadStatus(session.sha256, Status.COMPLETE, "", 0));
    }

    private void abort(UUID player, Session session, String reasonKey) {
        sessions.remove(player);
        reject(player, session.sha256, reasonKey);
    }

    private static LibraryIndex.Entry entryFor(Actor actor, String sha, String displayName, AudioInfo info, long size) {
        AudioFormat format = info.format() == StoredFormat.OGG ? AudioFormat.OGG : AudioFormat.WAV;
        String name = displayName == null || displayName.isBlank() ? sha.substring(0, 8) : displayName.strip();
        return new LibraryIndex.Entry(sha, name, format, info.sampleRate(), info.channels(), info.totalFrames(),
                actor.id(), actor.name(), size);
    }

    private void reject(UUID player, String sha, String reasonKey) {
        host.reply(player, new UploadStatus(Sha256.isValidHex(sha) ? sha : "0".repeat(64), Status.REJECTED,
                reasonKey, 0));
    }

    /** Drops sessions idle for over a minute and tells their owners. Cheap when there are none. */
    public void sweep() {
        if (sessions.isEmpty()) {
            return;
        }
        long now = nanoClock.getAsLong();
        Iterator<Map.Entry<UUID, Session>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Session> e = it.next();
            Session s = e.getValue();
            if (!s.finalizing && now - s.lastActivityNanos > IDLE_TIMEOUT_NANOS) {
                it.remove();
                reject(e.getKey(), s.sha256, "error.acoustic_architect.upload_timeout");
            }
        }
    }

    /** True while any upload session exists (the tick handler only sweeps then). */
    public boolean hasSessions() {
        return !sessions.isEmpty();
    }

    /** Hashes of the uploads in progress (a copy), so garbage collection leaves them alone. */
    public java.util.Set<String> activeHashes() {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Session s : sessions.values()) {
            out.add(s.sha256);
        }
        return out;
    }

    /** Forget everything about a player who left. */
    public void disconnect(UUID player) {
        sessions.remove(player);
        buckets.remove(player);
    }

    /** True if the player has an upload in progress. */
    public boolean hasSession(UUID player) {
        return sessions.containsKey(player);
    }
}
