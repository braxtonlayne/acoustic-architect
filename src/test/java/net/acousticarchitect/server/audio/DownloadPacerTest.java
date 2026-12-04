package net.acousticarchitect.server.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.storage.ChunkedTransferAssembler;
import org.junit.jupiter.api.Test;

class DownloadPacerTest {
    private static final int CHUNK = ChunkedTransferAssembler.CHUNK_SIZE;
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);
    private static final String SHA = "ab".repeat(32);

    private record Sent(UUID player, int index, int total, int length) {
    }

    private static DownloadPacer.Sink collect(List<Sent> out) {
        return (player, sha, index, total, bytes) -> {
            out.add(new Sent(player, index, total, bytes.length));
            return true;
        };
    }

    @Test
    void budgetSpreadsAFileOverTicks() {
        DownloadPacer pacer = new DownloadPacer();
        int total = CHUNK * 10;
        assertTrue(pacer.enqueue(A, SHA, new byte[total]));
        List<Sent> sent = new ArrayList<>();
        // One chunk worth of bytes per second: one chunk needs 20 ticks of credit.
        int ticks = 0;
        int totalSent = 0;
        while (!pacer.isIdle() && ticks < 10_000) {
            totalSent += pacer.tick(CHUNK, collect(sent));
            ticks++;
        }
        assertEquals(10, totalSent);
        // Ten chunks at one chunk per 20 ticks cannot finish in much under 180 ticks.
        assertTrue(ticks >= 180, "finished too fast: " + ticks);
        for (int i = 0; i < sent.size(); i++) {
            assertEquals(i, sent.get(i).index());
            assertEquals(total, sent.get(i).total());
        }
    }

    @Test
    void generousBudgetIsBoundedByPerPlayerCap() {
        DownloadPacer pacer = new DownloadPacer();
        pacer.enqueue(A, SHA, new byte[CHUNK * 100]);
        List<Sent> sent = new ArrayList<>();
        int first = pacer.tick(Integer.MAX_VALUE / 64, collect(sent));
        assertTrue(first <= DownloadPacer.MAX_CHUNKS_PER_PLAYER_PER_TICK, "sent " + first);
        assertTrue(first > 0);
    }

    @Test
    void lastChunkIsShort() {
        DownloadPacer pacer = new DownloadPacer();
        pacer.enqueue(A, SHA, new byte[CHUNK + 5]);
        List<Sent> sent = new ArrayList<>();
        pacer.tick(Integer.MAX_VALUE / 64, collect(sent));
        assertEquals(2, sent.size());
        assertEquals(CHUNK, sent.get(0).length());
        assertEquals(5, sent.get(1).length());
        assertTrue(pacer.isIdle());
    }

    @Test
    void queueIsBoundedAndDuplicatesAreNotQueuedTwice() {
        DownloadPacer pacer = new DownloadPacer();
        assertTrue(pacer.enqueue(A, SHA, new byte[10]));
        assertTrue(pacer.enqueue(A, SHA, new byte[10]));
        assertEquals(1, pacer.queuedCount(A));
        for (int i = 1; i < DownloadPacer.MAX_QUEUED_PER_PLAYER; i++) {
            assertTrue(pacer.enqueue(A, String.format("%064x", i), new byte[10]));
        }
        assertFalse(pacer.enqueue(A, "ff".repeat(32), new byte[10]));
        assertEquals(DownloadPacer.MAX_QUEUED_PER_PLAYER, pacer.queuedCount(A));
    }

    @Test
    void goneReceiverDropsItsQueue() {
        DownloadPacer pacer = new DownloadPacer();
        pacer.enqueue(A, SHA, new byte[CHUNK * 3]);
        pacer.tick(Integer.MAX_VALUE / 64, (p, s, i, t, b) -> false);
        assertTrue(pacer.isIdle());
    }

    @Test
    void playersAreIndependent() {
        DownloadPacer pacer = new DownloadPacer();
        pacer.enqueue(A, SHA, new byte[CHUNK]);
        pacer.enqueue(B, SHA, new byte[CHUNK]);
        List<Sent> sent = new ArrayList<>();
        pacer.tick(Integer.MAX_VALUE / 64, collect(sent));
        assertEquals(2, sent.size());
        pacer.remove(A);
        assertEquals(0, pacer.queuedCount(A));
    }
}
