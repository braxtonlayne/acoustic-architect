package net.acousticarchitect.storage;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Server-side content-addressed audio store: {@code <root>/<sha256>.<ogg|wav>} plus {@code quota.dat}.
 * Every hash is validated before it touches the filesystem, so a network-supplied value cannot escape the root.
 */
public final class AudioFileStore {
    /** A stored file and its on-disk details. */
    public record StoredFile(Path path, StoredFormat format, long size) {
    }

    private static final String LEDGER_FILE = "quota.dat";

    private final Path root;

    /** Opens (and creates if needed) the store directory. */
    public AudioFileStore(Path root) throws IOException {
        if (root == null) {
            throw new IllegalArgumentException("root is required");
        }
        this.root = root.toAbsolutePath().normalize();
        Files.createDirectories(this.root);
    }

    /** True when a file with this hash exists in either format. Malformed hashes return false. */
    public boolean exists(String sha256) {
        if (!Sha256.isValidHex(sha256)) {
            return false;
        }
        for (StoredFormat format : StoredFormat.values()) {
            if (Files.isRegularFile(pathOf(sha256, format))) {
                return true;
            }
        }
        return false;
    }

    /** Finds the stored file for this hash in either format. Malformed hashes return empty. */
    public Optional<StoredFile> find(String sha256) throws IOException {
        if (!Sha256.isValidHex(sha256)) {
            return Optional.empty();
        }
        for (StoredFormat format : StoredFormat.values()) {
            Path path = pathOf(sha256, format);
            if (Files.isRegularFile(path)) {
                return Optional.of(new StoredFile(path, format, Files.size(path)));
            }
        }
        return Optional.empty();
    }

    /**
     * Writes {@code data} under {@code sha256} after re-hashing it.
     *
     * @throws IllegalArgumentException if the hash is malformed or the data is null or empty
     * @throws IOException              if the bytes do not hash to {@code sha256}, or the write fails
     */
    public void commit(String sha256, StoredFormat format, byte[] data) throws IOException {
        requireSha(sha256);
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
        AtomicFiles.write(pathOf(sha256, format), data);
    }

    /**
     * Reads the stored bytes for this hash.
     *
     * @throws IllegalArgumentException if the hash is malformed
     * @throws NoSuchFileException      if no file is stored under this hash
     */
    public byte[] read(String sha256) throws IOException {
        requireSha(sha256);
        StoredFile file = find(sha256).orElseThrow(() -> new NoSuchFileException(sha256));
        return Files.readAllBytes(file.path());
    }

    /**
     * Deletes the stored file(s) for this hash.
     *
     * @return true if anything was deleted
     * @throws IllegalArgumentException if the hash is malformed
     */
    public boolean delete(String sha256) throws IOException {
        requireSha(sha256);
        boolean deleted = false;
        for (StoredFormat format : StoredFormat.values()) {
            deleted |= Files.deleteIfExists(pathOf(sha256, format));
        }
        return deleted;
    }

    /** Loads {@code quota.dat}, or returns an empty ledger when it does not exist yet. */
    public QuotaLedger loadLedger() throws IOException {
        Path path = root.resolve(LEDGER_FILE);
        if (!Files.isRegularFile(path)) {
            return new QuotaLedger();
        }
        try (InputStream in = Files.newInputStream(path)) {
            return QuotaLedger.load(NbtIo.readCompressed(in));
        }
    }

    /** Atomically writes the ledger to {@code quota.dat}. */
    public void saveLedger(QuotaLedger ledger) throws IOException {
        if (ledger == null) {
            throw new IllegalArgumentException("ledger is required");
        }
        CompoundTag tag = ledger.save();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, bytes);
        AtomicFiles.write(root.resolve(LEDGER_FILE), bytes.toByteArray());
    }

    private Path pathOf(String sha256, StoredFormat format) {
        return root.resolve(sha256 + "." + format.extension());
    }

    private static void requireSha(String sha256) {
        if (!Sha256.isValidHex(sha256)) {
            throw new IllegalArgumentException("sha256 must be 64 lowercase hex characters");
        }
    }
}
