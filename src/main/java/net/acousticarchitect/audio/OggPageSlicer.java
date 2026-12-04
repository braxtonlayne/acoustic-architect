package net.acousticarchitect.audio;

import java.io.ByteArrayOutputStream;
import java.util.List;

/**
 * Bake Trim without re-encoding: cuts a short range out of an Ogg Vorbis file at page level.
 *
 * <p>The result holds the original header pages plus only the audio pages needed to decode the range exactly: it
 * starts early enough to include the packet before the first wanted sample (MDCT overlap pre-roll) and ends at the
 * page whose granule position reaches the end of the range. Pages are renumbered, granule positions rebased so the
 * slice is a standalone stream, CRCs recomputed, BOS on the first and EOS on the last page.
 *
 * <p>Original frame {@code f} is slice frame {@code f - frameOffset}. Stateless and thread-safe; works on heap
 * arrays and is meant to run off-thread.
 */
public final class OggPageSlicer {
    private OggPageSlicer() {
    }

    /**
     * @param ogg         the standalone Ogg Vorbis file
     * @param frameOffset original frame {@code f} equals slice frame {@code f - frameOffset}
     */
    public record Slice(byte[] ogg, long frameOffset) {
    }

    /** One Vorbis packet's location, enough to find the pages around a sample. */
    private record PacketRef(int startPage, int endPage, int firstByte) {
    }

    /**
     * @param startFrame first frame wanted (inclusive)
     * @param endFrame   last frame wanted (exclusive); negative or past the end means end of file
     * @throws AudioFormatException  the input is not a single-stream Ogg Vorbis file this slicer understands
     * @throws IllegalArgumentException the range is empty or starts past the end of the audio
     */
    public static Slice slice(byte[] ogg, long startFrame, long endFrame) throws AudioFormatException {
        List<OggPage> pages = OggPage.parseAll(ogg);
        Scan scan = scan(ogg, pages);
        int packetCount = scan.audio.length;
        long[] cum = new long[packetCount];
        int prev = scan.layout.blocksizeOf(scan.audio[0].firstByte);
        for (int k = 1; k < packetCount; k++) {
            int n = scan.layout.blocksizeOf(scan.audio[k].firstByte);
            cum[k] = cum[k - 1] + prev / 4 + n / 4;
            prev = n;
        }
        checkGranules(pages, scan, cum);

        OggPage lastPage = pages.get(pages.size() - 1);
        long total = lastPage.granule() >= 0 ? Math.min(lastPage.granule(), cum[packetCount - 1]) : cum[packetCount - 1];
        long end = endFrame < 0 || endFrame > total ? total : endFrame;
        if (startFrame < 0 || startFrame >= end) {
            throw new IllegalArgumentException("empty or invalid frame range [" + startFrame + ", " + endFrame
                    + ") for " + total + " frames");
        }

        // packet that produces the first wanted frame, and the one before it (overlap pre-roll)
        int producer = 1;
        while (producer < packetCount - 1 && cum[producer] <= startFrame) {
            producer++;
        }
        int pre = producer - 1;
        int firstPage = scan.audio[pre].startPage;
        while (firstPage > scan.lastHeaderPage + 1 && (pages.get(firstPage).headerType() & OggPage.FLAG_CONTINUED) != 0) {
            firstPage--;
        }
        if ((pages.get(firstPage).headerType() & OggPage.FLAG_CONTINUED) != 0) {
            throw new AudioFormatException("Ogg audio starts with a continued packet");
        }
        int firstPacket = 0;
        while (scan.audio[firstPacket].startPage < firstPage) {
            firstPacket++;
        }
        long frameOffset = cum[firstPacket];

        int lastIdx = pages.size() - 1;
        int endPage = lastIdx;
        for (int p = firstPage; p <= lastIdx; p++) {
            long g = pages.get(p).granule();
            if (g >= end) {
                endPage = p;
                break;
            }
        }

        int headerPages = scan.lastHeaderPage + 1;
        int outPages = headerPages + (endPage - firstPage + 1);
        int size = 0;
        for (int p = 0; p < headerPages; p++) {
            size += pages.get(p).length();
        }
        for (int p = firstPage; p <= endPage; p++) {
            size += pages.get(p).length();
        }
        byte[] out = new byte[size];
        int w = 0;
        int seq = 0;
        for (int p = 0; p < outPages; p++) {
            OggPage src = pages.get(p < headerPages ? p : firstPage + (p - headerPages));
            boolean audio = p >= headerPages;
            System.arraycopy(ogg, src.offset(), out, w, src.length());
            int type = src.headerType();
            if (audio) {
                type &= ~(OggPage.FLAG_BOS | OggPage.FLAG_CONTINUED | OggPage.FLAG_EOS);
                if (p == outPages - 1) {
                    type |= OggPage.FLAG_EOS;
                }
                long g = src.granule();
                if (g >= 0) {
                    g -= frameOffset;
                    if (g < 0) {
                        throw new AudioFormatException("Ogg granule positions are inconsistent with the stream");
                    }
                }
                OggPage.putLe64(out, w + 6, g < 0 ? -1L : g);
            }
            out[w + 5] = (byte) type;
            OggPage.putLe32(out, w + 18, seq++);
            OggPage.putLe32(out, w + 22, OggPage.computeCrc(out, w, src.length()));
            w += src.length();
        }
        return new Slice(out, frameOffset);
    }

