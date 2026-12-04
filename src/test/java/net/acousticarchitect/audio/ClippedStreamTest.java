package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.system.MemoryUtil;

class ClippedStreamTest {
    private static final int[] READ_SIZES = {1, 7, 1024, 8192};

    /** (start, end, loopStart) triples at odd, non-frame-aligned positions; -1 end = EOF. */
    private static long[][] ranges(long total) {
        return new long[][] {
                {0, -1, 0},
                {1234, 40001, 5555},
                {12345, -1, 20001},
                {777, 30003, 100},          // loop start before start: loops from start
                {1001, 1500, 1200},         // tiny loop, inside one decode chunk
                {total - 5000, -1, total - 3001},
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {TestAudio.STEREO_OGG, TestAudio.SWEEP_OGG})
    void loopMatchesReferenceFrameByFrame(String fixture) throws Exception {
        PcmClip ref = TestAudio.reference(fixture);
        for (long[] r : ranges(ref.frames())) {
            ClipSpec spec = new ClipSpec(r[0], r[1], r[2], true, false, 1f, 0);
            long end = spec.resolvedEnd(ref.frames());
            long n = (end - r[0]) + 2 * (end - spec.effectiveLoopStart()) + 777;
            float[] want = TestAudio.expected(ref, spec, n, false);
            for (int size : READ_SIZES) {
                if (size == 1 && n > 150_000) {
                    continue; // keep the one-frame reads quick
                }
                ByteBuffer buf = TestAudio.direct(fixture);
                try (ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, spec)) {
                    float[] got = TestAudio.drain(s, size, n);
                    assertEquals(want.length, got.length, fixture + " " + java.util.Arrays.toString(r) + " size " + size);
                    assertEquals(0.0, TestAudio.maxAbsDiff(want, got), 1e-6,
                            fixture + " " + java.util.Arrays.toString(r) + " size " + size);
                    assertFalse(s.isEof());
                }
                try (ClippedPcmStream s = ClippedPcmStream.of(ref, spec)) {
                    float[] got = TestAudio.drain(s, size, n);
                    assertArrayEquals(want, got);
                }
            }
        }
    }

    /**
     * The Studio's loop-seam audition: start 2 s before the end, then wrap to a loop point that lies before that
     * start, in one stream and frame-exact against the reference decode.
     */
    @ParameterizedTest
    @ValueSource(strings = {TestAudio.STEREO_OGG, TestAudio.SWEEP_OGG})
    void loopBeforeStartWrapsToTheEarlierLoopPoint(String fixture) throws Exception {
        PcmClip ref = TestAudio.reference(fixture);
        long end = ref.frames() - 1001;
        long from = end - 2L * ref.sampleRate() / 3;
        long loopPoint = 4321;
        ClipSpec spec = new ClipSpec(from, end, loopPoint, true, false, 1f, 0, true);
        assertEquals(loopPoint, spec.effectiveLoopStart());
        long n = (end - from) + 2 * (end - loopPoint) + 333;
        float[] want = TestAudio.expected(ref, spec, n, false);
        for (int size : new int[] {7, 1024, 8192}) {
            try (ClippedVorbisStream s = ClippedVorbisStream.open(TestAudio.direct(fixture), true, spec)) {
                assertEquals(0.0, TestAudio.maxAbsDiff(want, TestAudio.drain(s, size, n)), 1e-6, fixture + " size " + size);
            }
            try (ClippedPcmStream s = ClippedPcmStream.of(ref, spec)) {
                assertArrayEquals(want, TestAudio.drain(s, size, n));
            }
        }
        // clamping keeps the earlier loop point
        assertEquals(loopPoint, spec.clampTo(ref.frames()).effectiveLoopStart());
    }

