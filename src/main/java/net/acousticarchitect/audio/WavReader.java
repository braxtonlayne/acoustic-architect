package net.acousticarchitect.audio;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * RIFF/WAVE parser: integer PCM 8/16/24-bit and IEEE float 32, 1-2 channels, 8 000-96 000 Hz. Unknown chunks
 * (LIST, ...) are skipped, odd chunk sizes are padded per RIFF, and every declared size is checked against the data
 * actually present. Stateless and thread-safe.
 */
public final class WavReader {
    public static final int MIN_RATE = 8_000;
    public static final int MAX_RATE = 96_000;
    private static final int FORMAT_PCM = 1;
    private static final int FORMAT_FLOAT = 3;
    private static final int FORMAT_EXTENSIBLE = 0xFFFE;

    private WavReader() {
    }

    public static PcmClip read(byte[] wav) throws AudioFormatException {
        return read(ByteBuffer.wrap(wav));
    }

    /** Reads from the buffer's position to its limit; the buffer's own position is left unchanged. */
    public static PcmClip read(ByteBuffer wav) throws AudioFormatException {
        ByteBuffer b = wav.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        Parsed p = parse(b);
        int ch = p.channels;
        long samples = p.frames * ch;
        if (samples > Integer.MAX_VALUE - 16) {
            throw new AudioFormatException("WAV is too long to decode into memory (" + p.frames + " frames)");
        }
        float[] out = new float[(int) samples];
        int pos = p.dataOffset;
        int n = out.length;
        switch (p.bits) {
            case 8 -> {
                for (int i = 0; i < n; i++) {
                    out[i] = ((b.get(pos++) & 0xFF) - 128) / 128f;
                }
            }
            case 16 -> {
                for (int i = 0; i < n; i++) {
                    out[i] = b.getShort(pos) / 32768f;
                    pos += 2;
                }
            }
            case 24 -> {
                for (int i = 0; i < n; i++) {
                    int v = (b.get(pos) & 0xFF) | ((b.get(pos + 1) & 0xFF) << 8) | (b.get(pos + 2) << 16);
                    out[i] = v / 8388608f;
                    pos += 3;
                }
            }
            default -> {
                for (int i = 0; i < n; i++) {
                    float v = b.getFloat(pos);
                    out[i] = Float.isFinite(v) ? v : 0f;
                    pos += 4;
                }
            }
        }
        return new PcmClip(out, ch, p.rate);
    }

    /** Parses and validates the header only. */
    public static WavInfo readInfo(byte[] wav) throws AudioFormatException {
        return readInfo(ByteBuffer.wrap(wav));
    }

    public static WavInfo readInfo(ByteBuffer wav) throws AudioFormatException {
        Parsed p = parse(wav.duplicate().order(ByteOrder.LITTLE_ENDIAN));
        return new WavInfo(p.channels, p.rate, p.bits, p.isFloat, p.frames, p.dataOffset);
    }

    private record Parsed(int channels, int rate, int bits, boolean isFloat, long frames, int dataOffset) {
    }

