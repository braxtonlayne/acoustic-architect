package net.acousticarchitect.pack;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import net.acousticarchitect.storage.AudioInfo;
import net.acousticarchitect.storage.AudioValidator;
import net.acousticarchitect.storage.Sha256;
import net.acousticarchitect.storage.StoredFormat;
import net.acousticarchitect.storage.ValidationResult;

/**
 * Reads and writes the zip form of a pack: {@code pack.json} plus {@code audio/<sha256>.<ogg|wav>}. Nothing is ever
 * extracted by entry name: only those exact names are accepted (so a {@code ../} or absolute path is refused, not
 * sanitized), the contents are read into memory against a hard byte budget, and every audio file is checked with the
 * storage validators and its sha256.
 */
public final class PackFiles {
    public static final String PACK_ENTRY = "pack.json";
    public static final String AUDIO_DIR = "audio/";
    /** Most bytes a pack may expand to (all entries together). */
    public static final long MAX_TOTAL_BYTES = 64L * 1024 * 1024;
    /** Most bytes pack.json may take. */
    public static final int MAX_JSON_BYTES = 16 * 1024 * 1024;
    private static final int MAX_ENTRIES = ZonePack.MAX_AUDIO + 8;

    /** One validated audio file of a pack. */
    public record Audio(String sha256, AudioInfo info, byte[] data) {
    }

    /** An audio file to be written into a pack. */
    public record RawAudio(String sha256, StoredFormat format, byte[] data) {
    }

    /** Everything read from a pack zip. */
    public record Contents(ZonePack pack, Map<String, Audio> audio) {
    }

    private PackFiles() {
    }

    /** The only entry names a pack may hold: {@code pack.json}, {@code audio/<64 hex>.ogg|wav}, or the {@code audio/} folder. */
    public static boolean isAllowedEntryName(String name) {
        if (name.equals(PACK_ENTRY) || name.equals(AUDIO_DIR)) {
            return true;
        }
        return audioHash(name) != null;
    }

    /** The sha256 of an {@code audio/<sha>.<ext>} entry name, or null if the name is not exactly that. */
    static String audioHash(String name) {
        if (!name.startsWith(AUDIO_DIR)) {
            return null;
        }
        String file = name.substring(AUDIO_DIR.length());
        int dot = file.indexOf('.');
        if (dot != 64 || !Sha256.isValidHex(file.substring(0, 64))) {
            return null;
        }
        return StoredFormat.fromExtension(file.substring(65)).isPresent() ? file.substring(0, 64) : null;
    }

    private static String audioExtension(String name) {
        return name.substring(AUDIO_DIR.length() + 65);
    }

    /** Writes the zip next to its final name and moves it into place. */
    public static void write(Path zip, ZonePack pack, Collection<RawAudio> audio) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry(PACK_ENTRY));
            out.write(pack.toJson().toString().getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            for (RawAudio file : audio) {
                out.putNextEntry(new ZipEntry(AUDIO_DIR + file.sha256() + "." + file.format().extension()));
                out.write(file.data());
                out.closeEntry();
            }
        }
        if (bytes.size() > MAX_TOTAL_BYTES) {
            throw new IOException("Pack would be larger than " + MAX_TOTAL_BYTES / (1024 * 1024) + " MiB");
        }
        Files.createDirectories(zip.toAbsolutePath().getParent());
        Path temp = Files.createTempFile(zip.toAbsolutePath().getParent(), "pack", ".tmp");
        try {
            Files.write(temp, bytes.toByteArray());
            try {
                Files.move(temp, zip, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, zip, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static Contents read(Path zip, int maxAudioBytes) throws IOException, PackException {
        if (Files.size(zip) > MAX_TOTAL_BYTES) {
            throw new PackException("Pack file is larger than " + MAX_TOTAL_BYTES / (1024 * 1024) + " MiB");
        }
        return read(Files.readAllBytes(zip), MAX_TOTAL_BYTES, maxAudioBytes);
    }

    /**
     * @param totalBudget   bytes all entries may take together once expanded (a zip bomb stops here)
     * @param maxAudioBytes largest single audio file
     */
    public static Contents read(byte[] zipBytes, long totalBudget, int maxAudioBytes) throws IOException, PackException {
        ZonePack pack = null;
        Map<String, Audio> audio = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        long budget = totalBudget;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                String name = entry.getName();
                if (!isAllowedEntryName(name)) {
                    throw new PackException("Unexpected entry in pack: " + shown(name));
                }
                if (!seen.add(name) || seen.size() > MAX_ENTRIES) {
                    throw new PackException("Duplicate or too many entries in pack");
                }
                if (entry.isDirectory()) {
                    continue;
                }
                byte[] data = readBounded(in, Math.min(budget, name.equals(PACK_ENTRY) ? MAX_JSON_BYTES
                        : maxAudioBytes));
                budget -= data.length;
                if (name.equals(PACK_ENTRY)) {
                    pack = ZonePack.fromJson(new String(data, StandardCharsets.UTF_8));
                } else {
                    String sha = audioHash(name);
                    audio.put(sha, validateAudio(sha, audioExtension(name), data, maxAudioBytes));
                }
            }
        }
        if (pack == null) {
            throw new PackException("Pack has no " + PACK_ENTRY);
        }
        Set<String> listed = new HashSet<>(pack.audio());
        for (String sha : audio.keySet()) {
            if (!listed.contains(sha)) {
                throw new PackException("Audio file not listed in pack.json: " + sha.substring(0, 8));
            }
        }
        return new Contents(pack, audio);
    }

    private static Audio validateAudio(String sha, String extension, byte[] data, int maxAudioBytes)
            throws PackException {
        ValidationResult result = AudioValidator.validate(data, maxAudioBytes);
        if (!(result instanceof ValidationResult.Valid valid)) {
            throw new PackException("Audio " + sha.substring(0, 8) + " is not valid: "
                    + ((ValidationResult.Invalid) result).reason());
        }
        if (!valid.info().format().extension().equals(extension)) {
            throw new PackException("Audio " + sha.substring(0, 8) + " has the wrong file extension");
        }
        if (!Sha256.hex(data).equals(sha)) {
            throw new PackException("Audio " + sha.substring(0, 8) + " does not match its hash");
        }
        return new Audio(sha, valid.info(), data);
    }

    private static byte[] readBounded(InputStream in, long limit) throws IOException, PackException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        long total = 0;
        int n;
        while ((n = in.read(buffer)) > 0) {
            total += n;
            if (total > limit) {
                throw new PackException("Pack entry is larger than the allowed size");
            }
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static String shown(String name) {
        String s = name.length() > 40 ? name.substring(0, 40) + "..." : name;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            out.append(c < 32 || c > 126 ? '?' : c);
        }
        return out.toString();
    }

    /** Hashes listed by a pack that the zip does not carry (they must already be stored on the server). */
    public static List<String> missingAudio(Contents contents) {
        List<String> missing = new ArrayList<>();
        for (String sha : contents.pack().audio()) {
            if (!contents.audio().containsKey(sha)) {
                missing.add(sha);
            }
        }
        return missing;
    }
}
