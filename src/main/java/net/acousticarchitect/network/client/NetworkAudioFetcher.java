package net.acousticarchitect.network.client;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;
import net.acousticarchitect.client.AudioFetcher;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.c2s.RequestAudio;
import net.acousticarchitect.network.s2c.AudioChunk;
import net.acousticarchitect.storage.ChunkedTransferAssembler;
import net.acousticarchitect.storage.ClientAudioCache;
import net.acousticarchitect.storage.Sha256;
import net.acousticarchitect.storage.StoredFormat;
import net.minecraft.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link AudioFetcher} on top of the server's download stream and the client's LRU disk cache. A file is requested
 * once, reassembled from its 32 KiB chunks, hash-verified, and written to the cache on the IO pool, never on the
 * client thread. State is touched from the client thread only, except the cached-path map, which the IO thread
 * prunes when the cache evicts.
 */
public final class NetworkAudioFetcher implements AudioFetcher {
    private static final Logger LOG = LoggerFactory.getLogger(NetworkAudioFetcher.class);
    /** A download with no progress for this long is asked for again. */
    static final long STALL_MILLIS = 30_000L;
    /** After the server says a file is unavailable, do not ask again for this long. */
    static final long UNAVAILABLE_MILLIS = 60_000L;
    /** Recency of a cached file is written back to disk at most this often. */
    static final long TOUCH_MILLIS = 60_000L;
    /** Largest file accepted (the server's own config maximum). */
    static final int MAX_FILE_BYTES = 64 * 1024 * 1024;

    private static final class Download {
        @Nullable
        ChunkedTransferAssembler assembler;
        long lastProgressMillis;
        boolean finishing;

        Download(long now) {
            this.lastProgressMillis = now;
        }
    }

    @Nullable
    private static NetworkAudioFetcher current;

    private final ClientAudioCache cache;
    private final Consumer<String> requestSender;
    private final Executor io;
    private final Executor clientThread;
    private final LongSupplier millisClock;
    private final ConcurrentHashMap<String, Path> known = new ConcurrentHashMap<>();
    private final Object2ObjectOpenHashMap<String, Download> inFlight = new Object2ObjectOpenHashMap<>();
    private final Object2LongOpenHashMap<String> unavailableUntil = new Object2LongOpenHashMap<>();
    private final Object2LongOpenHashMap<String> lastTouch = new Object2LongOpenHashMap<>();

    public NetworkAudioFetcher(ClientAudioCache cache, Consumer<String> requestSender, Executor io,
                               Executor clientThread, LongSupplier millisClock) {
        this.cache = cache;
        this.requestSender = requestSender;
        this.io = io;
        this.clientThread = clientThread;
        this.millisClock = millisClock;
    }

    /** Creates the fetcher for this client, makes it the target of audio packets and installs it. */
    public static NetworkAudioFetcher install(ClientAudioCache cache, Executor clientThread) {
        NetworkAudioFetcher fetcher = new NetworkAudioFetcher(cache,
                sha -> AANetwork.sendToServer(new RequestAudio(sha)), Util.ioPool(), clientThread,
                System::currentTimeMillis);
        current = fetcher;
        AudioFetcher.install(fetcher);
        return fetcher;
    }

    @Nullable
    static NetworkAudioFetcher current() {
        return current;
    }

    @Override
    public Optional<Path> cached(String sha256) {
        Path path = known.get(sha256);
        long now = millisClock.getAsLong();
        if (path != null) {
            if (now - lastTouch.getOrDefault(sha256, 0L) > TOUCH_MILLIS) {
                lastTouch.put(sha256, now);
                io.execute(() -> touch(sha256));
            }
            return Optional.of(path);
        }
        if (!Sha256.isValidHex(sha256) || !cache.contains(sha256)) {
            return Optional.empty();
        }
        try {
            Optional<Path> found = cache.get(sha256);
            found.ifPresent(p -> {
                known.put(sha256, p);
                lastTouch.put(sha256, now);
            });
            return found;
        } catch (IOException e) {
            LOG.warn("Could not open cached audio {}", sha256, e);
            return Optional.empty();
        }
    }

    private void touch(String sha256) {
        try {
            cache.get(sha256);
        } catch (IOException e) {
            LOG.debug("Could not refresh cache recency of {}", sha256, e);
        }
    }

