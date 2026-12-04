package net.acousticarchitect.storage;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioValidationTest {
    private static final int MAX = 8 * 1024 * 1024;

    private static AudioInfo valid(ValidationResult result) {
        assertInstanceOf(ValidationResult.Valid.class, result, () -> "expected Valid but got " + result);
        return ((ValidationResult.Valid) result).info();
    }

    private static void assertFrames(long expected, long actual) {
        assertTrue(Math.abs(expected - actual) <= 2048, "frames " + actual + " not within 2048 of " + expected);
    }

    @Test
    void stereoOggFixture() throws Exception {
        AudioInfo info = valid(OggValidator.validate(TestFixtures.load("tone_stereo_44k.ogg"), MAX));
        assertEquals(StoredFormat.OGG, info.format());
        assertEquals(2, info.channels());
        assertEquals(44100, info.sampleRate());
        assertFrames(132_300, info.totalFrames());
    }

    @Test
    void monoOggFixture() throws Exception {
        AudioInfo info = valid(OggValidator.validate(TestFixtures.load("sweep_mono_22k.ogg"), MAX));
        assertEquals(1, info.channels());
        assertEquals(22050, info.sampleRate());
        assertTrue(info.totalFrames() > 0);
    }

    @Test
    void oggWithGarbageIsInvalid() {
        byte[] data = new byte[200];
        new Random(7).nextBytes(data);
        System.arraycopy("OggS".getBytes(StandardCharsets.US_ASCII), 0, data, 0, 4);
        assertInstanceOf(ValidationResult.Invalid.class, OggValidator.validate(data, MAX));
    }

    @Test
    void randomBytesAreInvalid() {
        byte[] data = new byte[500];
        new Random(8).nextBytes(data);
        assertInstanceOf(ValidationResult.Invalid.class, OggValidator.validate(data, MAX));
        assertInstanceOf(ValidationResult.Invalid.class, AudioValidator.validate(data, MAX));
        assertInstanceOf(ValidationResult.Invalid.class, WavValidator.validate(data, MAX));
    }

    @Test
    void oversizedOggIsInvalid() throws Exception {
        byte[] data = TestFixtures.load("tone_stereo_44k.ogg");
        assertInstanceOf(ValidationResult.Invalid.class, OggValidator.validate(data, data.length - 1));
        assertInstanceOf(ValidationResult.Invalid.class, OggValidator.validate(new byte[0], MAX));
    }

    @Test
    void stereoWavFixture() throws Exception {
        AudioInfo info = valid(WavValidator.validate(TestFixtures.load("tone_stereo_44k.wav"), MAX));
        assertEquals(StoredFormat.WAV, info.format());
        assertEquals(2, info.channels());
        assertEquals(44100, info.sampleRate());
        assertEquals(44100, info.totalFrames());
    }

    @Test
    void monoWavFixture() throws Exception {
        AudioInfo info = valid(WavValidator.validate(TestFixtures.load("tone_mono_22k.wav"), MAX));
        assertEquals(1, info.channels());
        assertEquals(22050, info.sampleRate());
        assertEquals(22050, info.totalFrames());
    }

    @Test
    void truncatedWavDataChunkIsInvalid() throws Exception {
        byte[] wav = TestFixtures.load("tone_stereo_44k.wav");
        byte[] truncated = java.util.Arrays.copyOf(wav, wav.length / 2);
        assertInstanceOf(ValidationResult.Invalid.class, WavValidator.validate(truncated, MAX));
    }

    @Test
    void eightBitWavIsInvalid() throws Exception {
        byte[] wav = TestFixtures.load("tone_mono_22k.wav");
        int fmt = TestFixtures.chunkBody(wav, "fmt ");
        wav[fmt + 14] = 8;
        ValidationResult result = WavValidator.validate(wav, MAX);
        assertInstanceOf(ValidationResult.Invalid.class, result);
        assertTrue(((ValidationResult.Invalid) result).reason().contains("16-bit"));
    }

    @Test
    void nonRiffWavIsInvalid() throws Exception {
        byte[] wav = TestFixtures.load("tone_mono_22k.wav");
        wav[0] = 'X';
        assertInstanceOf(ValidationResult.Invalid.class, WavValidator.validate(wav, MAX));
    }

    @Test
    void dispatchesOnMagic() throws Exception {
        assertEquals(StoredFormat.OGG, valid(AudioValidator.validate(TestFixtures.load("tone_stereo_44k.ogg"), MAX)).format());
        assertEquals(StoredFormat.WAV, valid(AudioValidator.validate(TestFixtures.load("tone_mono_22k.wav"), MAX)).format());
        ValidationResult other = AudioValidator.validate("hello world, not audio".getBytes(StandardCharsets.US_ASCII), MAX);
        assertEquals(new ValidationResult.Invalid("Unsupported format: only .ogg and .wav"), other);
    }
}