    @ParameterizedTest
    @ValueSource(strings = {TestAudio.STEREO_OGG, TestAudio.SWEEP_OGG})
    void oneShotReturnsExactlyEndMinusStartThenZero(String fixture) throws Exception {
        PcmClip ref = TestAudio.reference(fixture);
        for (long[] r : ranges(ref.frames())) {
            ClipSpec spec = new ClipSpec(r[0], r[1], r[2], false, false, 1f, 0);
            long end = spec.resolvedEnd(ref.frames());
            for (int size : new int[] {7, 1024, 8192}) {
                ByteBuffer buf = TestAudio.direct(fixture);
                try (ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, spec)) {
                    float[] got = TestAudio.drain(s, size, Long.MAX_VALUE);
                    assertEquals((end - r[0]) * ref.channels(), got.length);
                    assertEquals(0.0, TestAudio.maxAbsDiff(TestAudio.expected(ref, spec, end - r[0], false), got), 1e-6);
                    assertTrue(s.isEof());
                    assertEquals(0, s.read(new float[8 * ref.channels()], 8));
                    assertEquals(end, s.positionFrame());
                }
            }
        }
    }

    @Test
    void seekIsSampleExact() throws Exception {
        PcmClip ref = TestAudio.reference(TestAudio.STEREO_OGG);
        for (long start : new long[] {12345, 1, 4095, 4096, 4097, 99999, ref.frames() - 1}) {
            ByteBuffer buf = TestAudio.direct(TestAudio.STEREO_OGG);
            try (ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, ClipSpec.range(start, -1))) {
                assertEquals(start, s.positionFrame());
                float[] got = TestAudio.drain(s, 1000, 3000);
                int n = got.length;
                float[] want = java.util.Arrays.copyOfRange(ref.interleaved(), (int) start * 2, (int) start * 2 + n);
                assertEquals(0.0, TestAudio.maxAbsDiff(want, got), 1e-6, "start " + start);
            }
        }
    }

    @Test
    void restartReappliesIntroAndFade() throws Exception {
        ClipSpec spec = new ClipSpec(2000, 9000, 4000, true, false, 1f, 100);
        ByteBuffer buf = TestAudio.direct(TestAudio.SWEEP_OGG);
        try (ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, spec)) {
            float[] a = new float[30000];
            float[] b = new float[30000];
            assertEquals(30000, s.read(a, 30000));
            s.restart();
            assertEquals(2000, s.positionFrame());
            assertEquals(30000, s.read(b, 30000));
            assertArrayEquals(a, b);
            assertEquals(0f, a[0], 0f);
        }
    }

    @Test
    void stereoDownmixToMono() throws Exception {
        PcmClip ref = TestAudio.reference(TestAudio.STEREO_OGG);
        ClipSpec spec = new ClipSpec(300, 70001, 1000, true, true, 1f, 0);
        ByteBuffer buf = TestAudio.direct(TestAudio.STEREO_OGG);
        try (ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, spec)) {
            assertEquals(1, s.channels());
            assertEquals(44100, s.sampleRate());
            assertEquals(ref.frames(), s.totalFrames());
            long n = 150_000;
            float[] got = TestAudio.drain(s, 1024, n);
            assertEquals(0.0, TestAudio.maxAbsDiff(TestAudio.expected(ref, spec, n, true), got), 1e-6);
        }
        try (ClippedPcmStream s = ClippedPcmStream.of(ref, spec)) {
            assertEquals(1, s.channels());
            assertArrayEquals(TestAudio.expected(ref, spec, 150_000, true), TestAudio.drain(s, 4096, 150_000));
        }
    }

    @Test
    void downmixIsIgnoredForMonoSources() throws Exception {
        ByteBuffer buf = TestAudio.direct(TestAudio.SWEEP_OGG);
        try (ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, new ClipSpec(0, -1, 0, false, true, 1f, 0))) {
            assertEquals(1, s.channels());
            assertEquals(s.totalFrames(), TestAudio.drain(s, 512, Long.MAX_VALUE).length);
        }
    }

    @Test
    void gainAndEdgeFades() throws Exception {
        PcmClip ref = TestAudio.reference(TestAudio.SWEEP_OGG);
        int fade = 500;
        float gain = 0.5f;
        long start = 3001;
        long end = 20001;

        ClipSpec once = new ClipSpec(start, end, start, false, false, gain, fade);
        float[] got = TestAudio.drain(ClippedPcmStream.of(ref, once), 777, Long.MAX_VALUE);
        assertEquals(end - start, got.length);
        for (int i = 0; i < got.length; i++) {
            float g = gain;
            if (i < fade) {
                g *= (float) i / fade;
            }
            long rem = got.length - 1 - i;
            if (rem < fade) {
                g *= (float) rem / fade;
            }
            assertEquals(ref.interleaved()[(int) start + i] * g, got[i], 1e-6f, "frame " + i);
        }
        assertEquals(0f, got[0], 0f);
        assertEquals(0f, got[got.length - 1], 0f);

        ByteBuffer buf = TestAudio.direct(TestAudio.SWEEP_OGG);
        try (ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, once)) {
            assertArrayEquals(got, TestAudio.drain(s, 1024, Long.MAX_VALUE), 1e-6f);
        }

        // looping: fade-in on the first pass only, never a fade-out
        ClipSpec loop = new ClipSpec(start, end, start + 100, true, false, gain, fade);
        long n = (end - start) * 3;
        float[] l = TestAudio.drain(ClippedPcmStream.of(ref, loop), 1000, n);
        for (long i = 0; i < n; i++) {
            long frame = i < end - start ? start + i : start + 100 + (i - (end - start)) % (end - start - 100);
            float g = gain;
            if (i < fade) {
                g *= (float) i / fade;
            }
            assertEquals(ref.interleaved()[(int) frame] * g, l[(int) i], 1e-6f, "loop frame " + i);
        }
    }

    @Test
    void degenerateClipsEndInsteadOfSpinning() throws Exception {
        PcmClip ref = TestAudio.reference(TestAudio.SWEEP_OGG);
        float[] buf = new float[64];
        try (ClippedPcmStream s = ClippedPcmStream.of(ref, new ClipSpec(100, 100, 100, true, false, 1f, 0))) {
            assertTrue(s.isEof());
            assertEquals(0, s.read(buf, 64));
        }
        try (ClippedPcmStream s = ClippedPcmStream.of(ref, new ClipSpec(100, 164, 164, true, false, 1f, 0))) {
            assertEquals(64, s.read(buf, 64));
            assertEquals(0, s.read(buf, 64)); // loop start at the end: nothing to loop
            assertTrue(s.isEof());
        }
        try (ClippedPcmStream s = ClippedPcmStream.of(ref, new ClipSpec(ref.frames() + 10, -1, 0, false, false, 1f, 0))) {
            assertEquals(0, s.read(buf, 64));
        }
    }

    @Test
    void decodedAndStreamedPathsAreIdentical() throws Exception {
        // long file (> 5 s) streams, short files decode; both must equal a reference clip stream
        ByteBuffer longBuf = TestAudio.direct(TestAudio.LONG_OGG);
        PcmClip longRef = TestAudio.reference(TestAudio.LONG_OGG);
        ClipSpec spec = new ClipSpec(5001, 150001, 33333, true, false, 0.8f, 0);
        try (PcmSource s = AudioSources.open(longBuf, true, spec)) {
            assertInstanceOf(ClippedVorbisStream.class, s);
            long n = 400_000;
            float[] got = TestAudio.drain(s, 1500, n);
            float[] want = TestAudio.drain(ClippedPcmStream.of(longRef, spec), 999, n);
            assertEquals(0.0, TestAudio.maxAbsDiff(want, got), 1e-6);
        }
        ByteBuffer shortBuf = TestAudio.direct(TestAudio.STEREO_OGG);
        ClipSpec spec2 = new ClipSpec(1000, 100000, 20000, true, true, 1f, 64);
        PcmClip shortRef = TestAudio.reference(TestAudio.STEREO_OGG);
        try (PcmSource s = AudioSources.open(shortBuf, true, spec2)) {
            assertInstanceOf(ClippedPcmStream.class, s);
            ByteBuffer again = TestAudio.direct(TestAudio.STEREO_OGG);
            try (ClippedVorbisStream v = ClippedVorbisStream.open(again, true, spec2)) {
                assertEquals(0.0, TestAudio.maxAbsDiff(TestAudio.drain(s, 700, 300_000), TestAudio.drain(v, 2048, 300_000)), 1e-6);
            }
        }
        assertEquals(shortRef.frames(), 132300);
    }

    @Test
    void openFileMapsAndReleases(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("a.ogg");
        Files.write(f, TestAudio.bytes(TestAudio.LONG_OGG));
        try (ClippedVorbisStream s = ClippedVorbisStream.openFile(f, ClipSpec.range(100, 5000))) {
            assertEquals(4900, TestAudio.drain(s, 1024, Long.MAX_VALUE).length);
        }
        Files.delete(f); // fails on Windows if the mapping were still alive
        try (PcmSource s = AudioSources.openFile(writeCopy(dir), ClipSpec.whole())) {
            assertEquals(s.totalFrames(), TestAudio.drain(s, 4096, Long.MAX_VALUE).length);
        }
    }

    private static Path writeCopy(Path dir) throws Exception {
        Path f = dir.resolve("b.ogg");
        Files.write(f, TestAudio.bytes(TestAudio.SWEEP_OGG));
        return f;
    }

    @Test
    void invalidInputIsRejectedAndOwnedBufferFreed() {
        ByteBuffer junk = MemoryUtil.memAlloc(256);
        for (int i = 0; i < 256; i++) {
            junk.put((byte) i);
        }
        junk.flip();
        assertThrows(AudioFormatException.class, () -> ClippedVorbisStream.open(junk, true, ClipSpec.whole()));
        assertThrows(IllegalArgumentException.class,
                () -> ClippedVorbisStream.open(ByteBuffer.allocate(16), false, ClipSpec.whole()));
    }

    @Test
    void closedStreamRefusesReadsAndCloseIsIdempotent() throws Exception {
        ByteBuffer buf = TestAudio.direct(TestAudio.SWEEP_OGG);
        ClippedVorbisStream s = ClippedVorbisStream.open(buf, true, ClipSpec.whole());
        s.close();
        s.close();
        assertThrows(IllegalStateException.class, () -> s.read(new float[8], 8));
    }
}
