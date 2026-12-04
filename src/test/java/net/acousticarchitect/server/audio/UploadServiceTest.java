package net.acousticarchitect.server.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.UploadStatus;
import net.acousticarchitect.network.s2c.UploadStatus.Status;
import net.acousticarchitect.storage.AudioFileStore;
import net.acousticarchitect.storage.QuotaLedger;
import net.acousticarchitect.storage.Sha256;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The upload state machine with a fake clock, inline executors and a collecting host. */
class UploadServiceTest {
    private static final long SECOND = 1_000_000_000L;
    private static final int CHUNK = AANetwork.UPLOAD_CHUNK_BYTES;

    private static final class Host implements UploadService.Host {
        final List<UploadStatus> replies = new ArrayList<>();
        int persists;
        int usageChanges;

        @Override
        public void reply(UUID player, UploadStatus status) {
            replies.add(status);
        }

        @Override
        public void persist() {
            persists++;
        }

        @Override
        public void usageChanged(UUID player) {
            usageChanges++;
        }

        UploadStatus last() {
            return replies.get(replies.size() - 1);
        }
    }

    @TempDir
    Path dir;

    private long now;
    private final Executor inline = Runnable::run;
    private final Host host = new Host();
    private AudioFileStore store;
    private QuotaLedger ledger;
    private LibraryIndex library;
    private UploadService.Limits limits;
    private UploadService service;
    private final UploadService.Actor alex = new UploadService.Actor(new UUID(0, 1), "Alex", 0);
    private byte[] wav;
    private String sha;

    @BeforeEach
    void setUp() throws IOException {
        store = new AudioFileStore(dir.resolve("audio"));
        ledger = new QuotaLedger();
        library = new LibraryIndex();
        limits = new UploadService.Limits(true, 0, 8_388_608, 52_428_800L, 1_000_000);
        service = new UploadService(store, ledger, library, () -> limits, () -> now, inline, inline, host);
        wav = load("tone_stereo_44k.wav");
        sha = Sha256.hex(wav);
    }

    private static byte[] load(String name) throws IOException {
        try (InputStream in = UploadServiceTest.class.getResourceAsStream("/fixtures/" + name)) {
            assertNotNull(in, name);
            return in.readAllBytes();
        }
    }

    private int chunkCount() {
        return (wav.length + CHUNK - 1) / CHUNK;
    }

    private byte[] piece(int i) {
        return Arrays.copyOfRange(wav, i * CHUNK, Math.min(wav.length, (i + 1) * CHUNK));
    }

    private void uploadAll() {
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        for (int i = 0; i < chunkCount(); i++) {
            service.chunk(alex, sha, i, piece(i));
        }
    }

    @Test
    void happyPathCompletesAndChargesQuota() {
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        assertEquals(Status.NEED_CHUNKS, host.last().status());
        assertEquals(0, host.last().nextChunk());
        for (int i = 0; i < chunkCount(); i++) {
            service.chunk(alex, sha, i, piece(i));
        }
        assertEquals(Status.COMPLETE, host.last().status());
        assertTrue(store.exists(sha));
        assertEquals(wav.length, ledger.usage(alex.id()));
        assertNotNull(library.get(sha));
        assertEquals("Tone", library.get(sha).displayName());
        assertEquals(alex.id(), library.get(sha).ownerUuid());
        assertTrue(host.persists > 0);
        assertTrue(host.usageChanges > 0);
        assertFalse(service.hasSessions());
    }

    @Test
    void disabledUploadsAreRejected() {
        limits = new UploadService.Limits(false, 0, 8_388_608, 52_428_800L, 1_000_000);
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        assertEquals(Status.REJECTED, host.last().status());
        assertEquals("error.acoustic_architect.upload_disabled", host.last().reasonKey());
        assertFalse(service.hasSessions());
    }

    @Test
    void permissionLevelIsEnforced() {
        limits = new UploadService.Limits(true, 2, 8_388_608, 52_428_800L, 1_000_000);
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        assertEquals("error.acoustic_architect.upload_no_permission", host.last().reasonKey());
        service.init(new UploadService.Actor(alex.id(), "Alex", 2), sha, wav.length, AudioFormat.WAV, "Tone");
        assertEquals(Status.NEED_CHUNKS, host.last().status());
    }

    @Test
    void badHeadersAreRejected() {
        service.init(alex, "nothex", 10, AudioFormat.WAV, "x");
        assertEquals("error.acoustic_architect.upload_bad_hash", host.last().reasonKey());
        service.init(alex, sha, 0, AudioFormat.WAV, "x");
        assertEquals("error.acoustic_architect.upload_empty", host.last().reasonKey());
        service.init(alex, sha, 8_388_609, AudioFormat.WAV, "x");
        assertEquals("error.acoustic_architect.upload_too_large", host.last().reasonKey());
    }

    @Test
    void chunkWithoutSessionIsRejected() {
        service.chunk(alex, sha, 0, piece(0));
        assertEquals("error.acoustic_architect.upload_no_session", host.last().reasonKey());
    }