    private static Parsed parse(ByteBuffer b) throws AudioFormatException {
        int base = b.position();
        int limit = b.limit();
        if (limit - base < 12) {
            throw new AudioFormatException("Not a WAV file: only " + (limit - base) + " bytes");
        }
        if (b.getInt(base) != 0x46464952 || b.getInt(base + 8) != 0x45564157) { // "RIFF" ... "WAVE" (little-endian ints)
            throw new AudioFormatException("Not a WAV file: missing RIFF/WAVE header");
        }
        long riffEnd = (b.getInt(base + 4) & 0xFFFFFFFFL) + 8 + base;
        if (riffEnd > limit) {
            throw new AudioFormatException("WAV is truncated: header declares " + (riffEnd - base)
                    + " bytes but only " + (limit - base) + " are present");
        }
        int end = (int) riffEnd;
        int pos = base + 12;
        boolean haveFmt = false;
        int format = 0;
        int channels = 0;
        int rate = 0;
        int blockAlign = 0;
        int bits = 0;
        while (pos + 8 <= end) {
            int id = b.getInt(pos);
            long size = b.getInt(pos + 4) & 0xFFFFFFFFL;
            int body = pos + 8;
            if (size > end - body) {
                throw new AudioFormatException("WAV is truncated: chunk '" + fourcc(id) + "' declares " + size
                        + " bytes but only " + (end - body) + " remain");
            }
            if (id == 0x20746D66) { // "fmt "
                if (size < 16) {
                    throw new AudioFormatException("WAV 'fmt ' chunk is too small (" + size + " bytes)");
                }
                format = b.getShort(body) & 0xFFFF;
                channels = b.getShort(body + 2) & 0xFFFF;
                rate = b.getInt(body + 4);
                blockAlign = b.getShort(body + 12) & 0xFFFF;
                bits = b.getShort(body + 14) & 0xFFFF;
                if (format == FORMAT_EXTENSIBLE) {
                    if (size < 26) {
                        throw new AudioFormatException("WAV extensible 'fmt ' chunk is too small (" + size + " bytes)");
                    }
                    format = b.getShort(body + 24) & 0xFFFF; // first two bytes of the sub-format GUID
                }
                haveFmt = true;
            } else if (id == 0x61746164) { // "data"
                if (!haveFmt) {
                    throw new AudioFormatException("WAV has a 'data' chunk before its 'fmt ' chunk");
                }
                return validate(format, channels, rate, blockAlign, bits, size, body);
            }
            long next = body + size + (size & 1); // chunks are padded to even length
            if (next > end) {
                if (size + body == end) {
                    break; // final unknown chunk missing only its pad byte
                }
                throw new AudioFormatException("WAV is truncated inside chunk '" + fourcc(id) + "'");
            }
            pos = (int) next;
        }
        throw new AudioFormatException(haveFmt ? "WAV has no 'data' chunk" : "WAV has no 'fmt ' chunk");
    }

    private static Parsed validate(int format, int channels, int rate, int blockAlign, int bits, long dataSize, int dataOffset)
            throws AudioFormatException {
        boolean isFloat;
        if (format == FORMAT_PCM) {
            if (bits != 8 && bits != 16 && bits != 24) {
                throw new AudioFormatException("Unsupported WAV PCM bit depth: " + bits + " (need 8, 16 or 24)");
            }
            isFloat = false;
        } else if (format == FORMAT_FLOAT) {
            if (bits != 32) {
                throw new AudioFormatException("Unsupported WAV float bit depth: " + bits + " (need 32)");
            }
            isFloat = true;
        } else {
            throw new AudioFormatException("Unsupported WAV encoding (format tag " + format + "); need PCM or IEEE float");
        }
        if (channels < 1 || channels > 2) {
            throw new AudioFormatException("Unsupported WAV channel count: " + channels + " (need 1 or 2)");
        }
        if (rate < MIN_RATE || rate > MAX_RATE) {
            throw new AudioFormatException("Unsupported WAV sample rate: " + rate + " Hz (need " + MIN_RATE + "-" + MAX_RATE + ")");
        }
        int frameBytes = channels * bits / 8;
        if (blockAlign != frameBytes) {
            throw new AudioFormatException("Inconsistent WAV block alignment " + blockAlign + " (expected " + frameBytes + ")");
        }
        if (dataSize % frameBytes != 0) {
            throw new AudioFormatException("WAV data size " + dataSize + " is not a whole number of " + frameBytes + "-byte frames");
        }
        long frames = dataSize / frameBytes;
        if (frames == 0) {
            throw new AudioFormatException("WAV contains no audio frames");
        }
        return new Parsed(channels, rate, bits, isFloat, frames, dataOffset);
    }

    private static String fourcc(int id) {
        char[] c = {(char) (id & 0xFF), (char) ((id >> 8) & 0xFF), (char) ((id >> 16) & 0xFF), (char) ((id >> 24) & 0xFF)};
        for (int i = 0; i < 4; i++) {
            if (c[i] < 32 || c[i] > 126) {
                c[i] = '?';
            }
        }
        return new String(c);
    }
}
