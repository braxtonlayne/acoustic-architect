package net.acousticarchitect.storage;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Reassembles a file sent as fixed-size chunks (uploads and downloads). Chunks may arrive in any order;
 * duplicates are ignored. Not thread-safe: callers hold one assembler per transfer on a single thread.
 */
public final class ChunkedTransferAssembler {
    /** Chunk size used by the upload/download protocol. */
    public static final int CHUNK_SIZE = 32 * 1024;

    /** Outcome of offering one chunk to the assembler. */
    public enum ChunkResult {
        /** Stored; more chunks are still missing. */
        ACCEPTED,
        /** This index was already received; the bytes were ignored. */
        DUPLICATE,
        /** The index is negative or past the last chunk. */
        OUT_OF_RANGE,
        /** The byte count does not match the chunk's expected length. */
        BAD_SIZE,
        /** Stored, and this chunk completed the file. */
        COMPLETE
    }

    /** Outcome of {@link #finish()}. */
    public sealed interface FinishResult permits FinishResult.Verified, FinishResult.HashMismatch {
        /** The assembled bytes match the expected SHA-256. */
        record Verified(byte[] data) implements FinishResult {
        }

        /** The assembled bytes hash to something else; the transfer must be discarded. */
        record HashMismatch(String actualSha256) implements FinishResult {
        }
    }

    private final String expectedSha256;
    private final int totalBytes;
    private final int chunkSize;
    private final int chunkCount;
    private final byte[] buffer;
    private final BitSet received;
    private int receivedCount;

    /**
     * Starts a transfer of {@code totalBytes} bytes split into {@code chunkSize} pieces.
     *
     * @throws IllegalArgumentException if the hash is not lowercase hex, the size is outside {@code 1..maxBytes}
     *                                  or the chunk size is below 1
     */
    public ChunkedTransferAssembler(String expectedSha256, int totalBytes, int chunkSize, int maxBytes) {
        if (!Sha256.isValidHex(expectedSha256)) {
            throw new IllegalArgumentException("expectedSha256 must be 64 lowercase hex characters");
        }
        if (totalBytes < 1) {
            throw new IllegalArgumentException("totalBytes must be at least 1");
        }
        if (totalBytes > maxBytes) {
            throw new IllegalArgumentException("totalBytes " + totalBytes + " exceeds maxBytes " + maxBytes);
        }
        if (chunkSize < 1) {
            throw new IllegalArgumentException("chunkSize must be at least 1");
        }
        this.expectedSha256 = expectedSha256;
        this.totalBytes = totalBytes;
        this.chunkSize = chunkSize;
        this.chunkCount = (int) (((long) totalBytes + chunkSize - 1) / chunkSize);
        this.buffer = new byte[totalBytes];
        this.received = new BitSet(chunkCount);
    }

    /**
     * Offers chunk {@code index}. The index is checked first, then the length, then duplicates.
     * A valid new chunk is copied into the buffer.
     */
    public ChunkResult accept(int index, byte[] data) {
        if (index < 0 || index >= chunkCount) {
            return ChunkResult.OUT_OF_RANGE;
        }
        long offset = (long) index * chunkSize;
        long expectedLength = Math.min((long) chunkSize, totalBytes - offset);
        if (data == null || data.length != expectedLength) {
            return ChunkResult.BAD_SIZE;
        }
        if (received.get(index)) {
            return ChunkResult.DUPLICATE;
        }
        System.arraycopy(data, 0, buffer, (int) offset, data.length);
        received.set(index);
        receivedCount++;
        return receivedCount == chunkCount ? ChunkResult.COMPLETE : ChunkResult.ACCEPTED;
    }

    /** Number of chunks the file is split into. */
    public int chunkCount() {
        return chunkCount;
    }

    /** Number of distinct chunks received so far. */
    public int receivedCount() {
        return receivedCount;
    }

    /** True once every chunk has been received. */
    public boolean isComplete() {
        return receivedCount == chunkCount;
    }

    /** Lowest chunk index not yet received, or -1 when complete. */
    public int nextMissing() {
        int next = received.nextClearBit(0);
        return next < chunkCount ? next : -1;
    }

    /**
     * Hashes the assembled file and compares it with the expected SHA-256.
     *
     * @throws IllegalStateException if some chunks are still missing
     */
    public FinishResult finish() {
        if (!isComplete()) {
            throw new IllegalStateException("transfer is incomplete: " + receivedCount + "/" + chunkCount + " chunks");
        }
        String actual = Sha256.hex(buffer);
        if (!actual.equals(expectedSha256)) {
            return new FinishResult.HashMismatch(actual);
        }
        return new FinishResult.Verified(Arrays.copyOf(buffer, totalBytes));
    }

    /**
     * Splits {@code data} into {@code chunkSize} pieces; the last piece holds the remainder.
     * Returns zero pieces for empty input.
     */
    public static byte[][] split(byte[] data, int chunkSize) {
        if (data == null) {
            throw new IllegalArgumentException("data is required");
        }
        if (chunkSize < 1) {
            throw new IllegalArgumentException("chunkSize must be at least 1");
        }
        int count = (int) (((long) data.length + chunkSize - 1) / chunkSize);
        byte[][] chunks = new byte[count][];
        for (int i = 0; i < count; i++) {
            int start = i * chunkSize;
            int end = (int) Math.min(data.length, (long) start + chunkSize);
            chunks[i] = Arrays.copyOfRange(data, start, end);
        }
        return chunks;
    }
}