    @Test
    void wrongChunkSizeDropsTheSession() {
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        service.chunk(alex, sha, 0, new byte[10]);
        assertEquals("error.acoustic_architect.upload_bad_chunk", host.last().reasonKey());
        assertFalse(service.hasSession(alex.id()));
    }

    @Test
    void rateLimitAnswersRetryLaterThenSucceedsAfterTimePasses() {
        limits = new UploadService.Limits(true, 0, 8_388_608, 52_428_800L, 32_000);
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        // Burst is two chunks: the third is refused until the bucket refills.
        service.chunk(alex, sha, 0, piece(0));
        service.chunk(alex, sha, 1, piece(1));
        service.chunk(alex, sha, 2, piece(2));
        assertEquals(Status.RETRY_LATER, host.last().status());
        assertEquals(2, host.last().nextChunk());
        now += 2 * SECOND;
        service.chunk(alex, sha, 2, piece(2));
        assertEquals(Status.NEED_CHUNKS, host.last().status());
        assertEquals(3, host.last().nextChunk());
        for (int i = 3; i < chunkCount(); i++) {
            now += 2 * SECOND;
            service.chunk(alex, sha, i, piece(i));
        }
        assertEquals(Status.COMPLETE, host.last().status());
    }

    @Test
    void quotaRejectsBeforeAnyChunk() {
        limits = new UploadService.Limits(true, 0, 8_388_608, wav.length - 1L, 1_000_000);
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        assertEquals(Status.REJECTED, host.last().status());
        assertEquals("error.acoustic_architect.upload_quota", host.last().reasonKey());
        assertFalse(service.hasSessions());
    }

    @Test
    void alreadyExistingFileStillClaimsQuota() {
        uploadAll();
        UploadService.Actor steve = new UploadService.Actor(new UUID(0, 2), "Steve", 0);
        service.init(steve, sha, wav.length, AudioFormat.WAV, "Mine too");
        assertEquals(Status.ALREADY_EXISTS, host.last().status());
        assertEquals(wav.length, ledger.usage(steve.id()));
        assertEquals(wav.length, ledger.usage(alex.id()));
    }

    @Test
    void alreadyExistingFileIsRejectedWhenClaimerIsOverQuota() {
        uploadAll();
        limits = new UploadService.Limits(true, 0, 8_388_608, 100L, 1_000_000);
        UploadService.Actor steve = new UploadService.Actor(new UUID(0, 2), "Steve", 0);
        service.init(steve, sha, wav.length, AudioFormat.WAV, "Mine too");
        assertEquals(Status.REJECTED, host.last().status());
        assertEquals(0, ledger.usage(steve.id()));
    }

    @Test
    void hashMismatchIsRejectedAndNothingIsStored() {
        String lie = "ab".repeat(32);
        service.init(alex, lie, wav.length, AudioFormat.WAV, "Liar");
        for (int i = 0; i < chunkCount(); i++) {
            service.chunk(alex, lie, i, piece(i));
        }
        assertEquals(Status.REJECTED, host.last().status());
        assertEquals("error.acoustic_architect.upload_hash_mismatch", host.last().reasonKey());
        assertFalse(store.exists(lie));
        assertFalse(store.exists(sha));
        assertEquals(0, ledger.usage(alex.id()));
        assertFalse(service.hasSessions());
    }

    @Test
    void notAudioIsRejectedEvenWithMatchingHash() {
        byte[] junk = new byte[5000];
        Arrays.fill(junk, (byte) 7);
        String junkSha = Sha256.hex(junk);
        service.init(alex, junkSha, junk.length, AudioFormat.WAV, "Junk");
        service.chunk(alex, junkSha, 0, junk);
        assertEquals(Status.REJECTED, host.last().status());
        assertEquals("error.acoustic_architect.upload_invalid_audio", host.last().reasonKey());
        assertFalse(store.exists(junkSha));
        assertEquals(0, ledger.usage(alex.id()));
    }

    @Test
    void idleSessionTimesOut() {
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        service.chunk(alex, sha, 0, piece(0));
        now += 59 * SECOND;
        service.sweep();
        assertTrue(service.hasSession(alex.id()));
        now += 2 * SECOND;
        service.sweep();
        assertFalse(service.hasSession(alex.id()));
        assertEquals(Status.REJECTED, host.last().status());
        assertEquals("error.acoustic_architect.upload_timeout", host.last().reasonKey());
    }

    @Test
    void secondUploadWhileBusyIsRejectedButSameFileResumes() {
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        service.chunk(alex, sha, 0, piece(0));
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        assertEquals(Status.NEED_CHUNKS, host.last().status());
        assertEquals(1, host.last().nextChunk());
        String other = "cd".repeat(32);
        service.init(alex, other, 100, AudioFormat.WAV, "Other");
        assertEquals("error.acoustic_architect.upload_busy", host.last().reasonKey());
    }

    @Test
    void disconnectForgetsTheSession() {
        service.init(alex, sha, wav.length, AudioFormat.WAV, "Tone");
        service.disconnect(alex.id());
        assertFalse(service.hasSessions());
    }
}
