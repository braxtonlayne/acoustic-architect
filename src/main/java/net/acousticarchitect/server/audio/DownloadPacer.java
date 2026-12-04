package net.acousticarchitect.server.audio;

import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.UUID;
import net.acousticarchitect.storage.ChunkedTransferAssembler;

/**
 * Streams stored files to players at a fixed bytes-per-second budget, from a server tick handler. Each tick a
 * player earns {@code bytesPerSecond / 20} bytes of credit and a chunk is sent only when the credit covers it, so
 * a slow link or a low limit spreads a file over many ticks. Work per tick is bounded by per-player and global
 * chunk caps. Single-threaded (server thread).
 */
public final class DownloadPacer {
    /** Ticks per second the budget is divided over. */
    public static final int TICKS_PER_SECOND = 20;
    /** Most files queued for one player. */
    public static final int MAX_QUEUED_PER_PLAYER = 8;
    /** Hard cap on chunks sent to one player in one tick. */
    public static final int MAX_CHUNKS_PER_PLAYER_PER_TICK = 32;
    /** Hard cap on chunks sent to all players in one tick. */
    public static final int MAX_CHUNKS_PER_TICK = 256;

    /** Receives each chunk; returns false if the player is gone (their queue is dropped). */
    public interface Sink {
        boolean send(UUID player, String sha256, int index, int totalBytes, byte[] bytes);
    }

    private static final class Transfer {
        final String sha256;
        final byte[] data;
        final int chunkCount;
        int next;

        Transfer(String sha256, byte[] data) {
            this.sha256 = sha256;
            this.data = data;
            this.chunkCount = (int) (((long) data.length + ChunkedTransferAssembler.CHUNK_SIZE - 1)
                    / ChunkedTransferAssembler.CHUNK_SIZE);
        }
    }

    private static final class PlayerQueue {
        final ArrayDeque<Transfer> transfers = new ArrayDeque<>();
        /** Credit in byte-ticks (bytes times {@link #TICKS_PER_SECOND}), so integer math never loses a remainder. */
        long credit;
    }

    private final Object2ObjectLinkedOpenHashMap<UUID, PlayerQueue> queues = new Object2ObjectLinkedOpenHashMap<>();

    /**
     * Queues a file for a player.
     *
     * @return false if the player already has {@link #MAX_QUEUED_PER_PLAYER} files queued; true otherwise (also
     *         when the same file is already queued, which is not queued twice)
     */
    public boolean enqueue(UUID player, String sha256, byte[] data) {
        PlayerQueue queue = queues.get(player);
        if (queue == null) {
            queue = new PlayerQueue();
            queues.put(player, queue);
        }
        for (Transfer t : queue.transfers) {
            if (t.sha256.equals(sha256)) {
                return true;
            }
        }
        if (queue.transfers.size() >= MAX_QUEUED_PER_PLAYER) {
            return false;
        }
        queue.transfers.add(new Transfer(sha256, data));
        return true;
    }

    /** Number of files queued for the player. */
    public int queuedCount(UUID player) {
        PlayerQueue queue = queues.get(player);
        return queue == null ? 0 : queue.transfers.size();
    }

    /** True when nothing is queued for anyone (the tick handler can return immediately). */
    public boolean isIdle() {
        return queues.isEmpty();
    }

    public void remove(UUID player) {
        queues.remove(player);
    }

    /**
     * Advances every player's queue by one tick.
     *
     * @param bytesPerSecond per-player rate limit
     * @return the number of chunks sent
     */
    public int tick(int bytesPerSecond, Sink sink) {
        int sent = 0;
        Iterator<Object2ObjectLinkedOpenHashMap.Entry<UUID, PlayerQueue>> it = queues.object2ObjectEntrySet().fastIterator();
        long maxCredit = Math.max((long) bytesPerSecond, (long) ChunkedTransferAssembler.CHUNK_SIZE * TICKS_PER_SECOND);
        while (it.hasNext()) {
            Object2ObjectLinkedOpenHashMap.Entry<UUID, PlayerQueue> entry = it.next();
            PlayerQueue queue = entry.getValue();
            queue.credit = Math.min(maxCredit, queue.credit + bytesPerSecond);
            int forPlayer = 0;
            boolean gone = false;
            while (!queue.transfers.isEmpty() && forPlayer < MAX_CHUNKS_PER_PLAYER_PER_TICK
                    && sent < MAX_CHUNKS_PER_TICK) {
                Transfer t = queue.transfers.peekFirst();
                int offset = t.next * ChunkedTransferAssembler.CHUNK_SIZE;
                int len = Math.min(ChunkedTransferAssembler.CHUNK_SIZE, t.data.length - offset);
                long cost = (long) len * TICKS_PER_SECOND;
                if (queue.credit < cost) {
                    break;
                }
                byte[] piece = new byte[len];
                System.arraycopy(t.data, offset, piece, 0, len);
                if (!sink.send(entry.getKey(), t.sha256, t.next, t.data.length, piece)) {
                    gone = true;
                    break;
                }
                queue.credit -= cost;
                forPlayer++;
                sent++;
                t.next++;
                if (t.next >= t.chunkCount) {
                    queue.transfers.pollFirst();
                }
            }
            if (gone || queue.transfers.isEmpty()) {
                it.remove();
            }
        }
        return sent;
    }
}
