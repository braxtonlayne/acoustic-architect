package net.acousticarchitect.client.studio.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import net.acousticarchitect.audio.ClipSpec;
import net.acousticarchitect.audio.ClippedVorbisStream;
import net.acousticarchitect.audio.EdgeFades;
import net.acousticarchitect.audio.Gain;
import net.acousticarchitect.audio.PcmClip;
import net.acousticarchitect.audio.VorbisDecoder;
import net.acousticarchitect.audio.WavReader;
import net.acousticarchitect.client.audio.ClipSpecs;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.storage.AudioInfo;
import net.acousticarchitect.storage.AudioValidator;
import net.acousticarchitect.storage.ValidationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.system.MemoryUtil;

class BakerTest {
    private static float[] drain(ClippedVorbisStream s, long frames) {
        int ch = s.channels();
        float[] out = new float[(int) frames * ch];
        int got = 0;
        float[] chunk = new float[4096 * ch];
        while (got < frames) {
            int n = s.read(chunk, (int) Math.min(4096, frames - got));
            if (n <= 0) {
                break;
            }
            System.arraycopy(chunk, 0, out, got * ch, n * ch);
            got += n;
        }
        return java.util.Arrays.copyOf(out, got * ch);
    }

    @ParameterizedTest
    @ValueSource(strings = {Fixtures.STEREO_OGG, Fixtures.SWEEP_OGG, Fixtures.LONG_OGG})
    void oggResidualRangePlaysTheOriginalSelection(String fixture) throws Exception {
        byte[] ogg = Fixtures.bytes(fixture);
        ByteBuffer whole = Fixtures.direct(ogg);
        VorbisDecoder.VorbisInfo info;
        try {
            info = VorbisDecoder.probe(whole);
        } finally {
            MemoryUtil.memFree(whole);
        }
        long total = info.totalFrames();
        long[][] selections = {{0, total}, {1000, 6000}, {total / 3, total / 3 + 4321}, {total - 3000, total}, {777, 778 + 100}};
        for (long[] sel : selections) {
            long start = sel[0];
            long end = Math.min(sel[1], total);
            long loop = start + (end - start) / 3;
            float gain = -3.5f;
            Baker.Result baked = Baker.bakeOgg(ogg, start, end, loop, gain);
            ClipRange res = baked.residual();
            String what = fixture + " " + start + ".." + end;
            assertEquals(AudioFormat.OGG, baked.format(), what);
            assertEquals(gain, res.normalizeGainDb(), what);
            assertEquals(Baker.EDGE_FADE_MS, res.edgeFadeMs(), what);
            assertEquals(end - start, res.endSample() - res.startSample(), what);
            assertEquals(loop - start, res.loopStartSample() - res.startSample(), what);
            assertTrue(res.startSample() >= 0, what);

            ClipSpec expectedSpec = new ClipSpec(start, end, start, false, false, Gain.dbToLinear(gain),
                    EdgeFades.msToFrames(Baker.EDGE_FADE_MS, info.sampleRate()));
            float[] expected;
            try (ClippedVorbisStream s = ClippedVorbisStream.open(Fixtures.direct(ogg), true, expectedSpec)) {
                expected = drain(s, end - start);
            }
            ClipSpec bakedSpec = ClipSpecs.map(res, info.sampleRate(), false, false, 1f);
            float[] actual;
            try (ClippedVorbisStream s = ClippedVorbisStream.open(Fixtures.direct(baked.file()), true, bakedSpec)) {
                actual = drain(s, end - start);
            }
            assertEquals(expected.length, actual.length, what);
            for (int i = 0; i < expected.length; i++) {
                assertEquals(expected[i], actual[i], 1e-4f, what + " sample " + i);
            }
            // the baked file is a valid, smaller (or equal) upload
            ValidationResult v = AudioValidator.validate(baked.file(), Integer.MAX_VALUE);
            assertTrue(v instanceof ValidationResult.Valid, what);
            AudioInfo bi = ((ValidationResult.Valid) v).info();
            assertTrue(bi.totalFrames() >= res.endSample(), what);
            assertTrue(baked.file().length <= ogg.length, what);
        }
    }

    @Test
    void wavBakeIsExactWithGainAndFadesInTheSamples() throws Exception {
        byte[] wavBytes = Fixtures.bytes(Fixtures.STEREO_WAV);
        PcmClip src = WavReader.read(wavBytes);
        int ch = src.channels();
        long start = 1000;
        long end = 9000;
        long loop = 3000;
        float gainDb = 4f;
        Baker.Result baked = Baker.bakeWav(src, start, end, loop, gainDb);
        assertEquals(AudioFormat.WAV, baked.format());
        assertEquals(new ClipRange(0, -1, loop - start, 0f, 0), baked.residual());

        PcmClip out = WavReader.read(baked.file());
        assertEquals(ch, out.channels());
        assertEquals(src.sampleRate(), out.sampleRate());
        assertEquals(end - start, out.frames());
        int fade = EdgeFades.msToFrames(Baker.EDGE_FADE_MS, src.sampleRate());
        assertTrue(fade > 1 && fade * 2 < out.frames());
        float g = Gain.dbToLinear(gainDb);
        float tol = 1.5f / 32768f;
        for (int f = 0; f < out.frames(); f++) {
            float fadeGain = Math.min(EdgeFades.inGain(f, fade), EdgeFades.outGain(out.frames() - 1 - f, fade));
            for (int c = 0; c < ch; c++) {
                float want = src.interleaved()[(int) (start + f) * ch + c] * g * fadeGain;
                want = Math.max(-1f, Math.min(32767f / 32768f, want));
                assertEquals(want, out.interleaved()[f * ch + c], tol, "frame " + f + " ch " + c);
            }
        }
        assertEquals(0f, out.interleaved()[0], 0f);
        assertEquals(0f, out.interleaved()[(out.frames() - 1) * ch], 0f);
    }

    @Test
    void wavBakeWithoutGainKeepsTheMiddleBitExact() throws Exception {
        PcmClip src = WavReader.read(Fixtures.bytes(Fixtures.MONO_WAV));
        Baker.Result baked = Baker.bakeWav(src, 100, 2100, 100, 0f);
        PcmClip out = WavReader.read(baked.file());
        int fade = EdgeFades.msToFrames(Baker.EDGE_FADE_MS, src.sampleRate());
        for (int f = fade; f < out.frames() - fade; f++) {
            assertEquals(src.interleaved()[100 + f], out.interleaved()[f], 0f, "frame " + f);
        }
        assertEquals(0L, baked.residual().loopStartSample());
    }
}
