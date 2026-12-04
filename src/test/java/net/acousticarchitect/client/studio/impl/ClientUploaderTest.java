package net.acousticarchitect.client.studio.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.UploadStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClientUploaderTest {
    private static final int CHUNK = AANetwork.UPLOAD_CHUNK_BYTES;
    private static final String SHA_A = "a".repeat(64);
    private static final String SHA_B = "b".repeat(64);

    private final List<String> sent = new ArrayList<>();
    private final List<Integer> chunkSizes = new ArrayList<>();
    private final AtomicLong clock = new AtomicLong(1_000);
    private ClientUploader uploader;

    private static final class Recorder implements ClientUploader.Callbacks {
        final List<Float> progress = new ArrayList<>();
        int done;
        String failure;

        @Override
        public void progress(float fraction) {
            progress.add(fraction);
        }

        @Override
        public void done() {
            done++;
        }

        @Override
        public void failed(String reasonKey) {
            failure = reasonKey;
        }
    }

    @BeforeEach
    void setUp() {
        uploader = new ClientUploader(new ClientUploader.Transport() {
            @Override
            public void sendInit(String sha256, int byteSize, AudioFormat format, String displayName) {
                sent.add("init " + sha256.charAt(0) + " " + byteSize + " " + format + " " + displayName);
            }

            @Override
            public void sendChunk(String sha256, int index, byte[] bytes) {
                sent.add("chunk " + sha256.charAt(0) + " " + index);
                chunkSizes.add(bytes.length);
            }
        }, clock::get);
    }

    private static byte[] data(int length) {
        byte[] d = new byte[length];
        for (int i = 0; i < length; i++) {
            d[i] = (byte) (i * 31);
        }
        return d;
    }

    private static UploadStatus status(String sha, UploadStatus.Status s, int next) {
        return new UploadStatus(sha, s, s == UploadStatus.Status.REJECTED ? "error.acoustic_architect.upload_quota" : "", next);
    }

    private void tick(int times) {
        for (int i = 0; i < times; i++) {
            uploader.tick();
        }
    }

    @Test
    void needChunksFromZeroSendsAllChunksInOrderWithExactSizes() {
        Recorder r = new Recorder();
        int length = CHUNK * 3 + 500;
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(length), AudioFormat.OGG, "song", r));
        assertEquals(List.of("init a " + length + " OGG song"), sent);
        tick(3); // nothing goes out before the server accepted the init
        assertEquals(1, sent.size());

        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 0));
        uploader.tick();
        assertEquals(List.of("init a " + length + " OGG song", "chunk a 0", "chunk a 1"), sent); // a bounded number per tick
        uploader.tick();
        assertEquals("chunk a 3", sent.get(sent.size() - 1));
        assertEquals(List.of(CHUNK, CHUNK, CHUNK, 500), chunkSizes);

        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 2));
        assertEquals(0.5f, r.progress.get(r.progress.size() - 1));
        assertEquals(0, r.done);
        uploader.onStatus(status(SHA_A, UploadStatus.Status.COMPLETE, 0));
        assertEquals(1, r.done);
        assertEquals(1f, r.progress.get(r.progress.size() - 1));
        assertTrue(uploader.isIdle());
    }

    @Test
    void exactMultipleOfTheChunkSizeHasNoShortChunk() {
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(CHUNK * 2), AudioFormat.WAV, "w", new Recorder()));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 0));
        tick(3);
        assertEquals(List.of(CHUNK, CHUNK), chunkSizes);
    }

    @Test
    void chunksCarryTheRightBytes() {
        byte[] d = data(CHUNK + 10);
        List<byte[]> payloads = new ArrayList<>();
        ClientUploader u = new ClientUploader(new ClientUploader.Transport() {
            @Override
            public void sendInit(String sha256, int byteSize, AudioFormat format, String displayName) {
            }

            @Override
            public void sendChunk(String sha256, int index, byte[] bytes) {
                payloads.add(bytes);
            }
        }, clock::get);
        u.enqueue(new ClientUploader.Job(SHA_A, d, AudioFormat.OGG, "x", new Recorder()));
        u.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 0));
        u.tick();
        assertEquals(2, payloads.size());
        assertEquals(d[CHUNK], payloads.get(1)[0]);
        assertEquals(d[CHUNK + 9], payloads.get(1)[9]);
        assertEquals(d[0], payloads.get(0)[0]);
    }

    @Test
    void resumesAtTheServersNextChunk() {
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(CHUNK * 6), AudioFormat.OGG, "r", new Recorder()));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 3)); // e.g. resuming an earlier session
        uploader.tick();
        assertEquals(List.of("chunk a 3", "chunk a 4"), sent.subList(1, 3));
    }

    @Test
    void retryLaterBacksOffAndResendsTheRefusedChunk() {
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(CHUNK * 6), AudioFormat.OGG, "r", new Recorder()));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 0));
        uploader.tick(); // chunks 0, 1
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 1));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.RETRY_LATER, 1)); // chunk 1 was refused
        int before = sent.size();
        tick(5); // still backing off
        assertEquals(before, sent.size());
        clock.addAndGet(ClientUploader.RETRY_BASE_MILLIS);
        uploader.tick();
        assertEquals(List.of("chunk a 1", "chunk a 2"), sent.subList(before, sent.size()));

        // a second refusal waits twice as long
        uploader.onStatus(status(SHA_A, UploadStatus.Status.RETRY_LATER, 2));
        before = sent.size();
        clock.addAndGet(ClientUploader.RETRY_BASE_MILLIS);
        tick(2);
        assertEquals(before, sent.size());
        clock.addAndGet(ClientUploader.RETRY_BASE_MILLIS);
        uploader.tick();
        assertEquals("chunk a 2", sent.get(before));
    }

    @Test
    void staleRetryForAnAcknowledgedChunkIsIgnored() {
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(CHUNK * 6), AudioFormat.OGG, "r", new Recorder()));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 0));
        uploader.tick();
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 2));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.RETRY_LATER, 0));
        int before = sent.size();
        uploader.tick();
        assertEquals("chunk a 2", sent.get(before));
    }

    @Test
    void windowLimitsUnacknowledgedChunks() {
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(CHUNK * 40), AudioFormat.OGG, "r", new Recorder()));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 0));
        tick(50);
        assertEquals(ClientUploader.WINDOW, chunkSizes.size());
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 4));
        tick(50);
        assertEquals(ClientUploader.WINDOW + 4, chunkSizes.size());
    }

    @Test
    void alreadyExistsShortCircuits() {
        Recorder r = new Recorder();
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(CHUNK * 3), AudioFormat.OGG, "dup", r));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.ALREADY_EXISTS, 0));
        tick(3);
        assertEquals(1, r.done);
        assertEquals(1, sent.size()); // only the init
        assertTrue(chunkSizes.isEmpty());
        assertTrue(uploader.isIdle());
    }

    @Test
    void rejectedFailsWithTheServersKey() {
        Recorder r = new Recorder();
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(100), AudioFormat.OGG, "no", r));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.REJECTED, 0));
        assertEquals("error.acoustic_architect.upload_quota", r.failure);
        assertEquals(0, r.done);
        assertTrue(uploader.isIdle());
    }

    @Test
    void silenceFromTheServerTimesOut() {
        Recorder r = new Recorder();
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(100), AudioFormat.OGG, "slow", r));
        clock.addAndGet(ClientUploader.TIMEOUT_MILLIS);
        uploader.tick();
        assertEquals(null, r.failure);
        clock.addAndGet(1);
        uploader.tick();
        assertEquals(ClientUploader.TIMEOUT_KEY, r.failure);
        assertTrue(uploader.isIdle());
    }

    @Test
    void statusesKeepAJobAlive() {
        Recorder r = new Recorder();
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(CHUNK * 3), AudioFormat.OGG, "alive", r));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 0));
        for (int i = 1; i <= 3; i++) {
            clock.addAndGet(ClientUploader.TIMEOUT_MILLIS - 1000);
            uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, i - 1));
            uploader.tick();
        }
        assertEquals(null, r.failure);
    }

    @Test
    void secondFileWaitsForTheFirstAndStartsRightAfter() {
        Recorder first = new Recorder();
        Recorder second = new Recorder();
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(CHUNK + 1), AudioFormat.OGG, "one", first));
        uploader.enqueue(new ClientUploader.Job(SHA_B, data(10), AudioFormat.WAV, "two", second));
        assertEquals(1, uploader.queued());
        assertEquals(1, sent.size()); // only A's init

        uploader.onStatus(status(SHA_B, UploadStatus.Status.NEED_CHUNKS, 0)); // not the active file: ignored
        tick(3);
        assertEquals(1, sent.size());

        uploader.onStatus(status(SHA_A, UploadStatus.Status.NEED_CHUNKS, 0));
        uploader.tick();
        uploader.onStatus(status(SHA_A, UploadStatus.Status.COMPLETE, 0));
        assertEquals(1, first.done);
        assertEquals("init b 10 WAV two", sent.get(sent.size() - 1));
        assertEquals(0, uploader.queued());
        assertFalse(uploader.isIdle());

        uploader.onStatus(status(SHA_B, UploadStatus.Status.NEED_CHUNKS, 0));
        uploader.tick();
        assertEquals("chunk b 0", sent.get(sent.size() - 1));
        assertEquals(10, chunkSizes.get(chunkSizes.size() - 1));
        uploader.onStatus(status(SHA_B, UploadStatus.Status.COMPLETE, 0));
        assertEquals(1, second.done);
        assertTrue(uploader.isIdle());
    }

    @Test
    void aFailedFirstFileStillStartsTheSecond() {
        Recorder first = new Recorder();
        uploader.enqueue(new ClientUploader.Job(SHA_A, data(10), AudioFormat.OGG, "one", first));
        uploader.enqueue(new ClientUploader.Job(SHA_B, data(10), AudioFormat.OGG, "two", new Recorder()));
        uploader.onStatus(status(SHA_A, UploadStatus.Status.REJECTED, 0));
        assertEquals("error.acoustic_architect.upload_quota", first.failure);
        assertEquals("init b 10 OGG two", sent.get(sent.size() - 1));
    }
}