    @Override
    public void request(String sha256) {
        if (!Sha256.isValidHex(sha256) || known.containsKey(sha256)) {
            return;
        }
        long now = millisClock.getAsLong();
        Download existing = inFlight.get(sha256);
        if (existing != null) {
            if (existing.finishing || now - existing.lastProgressMillis < STALL_MILLIS) {
                return;
            }
        } else if (unavailableUntil.getOrDefault(sha256, 0L) > now || cache.contains(sha256)) {
            return;
        }
        inFlight.put(sha256, new Download(now));
        requestSender.accept(sha256);
    }

    @Override
    public boolean isDownloading(String sha256) {
        return inFlight.containsKey(sha256);
    }

    /** One chunk of a requested file arrived (client thread). Unsolicited chunks are ignored. */
    void onChunk(AudioChunk chunk) {
        Download download = inFlight.get(chunk.sha256());
        if (download == null || download.finishing) {
            return;
        }
        download.lastProgressMillis = millisClock.getAsLong();
        try {
            if (download.assembler == null) {
                if (chunk.totalBytes() < 1 || chunk.totalBytes() > MAX_FILE_BYTES) {
                    fail(chunk.sha256());
                    return;
                }
                download.assembler = new ChunkedTransferAssembler(chunk.sha256(), chunk.totalBytes(),
                        ChunkedTransferAssembler.CHUNK_SIZE, MAX_FILE_BYTES);
            }
        } catch (IllegalArgumentException e) {
            fail(chunk.sha256());
            return;
        }
        ChunkedTransferAssembler assembler = download.assembler;
        switch (assembler.accept(chunk.index(), chunk.bytes())) {
            case ACCEPTED, DUPLICATE -> {
                // Waiting for more chunks.
            }
            case COMPLETE -> {
                download.finishing = true;
                io.execute(() -> finish(chunk.sha256(), assembler));
            }
            case OUT_OF_RANGE, BAD_SIZE -> fail(chunk.sha256());
        }
    }

    /** The server cannot provide the file (client thread). */
    void onUnavailable(String sha256) {
        if (inFlight.remove(sha256) != null) {
            unavailableUntil.put(sha256, millisClock.getAsLong() + UNAVAILABLE_MILLIS);
        }
    }

    private void fail(String sha256) {
        inFlight.remove(sha256);
        unavailableUntil.put(sha256, millisClock.getAsLong() + UNAVAILABLE_MILLIS);
    }

    /** Runs on the IO pool: verify the hash, sniff the format, write the cache file. */
    private void finish(String sha256, ChunkedTransferAssembler assembler) {
        Path stored = null;
        ChunkedTransferAssembler.FinishResult result = assembler.finish();
        if (result instanceof ChunkedTransferAssembler.FinishResult.Verified verified) {
            StoredFormat format = sniff(verified.data());
            if (format != null) {
                try {
                    stored = cache.put(sha256, format, verified.data());
                    known.keySet().removeIf(key -> !cache.contains(key));
                } catch (IOException | RuntimeException e) {
                    LOG.warn("Could not cache downloaded audio {}", sha256, e);
                }
            } else {
                LOG.warn("Downloaded audio {} is neither Ogg nor WAV", sha256);
            }
        } else {
            LOG.warn("Downloaded audio {} failed its hash check", sha256);
        }
        Path result2 = stored;
        clientThread.execute(() -> {
            inFlight.remove(sha256);
            if (result2 != null) {
                known.put(sha256, result2);
                lastTouch.put(sha256, millisClock.getAsLong());
            } else {
                unavailableUntil.put(sha256, millisClock.getAsLong() + UNAVAILABLE_MILLIS);
            }
        });
    }

    @Nullable
    private static StoredFormat sniff(byte[] data) {
        if (data.length >= 4 && data[0] == 'O' && data[1] == 'g' && data[2] == 'g' && data[3] == 'S') {
            return StoredFormat.OGG;
        }
        if (data.length >= 4 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F') {
            return StoredFormat.WAV;
        }
        return null;
    }

    /** Disconnected: forget downloads in progress (cached files stay; they are content-addressed). */
    public void onDisconnect() {
        inFlight.clear();
        unavailableUntil.clear();
    }

    /** Forget the installed instance's downloads, if any (client logout). */
    public static void disconnectCurrent() {
        NetworkAudioFetcher fetcher = current;
        if (fetcher != null) {
            fetcher.onDisconnect();
        }
    }
}
