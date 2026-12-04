package net.acousticarchitect.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Factory choosing between a fully decoded clip (short audio) and a streaming decoder (long audio). */
public final class AudioSources {
    /** Clips shorter than this many seconds are decoded once and cached as PCM; longer ones stream. */
    public static final double DECODE_FULLY_BELOW_SECONDS = 5.0;

    private AudioSources() {
    }

    /**
     * Opens an Ogg Vorbis clip: decoded fully when the stream is shorter than {@link #DECODE_FULLY_BELOW_SECONDS}
     * (the compressed buffer is then no longer needed and is freed if {@code ownsBuffer}), otherwise streamed
     * straight from the buffer. Both paths produce identical samples.
     */
    public static PcmSource open(ByteBuffer directBuffer, boolean ownsBuffer, ClipSpec spec) throws AudioFormatException {
        VorbisDecoder.VorbisInfo info;
        try {
            info = VorbisDecoder.probe(directBuffer);
        } catch (AudioFormatException | RuntimeException e) {
            if (ownsBuffer) {
                NativeBuffers.release(directBuffer);
            }
            throw e;
        }
        if (info.durationSeconds() >= DECODE_FULLY_BELOW_SECONDS) {
            return ClippedVorbisStream.open(directBuffer, ownsBuffer, spec);
        }
        try {
            return ClippedPcmStream.of(VorbisDecoder.decodeAll(directBuffer), spec);
        } finally {
            if (ownsBuffer) {
                NativeBuffers.release(directBuffer);
            }
        }
    }

    /** {@link #open(ByteBuffer, boolean, ClipSpec)} on a memory-mapped file. */
    public static PcmSource openFile(Path file, ClipSpec spec) throws IOException, AudioFormatException {
        ByteBuffer mapped;
        try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
            long size = ch.size();
            if (size <= 0 || size > Integer.MAX_VALUE) {
                throw new AudioFormatException("Audio file has an unsupported size: " + size + " bytes");
            }
            mapped = ch.map(FileChannel.MapMode.READ_ONLY, 0, size);
        }
        return open(mapped, true, spec);
    }

    /** Opens a WAV file's bytes as a clip stream (WAV is always decoded; it is stored uncompressed anyway). */
    public static PcmSource openWav(byte[] wav, ClipSpec spec) throws AudioFormatException {
        return ClippedPcmStream.of(WavReader.read(wav), spec);
    }
}
