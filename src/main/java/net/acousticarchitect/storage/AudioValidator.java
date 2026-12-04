package net.acousticarchitect.storage;

/** Dispatches validation to the Ogg or WAV validator based on the file's magic bytes. */
public final class AudioValidator {
    private AudioValidator() {
    }

    /** Validates {@code data} as Ogg Vorbis or WAV; anything else is rejected. Never throws on bad input. */
    public static ValidationResult validate(byte[] data, int maxBytes) {
        if (data != null && data.length >= 4) {
            if (ByteMatch.at(data, 0, "OggS")) {
                return OggValidator.validate(data, maxBytes);
            }
            if (ByteMatch.at(data, 0, "RIFF")) {
                return WavValidator.validate(data, maxBytes);
            }
        }
        return new ValidationResult.Invalid("Unsupported format: only .ogg and .wav");
    }
}
