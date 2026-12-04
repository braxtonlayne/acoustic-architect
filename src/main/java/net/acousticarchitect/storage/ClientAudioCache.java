package net.acousticarchitect.storage;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

/**
 * Client-side LRU disk cache of downloaded audio: {@code <dir>/<sha256>.<ogg|wav>}. Recency is kept in memory
 * and mirrored into each file's last-modified time, so the order survives a restart. Public methods are
 * synchronized because the downloader runs on a network thread.
 */
public final class ClientAudioCache {
    private record Entry(String sha256, StoredFormat format, long size) {
    }

    private record Found(long modifiedMillis, String sha256, StoredFormat format, long size) {
    }

    private final Path dir;
    private final long maxBytes;
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);
    private long totalBytes;

    /**
     * Opens the cache directory, deletes leftover {@code .tmp} files, indexes valid entries oldest-first
     * and evicts until the total fits {@code maxBytes}.
     */
    public ClientAudioCache(Path dir, long maxBytes) throws IOException {
        if (dir == null) {
            throw new IllegalArgumentException("dir is required");
        }
        if (maxBytes < 1) {
            throw new IllegalArgumentException("maxBytes must be at least 1");
        }
        this.dir = dir.toAbsolutePath().normalize();
        this.maxBytes = maxBytes;
        Files.createDirectories(this.dir);
        List<Found> found = scan();
        found.sort(Comparator.comparingLong(Found::modifiedMillis));
        for (Found f : found) {
            if (entries.containsKey(f.sha256())) {
                Files.deleteIfExists(pathOf(f.sha256(), f.format()));
                continue;
            }
            entries.put(f.sha256(), new Entry(f.sha256(), f.format(), f.size()));
            totalBytes += f.size();
        }
        evictToFit();
    }

    /** Returns the cached file for {@code sha256} and marks it most recently used. */
    public synchronized Optional<Path> get(String sha256) throws IOException {
        if (!Sha256.isValidHex(sha256)) {
            return Optional.empty();
        }
        Entry entry = entries.get(sha256);
        if (entry == null) {
            return Optional.empty();
        }
        Path path = pathOf(entry.sha256(), entry.format());
        if (!Files.isRegularFile(path)) {
            entries.remove(sha256);
            totalBytes -= entry.size();
            return Optional.empty();
        }
        Files.setLastModifiedTime(path, FileTime.fromMillis(System.currentTimeMillis()));
        return Optional.of(path);
    }

    /**
     * Stores {@code data} under {@code sha256} after re-hashing it, then evicts least-recently-used files
     * until the total fits the limit.
     *
     * @throws IllegalArgumentException if the hash is malformed or the data is null or empty
     * @throws IOException              if the bytes do not hash to {@code sha256}, the file is larger than the
     *                                  whole cache, or the write fails
     */
    public synchronized Path put(String sha256, StoredFormat format, byte[] data) throws IOException {
        if (!Sha256.isValidHex(sha256)) {
            throw new IllegalArgumentException("sha256 must be 64 lowercase hex characters");
        }
        if (format == null) {
            throw new IllegalArgumentException("format is required");
        }
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("data must not be empty");
        }
        String actual = Sha256.hex(data);
        if (!actual.equals(sha256)) {
            throw new IOException("Content hashes to " + actual + ", not " + sha256);
        }
        if (data.length > maxBytes) {
            throw new IOException("File of " + data.length + " bytes exceeds the cache limit of " + maxBytes + " bytes");
        }
        Entry previous = entries.remove(sha256);
        if (previous != null) {
            totalBytes -= previous.size();
            if (previous.format() != format) {
                Files.deleteIfExists(pathOf(sha256, previous.format()));
            }
        }
        Path path = pathOf(sha256, format);
        AtomicFiles.write(path, data);
        entries.put(sha256, new Entry(sha256, format, data.length));
        totalBytes += data.length;
        evictToFit();
        return path;
    }

    /** Total bytes of cached files. */
    public synchronized long totalBytes() {
        return totalBytes;
    }

    /** True when {@code sha256} is cached. Does not change recency. */
    public synchronized boolean contains(String sha256) {
        return Sha256.isValidHex(sha256) && entries.containsKey(sha256);
    }

    private void evictToFit() throws IOException {
        while (totalBytes > maxBytes) {
            Iterator<Entry> oldest = entries.values().iterator();
            Entry victim = oldest.next();
            oldest.remove();
            totalBytes -= victim.size();
            Files.deleteIfExists(pathOf(victim.sha256(), victim.format()));
        }
    }

    private List<Found> scan() throws IOException {
        List<Found> found = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path path : stream) {
                if (!Files.isRegularFile(path)) {
                    continue;
                }
                String name = path.getFileName().toString();
                if (name.endsWith(".tmp")) {
                    Files.deleteIfExists(path);
                    continue;
                }
                int dot = name.lastIndexOf('.');
                if (dot < 0) {
                    continue;
                }
                String sha = name.substring(0, dot);
                Optional<StoredFormat> format = StoredFormat.fromExtension(name.substring(dot + 1));
                if (format.isEmpty() || !Sha256.isValidHex(sha)) {
                    continue;
                }
                found.add(new Found(Files.getLastModifiedTime(path).toMillis(), sha, format.get(), Files.size(path)));
            }
        }
        return found;
    }

    private Path pathOf(String sha256, StoredFormat format) {
        return dir.resolve(sha256 + "." + format.extension());
    }
}
