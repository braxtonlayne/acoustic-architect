package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

class WavTest {
    private static final double AMP = 0.125; // ffmpeg lavfi sine default

    @Test
    void readsMonoFixture() throws Exception {
        byte[] wav = TestAudio.bytes("tone_mono_22k.wav");
        PcmClip c = WavReader.read(wav);
        assertEquals(22050, c.frames());
        assertEquals(1, c.channels());
        assertEquals(22050, c.sampleRate());
        for (int i = 0; i < c.frames(); i++) {
            double want = AMP * Math.sin(2 * Math.PI * 300.0 * i / 22050.0);
            assertEquals(want, c.interleaved()[i], 2e-3, "frame " + i);
        }
        WavInfo info = WavReader.readInfo(wav);
        assertEquals(16, info.bitsPerSample());
        assertFalse(info.floatFormat());
        assertEquals(22050, info.frames());
        assertEquals(1.0, info.durationSeconds(), 1e-9);
    }

    @Test
    void readsStereoFixture() throws Exception {
        PcmClip c = WavReader.read(TestAudio.bytes("tone_stereo_44k.wav"));
        assertEquals(44100, c.frames());
        assertEquals(2, c.channels());
        assertEquals(44100, c.sampleRate());
        for (int i = 0; i < c.frames(); i++) {
            assertEquals(AMP * Math.sin(2 * Math.PI * 440.0 * i / 44100.0), c.interleaved()[2 * i], 2e-3, "L " + i);
            assertEquals(AMP * Math.sin(2 * Math.PI * 550.0 * i / 44100.0), c.interleaved()[2 * i + 1], 2e-3, "R " + i);
        }
    }

    @Test
    void roundTripThroughWriter() throws Exception {
        PcmClip in = WavReader.read(TestAudio.bytes("tone_stereo_44k.wav"));
        byte[] out = WavWriter.write16(in);
        assertEquals(44 + in.interleaved().length * 2, out.length);
        PcmClip back = WavReader.read(out);
        assertEquals(in.channels(), back.channels());
        assertEquals(in.sampleRate(), back.sampleRate());
        assertArrayEquals(in.interleaved(), back.interleaved(), 1f / 32768f);
        // 16-bit source values survive bit-exactly
        assertArrayEquals(in.interleaved(), back.interleaved(), 0f);

        PcmClip loud = new PcmClip(new float[] {2f, -2f, Float.NaN, 0.5f}, 2, 8000);
        PcmClip clamped = WavReader.read(WavWriter.write16(loud));
        assertEquals(32767 / 32768f, clamped.interleaved()[0], 0f);
        assertEquals(-1f, clamped.interleaved()[1], 0f);
        assertEquals(0f, clamped.interleaved()[2], 0f);
    }

    @Test
    void decodesOtherDepthsAndSkipsUnknownChunks() throws Exception {
        // 8-bit mono, with a LIST chunk of odd size (padded) before 'data'
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        list.write(new byte[] {'L', 'I', 'S', 'T'});
        list.write(le32(3));
        list.write(new byte[] {1, 2, 3, 0}); // 3 bytes + 1 pad
        byte[] pcm8 = {(byte) 128, (byte) 255, 0, (byte) 192};
        byte[] wav = wav(1, 1, 8000, 8, pcm8, list.toByteArray());
        PcmClip c = WavReader.read(wav);
        assertEquals(4, c.frames());
        assertEquals(0f, c.interleaved()[0]);
        assertEquals(127f / 128f, c.interleaved()[1], 1e-6f);
        assertEquals(-1f, c.interleaved()[2]);
        assertEquals(0.5f, c.interleaved()[3]);

        // 24-bit stereo
        byte[] pcm24 = {0, 0, 0x40, 0, 0, (byte) 0xC0}; // +0.5, -0.5
        PcmClip c24 = WavReader.read(wav(1, 2, 48000, 24, pcm24, new byte[0]));
        assertEquals(1, c24.frames());
        assertEquals(0.5f, c24.interleaved()[0], 1e-6f);
        assertEquals(-0.5f, c24.interleaved()[1], 1e-6f);

        // float32 mono
        ByteBuffer fb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        fb.putFloat(0.25f).putFloat(Float.NaN);
        PcmClip cf = WavReader.read(wav(3, 1, 96000, 32, fb.array(), new byte[0]));
        assertEquals(0.25f, cf.interleaved()[0]);
        assertEquals(0f, cf.interleaved()[1]);
        assertTrue(WavReader.readInfo(wav(3, 1, 96000, 32, fb.array(), new byte[0])).floatFormat());
    }

