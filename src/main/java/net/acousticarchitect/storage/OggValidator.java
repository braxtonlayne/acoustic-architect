package net.acousticarchitect.storage;

import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** Validates an Ogg Vorbis upload by opening it with the stb_vorbis decoder header parser. */
public final class OggValidator {
    private static final int MIN_RATE = 8000;
    private static final int MAX_RATE = 96000;

    private OggValidator() {
    }

    /**
     * Checks the size, the {@code OggS} capture pattern and the Vorbis headers. The decoder reads a
     * native copy of the bytes, which is always freed before returning. Never throws on malformed input.
     */
    public static ValidationResult validate(byte[] data, int maxBytes) {
        if (data == null || data.length < 1 || data.length > maxBytes) {
            return new ValidationResult.Invalid("File is empty or larger than " + maxBytes + " bytes");
        }
        if (!ByteMatch.at(data, 0, "OggS")) {
            return new ValidationResult.Invalid("Not an Ogg stream");
        }
        ByteBuffer nativeCopy = MemoryUtil.memAlloc(data.length);
        try {
            nativeCopy.put(data).flip();
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer error = stack.mallocInt(1);
                long handle = STBVorbis.stb_vorbis_open_memory(nativeCopy, error, null);
                if (handle == 0L) {
                    return new ValidationResult.Invalid("Corrupt Ogg Vorbis stream (decoder error " + error.get(0) + ")");
                }
                try {
                    STBVorbisInfo info = STBVorbis.stb_vorbis_get_info(handle, STBVorbisInfo.malloc(stack));
                    int channels = info.channels();
                    int sampleRate = info.sample_rate();
                    long frames = Integer.toUnsignedLong(STBVorbis.stb_vorbis_stream_length_in_samples(handle));
                    if (channels < 1 || channels > 2) {
                        return new ValidationResult.Invalid("Only mono and stereo audio is supported");
                    }
                    if (sampleRate < MIN_RATE || sampleRate > MAX_RATE) {
                        return new ValidationResult.Invalid("Sample rate must be between 8000 and 96000 Hz");
                    }
                    if (frames < 1) {
                        return new ValidationResult.Invalid("Ogg stream contains no audio samples");
                    }
                    return new ValidationResult.Valid(new AudioInfo(StoredFormat.OGG, sampleRate, channels, frames));
                } finally {
                    STBVorbis.stb_vorbis_close(handle);
                }
            }
        } finally {
            MemoryUtil.memFree(nativeCopy);
        }
    }
}
