package net.acousticarchitect.audio;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** One-shot Ogg Vorbis decoding for clips short enough to cache fully decoded. Thread-safe (no shared state). */
public final class VorbisDecoder {
    private VorbisDecoder() {
    }

    /** Header facts of an Ogg Vorbis file. {@code channels} is the decoded count (sources above 2 are mixed to 2). */
    public record VorbisInfo(int channels, int sampleRate, long totalFrames) {
        public double durationSeconds() {
            return (double) totalFrames / sampleRate;
        }
    }

    /** Reads only the headers and the stream length. */
    public static VorbisInfo probe(ByteBuffer directOgg) throws AudioFormatException {
        ClippedVorbisStream.VorbisRaw raw = ClippedVorbisStream.VorbisRaw.open(directOgg);
        try {
            return new VorbisInfo(raw.rawChannels(), raw.sampleRate, raw.total);
        } finally {
            raw.close();
        }
    }

    /**
     * Decodes the whole file to interleaved floats (1 or 2 channels). The buffer is only read, never freed.
     *
     * @throws AudioFormatException not Ogg Vorbis, or too long to hold in one array
     */
    public static PcmClip decodeAll(ByteBuffer directOgg) throws AudioFormatException {
        ClippedVorbisStream.VorbisRaw raw = ClippedVorbisStream.VorbisRaw.open(directOgg);
        try {
            int ch = raw.rawChannels();
            if (raw.total * ch > Integer.MAX_VALUE - 16) {
                throw new AudioFormatException("Audio is too long to decode into memory (" + raw.total + " frames)");
            }
            float[] out = new float[(int) raw.total * ch];
            int filled = 0;
            while (filled < out.length) {
                int n = raw.read(out, filled, (out.length - filled) / ch, false);
                if (n <= 0) {
                    break;
                }
                filled += n * ch;
            }
            return new PcmClip(filled == out.length ? out : Arrays.copyOf(out, filled), ch, raw.sampleRate);
        } finally {
            raw.close();
        }
    }
}