    private static final class Scan {
        VorbisLayout layout;
        PacketRef[] audio;
        int lastHeaderPage;
        /** For each page, the index of the last audio packet that ends on it, or -1. */
        int[] lastEndingOnPage;
    }

    /** Splits the pages into packets, parses the three header packets and indexes the audio packets. */
    private static Scan scan(byte[] ogg, List<OggPage> pages) throws AudioFormatException {
        OggPage first = pages.get(0);
        if ((first.headerType() & OggPage.FLAG_BOS) == 0) {
            throw new AudioFormatException("Ogg file does not start with a beginning-of-stream page");
        }
        for (int i = 1; i < pages.size(); i++) {
            if ((pages.get(i).headerType() & OggPage.FLAG_BOS) != 0) {
                throw new AudioFormatException("Ogg file has more than one logical stream");
            }
        }
        ByteArrayOutputStream[] headers = {new ByteArrayOutputStream(), new ByteArrayOutputStream(), new ByteArrayOutputStream()};
        java.util.ArrayList<PacketRef> audio = new java.util.ArrayList<>();
        int packetIndex = 0;
        int lastHeaderPage = -1;
        int len = 0;
        int startPage = -1;
        int firstByte = 0;
        int[] endsOn = new int[pages.size()];
        java.util.Arrays.fill(endsOn, -1);
        for (int p = 0; p < pages.size(); p++) {
            OggPage page = pages.get(p);
            int table = page.segmentTableOffset();
            int pos = page.bodyOffset();
            for (int s = 0; s < page.segments(); s++) {
                int lace = ogg[table + s] & 0xFF;
                if (len == 0 && startPage < 0) {
                    startPage = p;
                    firstByte = lace > 0 ? ogg[pos] & 0xFF : 0;
                }
                if (packetIndex < 3) {
                    headers[packetIndex].write(ogg, pos, lace);
                }
                len += lace;
                pos += lace;
                if (lace < 255) {
                    if (packetIndex < 3) {
                        if (packetIndex == 2) {
                            lastHeaderPage = p;
                        }
                    } else {
                        if (len == 0) {
                            throw new AudioFormatException("Ogg Vorbis stream has an empty audio packet");
                        }
                        audio.add(new PacketRef(startPage, p, firstByte));
                        endsOn[p] = audio.size() - 1;
                    }
                    packetIndex++;
                    len = 0;
                    startPage = -1;
                }
            }
        }
        if (packetIndex < 4) {
            throw new AudioFormatException("Ogg Vorbis stream has no audio packets");
        }
        Scan scan = new Scan();
        scan.layout = VorbisLayout.parse(headers[0].toByteArray(), headers[2].toByteArray());
        scan.audio = audio.toArray(new PacketRef[0]);
        scan.lastHeaderPage = lastHeaderPage;
        scan.lastEndingOnPage = endsOn;
        if (scan.audio[0].startPage != lastHeaderPage + 1) {
            throw new AudioFormatException("Ogg Vorbis audio does not start on its own page");
        }
        return scan;
    }

    /** Granule positions must agree with the block sizes (except the last page, which may truncate the tail). */
    private static void checkGranules(List<OggPage> pages, Scan scan, long[] cum) throws AudioFormatException {
        for (int p = scan.lastHeaderPage + 1; p < pages.size(); p++) {
            int k = scan.lastEndingOnPage[p];
            long g = pages.get(p).granule();
            if (k < 0) {
                continue;
            }
            boolean last = p == pages.size() - 1;
            if (g >= 0 && (last ? g > cum[k] : g != cum[k])) {
                throw new AudioFormatException("Ogg granule positions do not match the Vorbis block sizes (page " + p + ")");
            }
        }
    }
}
