package net.acousticarchitect.audio;

/**
 * What the Ogg slicer needs from the Vorbis identification and setup headers: channel count, the two block sizes
 * and, per mode, which block size an audio packet uses. Obtained by walking the whole setup header (codebooks, floors,
 * residues, mappings, modes), so the result is validated by the framing bit and the packet length.
 */
final class VorbisLayout {
    final int channels;
    final int sampleRate;
    final int blocksizeShort;
    final int blocksizeLong;
    private final boolean[] modeLong;
    private final int modeBits;

    private VorbisLayout(int channels, int sampleRate, int bs0, int bs1, boolean[] modeLong) {
        this.channels = channels;
        this.sampleRate = sampleRate;
        this.blocksizeShort = bs0;
        this.blocksizeLong = bs1;
        this.modeLong = modeLong;
        this.modeBits = ilog(modeLong.length - 1);
    }

    /** Block size (window length) of an audio packet, from the mode number in its first byte. */
    int blocksizeOf(int firstByte) throws AudioFormatException {
        if ((firstByte & 1) != 0) {
            throw new AudioFormatException("Ogg Vorbis stream contains a non-audio packet where audio was expected");
        }
        int mode = (firstByte >> 1) & ((1 << modeBits) - 1);
        if (mode >= modeLong.length) {
            throw new AudioFormatException("Ogg Vorbis audio packet uses undefined mode " + mode);
        }
        return modeLong[mode] ? blocksizeLong : blocksizeShort;
    }

    static VorbisLayout parse(byte[] id, byte[] setup) throws AudioFormatException {
        if (id == null || id.length < 30 || id[0] != 1 || !isVorbis(id)) {
            throw new AudioFormatException("Not an Ogg Vorbis stream (bad identification header)");
        }
        int channels = id[11] & 0xFF;
        int rate = OggPage.le32(id, 12);
        int bs = id[28] & 0xFF;
        int bs0 = 1 << (bs & 15);
        int bs1 = 1 << (bs >> 4);
        if (channels < 1 || bs0 > bs1 || bs0 < 64 || bs1 > 8192) {
            throw new AudioFormatException("Ogg Vorbis identification header is invalid");
        }
        if (setup == null || setup.length < 8 || setup[0] != 5 || !isVorbis(setup)) {
            throw new AudioFormatException("Ogg Vorbis setup header is missing");
        }
        Bits r = new Bits(setup, 56);
        int books = r.read(8) + 1;
        for (int i = 0; i < books; i++) {
            skipCodebook(r);
        }
        int times = r.read(6) + 1;
        for (int i = 0; i < times; i++) {
            if (r.read(16) != 0) {
                throw new AudioFormatException("Ogg Vorbis setup header has a bad time-domain transform");
            }
        }
        int floors = r.read(6) + 1;
        for (int i = 0; i < floors; i++) {
            skipFloor(r);
        }
        int residues = r.read(6) + 1;
        for (int i = 0; i < residues; i++) {
            skipResidue(r);
        }
        int mappings = r.read(6) + 1;
        for (int i = 0; i < mappings; i++) {
            skipMapping(r, channels);
        }
        int modeCount = r.read(6) + 1;
        boolean[] modeLong = new boolean[modeCount];
        for (int i = 0; i < modeCount; i++) {
            modeLong[i] = r.read(1) == 1;
            r.read(16);
            r.read(16);
            r.read(8);
        }
        if (r.read(1) != 1) {
            throw new AudioFormatException("Ogg Vorbis setup header lacks its framing bit");
        }
        return new VorbisLayout(channels, rate, bs0, bs1, modeLong);
    }

    private static boolean isVorbis(byte[] p) {
        return p[1] == 'v' && p[2] == 'o' && p[3] == 'r' && p[4] == 'b' && p[5] == 'i' && p[6] == 's';
    }

    private static void skipCodebook(Bits r) throws AudioFormatException {
        if (r.read(24) != 0x564342) {
            throw new AudioFormatException("Ogg Vorbis setup header has a bad codebook");
        }
        int dim = r.read(16);
        int entries = r.read(24);
        if (dim == 0) {
            throw new AudioFormatException("Ogg Vorbis codebook has zero dimensions");
        }
        if (r.read(1) == 0) {
            boolean sparse = r.read(1) == 1;
            for (int i = 0; i < entries; i++) {
                if (sparse) {
                    if (r.read(1) == 1) {
                        r.read(5);
                    }
                } else {
                    r.read(5);
                }
            }
        } else {
            r.read(5);
            int entry = 0;
            while (entry < entries) {
                entry += r.read(ilog(entries - entry));
            }
        }
        int lookup = r.read(4);
        if (lookup > 2) {
            throw new AudioFormatException("Ogg Vorbis codebook has an unknown lookup type");
        }
        if (lookup != 0) {
            r.read(32);
            r.read(32);
            int bits = r.read(4) + 1;
            r.read(1);
            long values = lookup == 1 ? lookup1Values(entries, dim) : (long) entries * dim;
            r.skip(values * bits);
        }
    }

