package net.acousticarchitect.client.studio.impl;

import java.util.Locale;
import net.acousticarchitect.client.studio.StudioException;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.storage.AudioInfo;
import net.acousticarchitect.storage.AudioValidator;
import net.acousticarchitect.storage.Sha256;
import net.acousticarchitect.storage.StoredFormat;
import net.acousticarchitect.storage.ValidationResult;

/** Pure steps of importing a file: name and size checks, validation, hashing. Runs on worker threads. */
final class ImportPipeline {
    static final String UNSUPPORTED = "error.acoustic_architect.import_unsupported";
    static final String TOO_LARGE = "error.acoustic_architect.import_too_large";
    static final String INVALID = "error.acoustic_architect.import_invalid";
    static final String UNREADABLE = "error.acoustic_architect.import_unreadable";

    /** A validated, hashed file ready to upload. */
    record Prepared(String sha256, byte[] data, AudioInfo info, AudioFormat format, String displayName) {
        AudioSourceRef.Custom toSource() {
            return new AudioSourceRef.Custom(sha256, displayName, format, info.sampleRate(), info.channels(),
                    info.totalFrames());
        }
    }

    private ImportPipeline() {
    }

    /** Throws {@link StudioException} {@code import_unsupported} unless the name ends in .ogg or .wav. */
    static void checkExtension(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        if (!n.endsWith(".ogg") && !n.endsWith(".wav")) {
            throw new StudioException(UNSUPPORTED, fileName);
        }
    }

    /** Throws {@code import_too_large} (with the size and the limit in MB) when {@code size > maxBytes}. */
    static void checkSize(long size, long maxBytes) {
        if (size > maxBytes) {
            throw new StudioException(TOO_LARGE, megabytes(size), megabytes(maxBytes));
        }
    }

    /**
     * Validates and hashes file contents.
     *
     * @param label shown in errors and used (without extension) as the library name
     * @throws StudioException unsupported container, too large, or an invalid stream
     */
    static Prepared prepare(byte[] data, String label, long maxBytes) {
        return hash(data, label, validate(data, label, maxBytes));
    }

    /** Size, container and stream validation. */
    static AudioInfo validate(byte[] data, String label, long maxBytes) {
        checkSize(data.length, maxBytes);
        if (data.length < 4 || !(isMagic(data, 'O', 'g', 'g', 'S') || isMagic(data, 'R', 'I', 'F', 'F'))) {
            throw new StudioException(UNSUPPORTED, label);
        }
        ValidationResult result = AudioValidator.validate(data, (int) Math.min(Integer.MAX_VALUE, maxBytes));
        if (result instanceof ValidationResult.Invalid invalid) {
            throw new StudioException(INVALID, invalid.reason());
        }
        return ((ValidationResult.Valid) result).info();
    }

    /** Hashes validated contents. */
    static Prepared hash(byte[] data, String label, AudioInfo info) {
        AudioFormat format = info.format() == StoredFormat.WAV ? AudioFormat.WAV : AudioFormat.OGG;
        return new Prepared(Sha256.hex(data), data, info, format, displayName(label));
    }

    /** The library name for a file name: extension removed, at most 64 characters. */
    static String displayName(String fileName) {
        String n = fileName;
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) {
            n = n.substring(slash + 1);
        }
        int dot = n.lastIndexOf('.');
        if (dot >= 0) {
            n = n.substring(0, dot);
        }
        n = n.strip();
        return CoreCodec.truncate(n.isEmpty() ? "audio" : n, AudioSourceRef.MAX_NAME);
    }

    static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0));
    }

    private static boolean isMagic(byte[] d, char a, char b, char c, char e) {
        return d[0] == a && d[1] == b && d[2] == c && d[3] == e;
    }
}
