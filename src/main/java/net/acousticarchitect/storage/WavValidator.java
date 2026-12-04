package net.acousticarchitect.storage;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Validates an uploaded WAV file: RIFF/WAVE structure, 16-bit PCM fmt chunk and an in-bounds data chunk. */
public final class WavValidator {
    private static final int MIN_RATE = 8000;
    private static final int MAX_RATE = 96000;
    private static final int PCM_FORMAT = 1;
    private static final int FMT_MIN_SIZE = 16;
    private static final int HEADER_SIZE = 12;
    private static final int CHUNK_HEADER_SIZE = 8;

    private WavValidator() {
    }

    /** Walks the RIFF chunks with bounds checks. Malformed input yields {@link ValidationResult.Invalid}. */
    public static ValidationResult validate(byte[] data, int maxBytes) {
        if (data == null || data.length < HEADER_SIZE || data.length > maxBytes) {
            return invalid("File is empty, truncated or larger than " + maxBytes + " bytes");
        }
        if (!ByteMatch.at(data, 0, "RIFF") || !ByteMatch.at(data, 8, "WAVE")) {
            return invalid("Not a RIFF/WAVE file");
        }
        ByteBuffer bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        boolean haveFmt = false;
        boolean haveData = false;
        int formatTag = 0;
        int channels = 0;
        int sampleRate = 0;
        int byteRate = 0;
        int blockAlign = 0;
        int bitsPerSample = 0;
        long dataSize = 0;

        long pos = HEADER_SIZE;
        while (pos + CHUNK_HEADER_SIZE <= data.length) {
            int header = (int) pos;
            long size = bb.getInt(header + 4) & 0xFFFFFFFFL;
            long body = pos + CHUNK_HEADER_SIZE;
            if (body + size > data.length) {
                return invalid("A chunk runs past the end of the file (truncated)");
            }
            if (ByteMatch.at(data, header, "fmt ")) {
                if (haveFmt) {
                    return invalid("Duplicate fmt chunk");
                }
                if (size < FMT_MIN_SIZE) {
                    return invalid("fmt chunk is too short");
                }
                int b = (int) body;
                formatTag = bb.getShort(b) & 0xFFFF;
                channels = bb.getShort(b + 2) & 0xFFFF;
                sampleRate = bb.getInt(b + 4);
                byteRate = bb.getInt(b + 8);
                blockAlign = bb.getShort(b + 12) & 0xFFFF;
                bitsPerSample = bb.getShort(b + 14) & 0xFFFF;
                haveFmt = true;
            } else if (ByteMatch.at(data, header, "data")) {
                if (haveData) {
                    return invalid("Duplicate data chunk");
                }
                dataSize = size;
                haveData = true;
            }
            pos = body + size + (size & 1L);
        }

        if (!haveFmt) {
            return invalid("Missing fmt chunk");
        }
        if (!haveData) {
            return invalid("Missing data chunk");
        }
        if (formatTag != PCM_FORMAT) {
            return invalid("Only uncompressed PCM WAV is supported");
        }
        if (bitsPerSample != 16) {
            return invalid("Only 16-bit WAV is supported");
        }
        if (channels < 1 || channels > 2) {
            return invalid("Only mono and stereo audio is supported");
        }
        if (sampleRate < MIN_RATE || sampleRate > MAX_RATE) {
            return invalid("Sample rate must be between 8000 and 96000 Hz");
        }
        if (blockAlign != channels * 2) {
            return invalid("Inconsistent block alignment");
        }
        if ((long) sampleRate * blockAlign != byteRate) {
            return invalid("Inconsistent byte rate");
        }
        if (dataSize % blockAlign != 0) {
            return invalid("data chunk is not a whole number of frames");
        }
        long totalFrames = dataSize / blockAlign;
        if (totalFrames < 1) {
            return invalid("WAV contains no audio samples");
        }
        return new ValidationResult.Valid(new AudioInfo(StoredFormat.WAV, sampleRate, channels, totalFrames));
    }

    private static ValidationResult invalid(String reason) {
        return new ValidationResult.Invalid(reason);
    }
}
