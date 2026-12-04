package net.acousticarchitect.storage;

import net.acousticarchitect.storage.ChunkedTransferAssembler.ChunkResult;
import net.acousticarchitect.storage.ChunkedTransferAssembler.FinishResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkedTransferAssemblerTest {
    private static final int CHUNK = ChunkedTransferAssembler.CHUNK_SIZE;
    private static final int MAX = 10 * 1024 * 1024;

    private static byte[] randomBytes(int n, long seed) {
        byte[] out = new byte[n];
        new Random(seed).nextBytes(out);
        return out;
    }

    private static ChunkedTransferAssembler assemblerFor(byte[] data, int chunkSize) {
        return new ChunkedTransferAssembler(Sha256.hex(data), data.length, chunkSize, MAX);
    }

    private static void assertCompletesWith(byte[] data, int chunkSize, List<Integer> order) {
        byte[][] chunks = ChunkedTransferAssembler.split(data, chunkSize);
        ChunkedTransferAssembler asm = assemblerFor(data, chunkSize);
        for (int i = 0; i < order.size(); i++) {
            ChunkResult r = asm.accept(order.get(i), chunks[order.get(i)]);
            boolean last = i == order.size() - 1;
            assertEquals(last ? ChunkResult.COMPLETE : ChunkResult.ACCEPTED, r);
        }
        assertTrue(asm.isComplete());
        assertEquals(-1, asm.nextMissing());
        FinishResult result = asm.finish();
        assertInstanceOf(FinishResult.Verified.class, result);
        assertArrayEquals(data, ((FinishResult.Verified) result).data());
    }

    private static List<Integer> range(int n) {
        List<Integer> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(i);
        }
        return list;
    }

    @Test
    void inOrderAssembly() {
        byte[] data = randomBytes(100_000, 1);
        assertCompletesWith(data, CHUNK, range(ChunkedTransferAssembler.split(data, CHUNK).length));
    }

    @Test
    void reverseOrderAssembly() {
        byte[] data = randomBytes(100_000, 2);
        List<Integer> order = range(ChunkedTransferAssembler.split(data, CHUNK).length);
        Collections.reverse(order);
        assertCompletesWith(data, CHUNK, order);
    }

    @Test
    void shuffledAssembly() {
        byte[] data = randomBytes(300_000, 3);
        List<Integer> order = range(ChunkedTransferAssembler.split(data, CHUNK).length);
        Collections.shuffle(order, new Random(42));
        assertCompletesWith(data, CHUNK, order);
    }

    @Test
    void duplicateChunkIsIgnored() {
        byte[] data = randomBytes(70_000, 4);
        byte[][] chunks = ChunkedTransferAssembler.split(data, CHUNK);
        ChunkedTransferAssembler asm = assemblerFor(data, CHUNK);
        assertEquals(ChunkResult.ACCEPTED, asm.accept(0, chunks[0]));
        assertEquals(ChunkResult.DUPLICATE, asm.accept(0, chunks[0]));
        assertEquals(1, asm.receivedCount());
        assertEquals(1, asm.nextMissing());
    }

    @Test
    void outOfRangeIndexIsRejected() {
        byte[] data = randomBytes(70_000, 5);
        byte[][] chunks = ChunkedTransferAssembler.split(data, CHUNK);
        ChunkedTransferAssembler asm = assemblerFor(data, CHUNK);
        assertEquals(ChunkResult.OUT_OF_RANGE, asm.accept(-1, chunks[0]));
        assertEquals(ChunkResult.OUT_OF_RANGE, asm.accept(chunks.length, chunks[0]));
        assertEquals(0, asm.receivedCount());
    }

    @Test
    void wrongChunkSizeIsRejected() {
        byte[] data = randomBytes(70_000, 6);
        byte[][] chunks = ChunkedTransferAssembler.split(data, CHUNK);
        ChunkedTransferAssembler asm = assemblerFor(data, CHUNK);
        assertEquals(ChunkResult.BAD_SIZE, asm.accept(0, new byte[CHUNK - 1]));
        assertEquals(ChunkResult.BAD_SIZE, asm.accept(0, null));
        assertEquals(ChunkResult.BAD_SIZE, asm.accept(1, new byte[CHUNK + 1]));
        assertEquals(0, asm.receivedCount());
    }

    @Test
    void lastChunkMustBeTheRemainder() {
        byte[] data = randomBytes(CHUNK + 100, 7);
        ChunkedTransferAssembler asm = assemblerFor(data, CHUNK);
        assertEquals(2, asm.chunkCount());
        assertEquals(ChunkResult.BAD_SIZE, asm.accept(1, new byte[CHUNK]));
        assertEquals(ChunkResult.ACCEPTED, asm.accept(0, new byte[CHUNK]));
        assertEquals(ChunkResult.COMPLETE, asm.accept(1, new byte[100]));
    }

    @Test
    void singleChunkFile() {
        byte[] data = randomBytes(1234, 8);
        ChunkedTransferAssembler asm = assemblerFor(data, CHUNK);
        assertEquals(1, asm.chunkCount());
        assertEquals(ChunkResult.COMPLETE, asm.accept(0, data));
        assertArrayEquals(data, ((FinishResult.Verified) asm.finish()).data());
    }

    @Test
    void exactMultipleOfChunkSize() {
        byte[] data = randomBytes(2 * CHUNK, 9);
        ChunkedTransferAssembler asm = assemblerFor(data, CHUNK);
        assertEquals(2, asm.chunkCount());
        assertCompletesWith(data, CHUNK, List.of(1, 0));
    }

    @Test
    void finishBeforeCompleteIsRejected() {
        byte[] data = randomBytes(CHUNK * 2, 10);
        ChunkedTransferAssembler asm = assemblerFor(data, CHUNK);
        asm.accept(0, new byte[CHUNK]);
        assertFalse(asm.isComplete());
        assertThrows(IllegalStateException.class, asm::finish);
    }

    @Test
    void corruptedByteGivesHashMismatch() {
        byte[] data = randomBytes(100_000, 11);
        byte[][] chunks = ChunkedTransferAssembler.split(data, CHUNK);
        chunks[1][5] ^= 0x40;
        ChunkedTransferAssembler asm = assemblerFor(data, CHUNK);
        for (int i = 0; i < chunks.length; i++) {
            asm.accept(i, chunks[i]);
        }
        FinishResult result = asm.finish();
        assertInstanceOf(FinishResult.HashMismatch.class, result);
        assertEquals(Sha256.hex(assembled(chunks)), ((FinishResult.HashMismatch) result).actualSha256());
    }

    @Test
    void wrongExpectedHashGivesHashMismatch() {
        byte[] data = randomBytes(5000, 12);
        ChunkedTransferAssembler asm = new ChunkedTransferAssembler(Sha256.hex(new byte[]{1}), data.length, CHUNK, MAX);
        assertEquals(ChunkResult.COMPLETE, asm.accept(0, data));
        assertInstanceOf(FinishResult.HashMismatch.class, asm.finish());
    }

    @Test
    void constructorRejectsBadInput() {
        String sha = Sha256.hex(new byte[]{1});
        assertThrows(IllegalArgumentException.class, () -> new ChunkedTransferAssembler("nothex", 10, CHUNK, MAX));
        assertThrows(IllegalArgumentException.class, () -> new ChunkedTransferAssembler(sha, 0, CHUNK, MAX));
        assertThrows(IllegalArgumentException.class, () -> new ChunkedTransferAssembler(sha, MAX + 1, CHUNK, MAX));
        assertThrows(IllegalArgumentException.class, () -> new ChunkedTransferAssembler(sha, 10, 0, MAX));
    }

    @Test
    void splitProducesRemainderLast() {
        byte[][] parts = ChunkedTransferAssembler.split(new byte[CHUNK * 2 + 7], CHUNK);
        assertEquals(3, parts.length);
        assertEquals(7, parts[2].length);
        assertEquals(CHUNK, parts[0].length);
    }

    private static byte[] assembled(byte[][] chunks) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (byte[] c : chunks) {
            out.writeBytes(c);
        }
        return out.toByteArray();
    }
}
