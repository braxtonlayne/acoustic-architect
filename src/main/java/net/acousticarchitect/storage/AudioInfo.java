package net.acousticarchitect.storage;

/** Validated properties of an accepted audio file. */
public record AudioInfo(StoredFormat format, int sampleRate, int channels, long totalFrames) {
    /** Rejects impossible values so a bad record cannot be built. */
    public AudioInfo {
        if (format == null) {
            throw new IllegalArgumentException("format is required");
        }
        if (sampleRate < 1) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        if (channels < 1) {
            throw new IllegalArgumentException("channels must be positive");
        }
        if (totalFrames < 0) {
            throw new IllegalArgumentException("totalFrames must not be negative");
        }
    }
}
