package net.acousticarchitect.storage;

import java.util.Optional;

/** Container formats the storage layer keeps on disk. */
public enum StoredFormat {
    /** Ogg Vorbis. */
    OGG("ogg"),
    /** RIFF/WAVE 16-bit PCM. */
    WAV("wav");

    private final String extension;

    StoredFormat(String extension) {
        this.extension = extension;
    }

    /** File extension without the dot. */
    public String extension() {
        return extension;
    }

    /** Looks up a format by its extension (without the dot), case-sensitive. */
    public static Optional<StoredFormat> fromExtension(String extension) {
        for (StoredFormat format : values()) {
            if (format.extension.equals(extension)) {
                return Optional.of(format);
            }
        }
        return Optional.empty();
    }
}
