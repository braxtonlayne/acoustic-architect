package net.acousticarchitect.server.audio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/**
 * Display metadata for the stored clips (name, format, rate, owner), kept in {@code library.dat} next to the quota
 * ledger. The ledger decides who is charged; this only decides what the library list shows. Single-threaded.
 */
public final class LibraryIndex {
    /** One stored clip. {@code ownerUuid} is whoever uploaded it first. */
    public record Entry(String sha256, String displayName, AudioFormat format, int sampleRate, int channels,
                        long totalFrames, UUID ownerUuid, String ownerName, long sizeBytes) {
        public Entry {
            if (!CoreCodec.isLowerHex64(sha256)) {
                throw new IllegalArgumentException("sha256 must be 64 lowercase hex characters");
            }
            displayName = CoreCodec.truncate(displayName, AudioSourceRef.MAX_NAME);
            ownerName = CoreCodec.truncate(ownerName, 16);
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("sha", sha256);
            tag.putString("name", displayName);
            CoreCodec.saveEnum(tag, "format", format);
            tag.putInt("rate", sampleRate);
            tag.putInt("channels", channels);
            tag.putLong("frames", totalFrames);
            tag.putUUID("owner", ownerUuid);
            tag.putString("ownerName", ownerName);
            tag.putLong("size", sizeBytes);
            return tag;
        }

        static Entry load(CompoundTag tag) {
            return new Entry(tag.getString("sha"), tag.getString("name"),
                    CoreCodec.loadEnum(tag, "format", AudioFormat.values()), tag.getInt("rate"),
                    tag.getInt("channels"), tag.getLong("frames"), CoreCodec.loadUuid(tag, "owner"),
                    tag.getString("ownerName"), tag.getLong("size"));
        }
    }

    private static final String FILE_NAME = "library.dat";

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public void put(Entry entry) {
        entries.put(entry.sha256(), entry);
    }

    @Nullable
    public Entry get(String sha256) {
        return entries.get(sha256);
    }

    @Nullable
    public Entry remove(String sha256) {
        return entries.remove(sha256);
    }

    public Collection<Entry> values() {
        return entries.values();
    }

    public int size() {
        return entries.size();
    }

    public CompoundTag save() {
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        for (Entry entry : entries.values()) {
            list.add(entry.save());
        }
        root.put("clips", list);
        return root;
    }

    /** Rebuilds an index from {@link #save()}; entries that fail to parse are skipped. */
    public static LibraryIndex load(CompoundTag tag) {
        LibraryIndex index = new LibraryIndex();
        ListTag list = tag.getList("clips", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            try {
                index.put(Entry.load(list.getCompound(i)));
            } catch (RuntimeException e) {
                // A damaged entry only hides one clip from the library; the file and its quota claim are unaffected.
                continue;
            }
        }
        return index;
    }

    /** Reads {@code library.dat} from {@code dir}, or an empty index if it is missing or unreadable. */
    public static LibraryIndex loadFrom(Path dir) {
        Path file = dir.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return new LibraryIndex();
        }
        try (InputStream in = Files.newInputStream(file)) {
            return load(NbtIo.readCompressed(in));
        } catch (IOException | RuntimeException e) {
            return new LibraryIndex();
        }
    }

    /** Writes {@code library.dat} atomically. */
    public void saveTo(Path dir) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(save(), bytes);
        Path temp = Files.createTempFile(dir, FILE_NAME, ".tmp");
        try {
            Files.write(temp, bytes.toByteArray());
            try {
                Files.move(temp, dir.resolve(FILE_NAME), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, dir.resolve(FILE_NAME), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Snapshot of the entries, for building a list message. */
    public List<Entry> snapshot() {
        return new ArrayList<>(entries.values());
    }
}