    private static long lookup1Values(int entries, int dim) {
        long r = (long) Math.floor(Math.pow(entries, 1.0 / dim));
        while (power(r + 1, dim) <= entries) {
            r++;
        }
        while (r > 0 && power(r, dim) > entries) {
            r--;
        }
        return r;
    }

    private static long power(long base, int exp) {
        long v = 1;
        for (int i = 0; i < exp; i++) {
            v *= base;
            if (v > Integer.MAX_VALUE) {
                return Long.MAX_VALUE;
            }
        }
        return v;
    }

    private static void skipFloor(Bits r) throws AudioFormatException {
        int type = r.read(16);
        if (type == 0) {
            r.read(8);
            r.read(16);
            r.read(16);
            r.read(6);
            r.read(8);
            int books = r.read(4) + 1;
            r.skip(books * 8L);
        } else if (type == 1) {
            int partitions = r.read(5);
            int[] classOf = new int[partitions];
            int maxClass = -1;
            for (int i = 0; i < partitions; i++) {
                classOf[i] = r.read(4);
                maxClass = Math.max(maxClass, classOf[i]);
            }
            int[] dims = new int[maxClass + 1];
            for (int c = 0; c <= maxClass; c++) {
                dims[c] = r.read(3) + 1;
                int sub = r.read(2);
                if (sub != 0) {
                    r.read(8);
                }
                r.skip(8L << sub);
            }
            r.read(2);
            int rangeBits = r.read(4);
            for (int i = 0; i < partitions; i++) {
                r.skip((long) dims[classOf[i]] * rangeBits);
            }
        } else {
            throw new AudioFormatException("Ogg Vorbis setup header has an unknown floor type " + type);
        }
    }

    private static void skipResidue(Bits r) throws AudioFormatException {
        if (r.read(16) > 2) {
            throw new AudioFormatException("Ogg Vorbis setup header has an unknown residue type");
        }
        r.read(24);
        r.read(24);
        r.read(24);
        int classes = r.read(6) + 1;
        r.read(8);
        int books = 0;
        for (int i = 0; i < classes; i++) {
            int cascade = r.read(3);
            if (r.read(1) == 1) {
                cascade |= r.read(5) << 3;
            }
            books += Integer.bitCount(cascade);
        }
        r.skip(books * 8L);
    }

    private static void skipMapping(Bits r, int channels) throws AudioFormatException {
        if (r.read(16) != 0) {
            throw new AudioFormatException("Ogg Vorbis setup header has an unknown mapping type");
        }
        int submaps = r.read(1) == 1 ? r.read(4) + 1 : 1;
        if (r.read(1) == 1) {
            int steps = r.read(8) + 1;
            int bits = ilog(channels - 1);
            r.skip(steps * 2L * bits);
        }
        if (r.read(2) != 0) {
            throw new AudioFormatException("Ogg Vorbis setup header has a bad mapping");
        }
        if (submaps > 1) {
            r.skip(4L * channels);
        }
        r.skip(submaps * 24L);
    }

    static int ilog(int x) {
        return 32 - Integer.numberOfLeadingZeros(x);
    }

    /** LSB-first bit reader over a packet. */
    private static final class Bits {
        private final byte[] d;
        private long pos;

        Bits(byte[] d, long startBit) {
            this.d = d;
            this.pos = startBit;
        }

        int read(int n) throws AudioFormatException {
            if (pos + n > (long) d.length * 8) {
                throw new AudioFormatException("Ogg Vorbis setup header is truncated or malformed");
            }
            long v = 0;
            for (int i = 0; i < n; i++, pos++) {
                v |= (long) ((d[(int) (pos >> 3)] >> (pos & 7)) & 1) << i;
            }
            return (int) v;
        }

        void skip(long n) throws AudioFormatException {
            if (n < 0 || pos + n > (long) d.length * 8) {
                throw new AudioFormatException("Ogg Vorbis setup header is truncated or malformed");
            }
            pos += n;
        }
    }
}
