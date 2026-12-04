package net.acousticarchitect.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.lwjgl.system.MemoryUtil;

class OggPageSlicerTest {

    @ParameterizedTest
    @ValueSource(strings = {TestAudio.STEREO_OGG, TestAudio.SWEEP_OGG, TestAudio.LONG_OGG})
    void sliceDecodesIdenticallyToOriginalRange(String fixture) throws Exception {
        byte[] ogg = TestAudio.bytes(fixture);
        PcmClip ref = TestAudio.reference(fixture);
        int ch = ref.channels();
        long total = ref.frames();
        long[][] ranges = {
                {0, 1000}, {1, 5000}, {777, 4096}, {4095, 4097}, {12345, 20001}, {total / 2, total / 2 + 3333},
                {total - 5000, total}, {total - 1, total}, {0, total}, {10, -1}, {total / 3, total / 3 + 1},
        };
        for (long[] r : ranges) {
            long end = r[1] < 0 ? total : r[1];
            OggPageSlicer.Slice slice = OggPageSlicer.slice(ogg, r[0], r[1]);
            String what = fixture + " [" + r[0] + "," + end + ")";

            // structure: valid CRCs (parseAll verifies), sequence numbers, BOS/EOS flags, rebased granules
            List<OggPage> pages = OggPage.parseAll(slice.ogg());
            for (int i = 0; i < pages.size(); i++) {
                assertEquals(i, pages.get(i).sequence(), what);
                int flags = pages.get(i).headerType();
                assertEquals(i == 0, (flags & OggPage.FLAG_BOS) != 0, what);
                assertEquals(i == pages.size() - 1, (flags & OggPage.FLAG_EOS) != 0, what);
            }
            assertEquals(pages.get(0).serial(), pages.get(pages.size() - 1).serial());

            // decoded content
            ByteBuffer buf = TestAudio.direct(slice.ogg());
            PcmClip decoded;
            try {
                decoded = VorbisDecoder.decodeAll(buf);
            } finally {
                MemoryUtil.memFree(buf);
            }
            assertEquals(ch, decoded.channels(), what);
            assertEquals(ref.sampleRate(), decoded.sampleRate(), what);
            long from = r[0] - slice.frameOffset();
            long to = end - slice.frameOffset();
            assertTrue(from >= 0, what + " frameOffset " + slice.frameOffset());
            assertTrue(to <= decoded.frames(), what + " slice has " + decoded.frames() + " frames, need " + to);
            double max = 0;
            for (long f = 0; f < end - r[0]; f++) {
                for (int c = 0; c < ch; c++) {
                    float a = decoded.interleaved()[(int) (from + f) * ch + c];
                    float b = ref.interleaved()[(int) (r[0] + f) * ch + c];
                    max = Math.max(max, Math.abs(a - b));
                }
            }
            assertTrue(max < 1e-4, what + " max diff " + max);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {TestAudio.STEREO_OGG, TestAudio.LONG_OGG})
    void shortRangeSliceIsMuchSmaller(String fixture) throws Exception {
        byte[] ogg = TestAudio.bytes(fixture);
        PcmClip ref = TestAudio.reference(fixture);
        long mid = ref.frames() / 2;
        OggPageSlicer.Slice s = OggPageSlicer.slice(ogg, mid, mid + ref.sampleRate() / 4);
        assertTrue(s.ogg().length < (int) (ogg.length * 0.6), fixture + ": " + s.ogg().length + " vs " + ogg.length);
        assertTrue(s.frameOffset() > 0 && s.frameOffset() <= mid);
        // the standalone slice also streams through the clip stream, sample exact at the residual offset
        ByteBuffer buf = TestAudio.direct(s.ogg());
        try (ClippedVorbisStream st = ClippedVorbisStream.open(buf, true,
                ClipSpec.range(mid - s.frameOffset(), mid - s.frameOffset() + 1000))) {
            float[] got = TestAudio.drain(st, 256, Long.MAX_VALUE);
            int ch = ref.channels();
            assertEquals(1000 * ch, got.length);
            for (int i = 0; i < got.length; i++) {
                assertEquals(ref.interleaved()[(int) mid * ch + i], got[i], 1e-4f);
            }
        }
    }

    @Test
    void crcDetectsCorruptionAndSliceRejectsBadInput() throws Exception {
        byte[] ogg = TestAudio.bytes(TestAudio.SWEEP_OGG);
        assertEquals(OggPage.parseAll(ogg).size() > 3, true);
        byte[] bad = ogg.clone();
        bad[bad.length / 2] ^= 0x55;
        assertThrows(AudioFormatException.class, () -> OggPage.parseAll(bad));
        assertThrows(AudioFormatException.class, () -> OggPageSlicer.slice(bad, 0, 100));
        assertThrows(AudioFormatException.class, () -> OggPageSlicer.slice(java.util.Arrays.copyOf(ogg, ogg.length - 7), 0, 100));
        assertThrows(AudioFormatException.class, () -> OggPageSlicer.slice(new byte[40], 0, 100));
        assertThrows(IllegalArgumentException.class, () -> OggPageSlicer.slice(ogg, 500, 500));
        assertThrows(IllegalArgumentException.class, () -> OggPageSlicer.slice(ogg, -1, 500));
        assertThrows(IllegalArgumentException.class, () -> OggPageSlicer.slice(ogg, 10_000_000, -1));
    }

    @Test
    void crcMatchesKnownVector() {
        // CRC of an all-zero 27-byte header region is 0 by construction (init 0, no xorout)
        assertEquals(0, OggPage.computeCrc(new byte[27], 0, 27));
        byte[] ogg = TestAudio.bytes(TestAudio.STEREO_OGG);
        assertEquals(OggPage.le32(ogg, 22), OggPage.computeCrc(ogg, 0, 27 + (ogg[26] & 0xFF) + bodyLen(ogg)));
    }

    private static int bodyLen(byte[] ogg) {
        int n = 0;
        for (int i = 0; i < (ogg[26] & 0xFF); i++) {
            n += ogg[27 + i] & 0xFF;
        }
        return n;
    }
}