    @Test
    void rejectsMalformedInput() {
        byte[] good = TestAudio.bytes("tone_mono_22k.wav");
        assertThrows(AudioFormatException.class, () -> WavReader.read(new byte[0]));
        assertThrows(AudioFormatException.class, () -> WavReader.read(new byte[11]));
        assertThrows(AudioFormatException.class, () -> WavReader.read(java.util.Arrays.copyOf(good, 30)));
        assertThrows(AudioFormatException.class, () -> WavReader.read(java.util.Arrays.copyOf(good, good.length - 1)));
        assertThrows(AudioFormatException.class, () -> WavReader.read(java.util.Arrays.copyOf(good, 44)));

        byte[] notRiff = good.clone();
        notRiff[0] = 'X';
        assertThrows(AudioFormatException.class, () -> WavReader.read(notRiff));

        byte[] oversized = good.clone(); // data chunk claims more than the file holds
        putLe32(oversized, dataSizeOffset(oversized), 1_000_000);
        AudioFormatException e = assertThrows(AudioFormatException.class, () -> WavReader.read(oversized));
        assertTrue(e.getMessage().contains("truncated"), e.getMessage());

        byte[] riffOversized = good.clone();
        putLe32(riffOversized, 4, good.length + 100);
        assertThrows(AudioFormatException.class, () -> WavReader.read(riffOversized));

        byte[] badChannels = good.clone();
        badChannels[22] = 6;
        assertThrows(AudioFormatException.class, () -> WavReader.read(badChannels));

        byte[] badRate = good.clone();
        putLe32(badRate, 24, 4000);
        assertThrows(AudioFormatException.class, () -> WavReader.read(badRate));

        byte[] badBits = good.clone();
        badBits[34] = 12;
        assertThrows(AudioFormatException.class, () -> WavReader.read(badBits));

        byte[] badFormat = good.clone();
        badFormat[20] = 2; // ADPCM
        assertThrows(AudioFormatException.class, () -> WavReader.read(badFormat));

        byte[] oddData = wav(1, 2, 44100, 16, new byte[6], new byte[0]); // 6 bytes is not a multiple of 4
        assertThrows(AudioFormatException.class, () -> WavReader.read(oddData));
        assertThrows(AudioFormatException.class, () -> WavReader.read(wav(1, 1, 44100, 16, new byte[0], new byte[0])));
        assertThrows(AudioFormatException.class, () -> WavReader.readInfo(oversized));
    }

    private static byte[] wav(int format, int channels, int rate, int bits, byte[] data, byte[] extraChunks) {
        ByteBuffer b = ByteBuffer.allocate(44 + extraChunks.length + data.length + 1).order(ByteOrder.LITTLE_ENDIAN);
        int riffSize = 36 + extraChunks.length + data.length + (data.length & 1);
        b.put(new byte[] {'R', 'I', 'F', 'F'}).putInt(riffSize).put(new byte[] {'W', 'A', 'V', 'E'});
        b.put(new byte[] {'f', 'm', 't', ' '}).putInt(16).putShort((short) format).putShort((short) channels)
                .putInt(rate).putInt(rate * channels * bits / 8).putShort((short) (channels * bits / 8)).putShort((short) bits);
        b.put(extraChunks);
        b.put(new byte[] {'d', 'a', 't', 'a'}).putInt(data.length).put(data);
        if ((data.length & 1) != 0) {
            b.put((byte) 0);
        }
        return java.util.Arrays.copyOf(b.array(), b.position());
    }

    private static int dataSizeOffset(byte[] wav) {
        for (int i = 12; i + 4 <= wav.length; i++) {
            if (wav[i] == 'd' && wav[i + 1] == 'a' && wav[i + 2] == 't' && wav[i + 3] == 'a') {
                return i + 4;
            }
        }
        throw new IllegalStateException("no data chunk");
    }

    private static byte[] le32(int v) {
        byte[] d = new byte[4];
        putLe32(d, 0, v);
        return d;
    }

    private static void putLe32(byte[] d, int o, int v) {
        d[o] = (byte) v;
        d[o + 1] = (byte) (v >> 8);
        d[o + 2] = (byte) (v >> 16);
        d[o + 3] = (byte) (v >> 24);
    }
}
