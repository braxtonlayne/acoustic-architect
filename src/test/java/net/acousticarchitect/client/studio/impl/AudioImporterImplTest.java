package net.acousticarchitect.client.studio.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.acousticarchitect.client.studio.AudioImporter;
import net.acousticarchitect.client.studio.AudioImporter.Progress;
import net.acousticarchitect.client.studio.AudioImporter.Stage;
import net.acousticarchitect.client.studio.StudioException;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.network.s2c.ServerSettings;
import net.acousticarchitect.network.s2c.UploadStatus;
import net.acousticarchitect.storage.Sha256;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AudioImporterImplTest {
    private static final int MAX = 200_000;

    @TempDir
    Path dir;

    private final List<String> wire = new ArrayList<>();
    private final AtomicInteger librarySyncs = new AtomicInteger();
    private ServerSettings settings;
    private ClientUploader uploader;
    private AudioImporterImpl importer;
    private final List<Progress> events = new ArrayList<>();

    @BeforeEach
    void setUp() {
        settings = new ServerSettings(true, true, MAX, 10_000_000L, 0L, 4096, false);
        uploader = new ClientUploader(new ClientUploader.Transport() {
            @Override
            public void sendInit(String sha256, int byteSize, AudioFormat format, String displayName) {
                wire.add("init " + sha256 + " " + byteSize + " " + format + " " + displayName);
            }

            @Override
            public void sendChunk(String sha256, int index, byte[] bytes) {
                wire.add("chunk " + index);
            }
        }, System::currentTimeMillis);
        // direct executors: worker and client thread are the test thread
        importer = new AudioImporterImpl(Runnable::run, Runnable::run, () -> settings, uploader,
                librarySyncs::incrementAndGet, List::of);
    }

    private Path file(String name, byte[] bytes) throws IOException {
        Path p = dir.resolve(name);
        Files.write(p, bytes);
        return p;
    }

    private Progress last() {
        return events.get(events.size() - 1);
    }

    @Test
    void unsupportedExtensionIsRejectedBeforeReading() throws IOException {
        importer.importFiles(List.of(file("notes.mp3", new byte[]{1, 2, 3})), events::add);
        assertEquals(Stage.FAILED, last().stage());
        assertEquals("notes.mp3", last().fileName());
        assertEquals(ImportPipeline.UNSUPPORTED, last().errorKey());
        assertTrue(wire.isEmpty());
    }

    @Test
    void wrongContentUnderAnAudioExtensionIsUnsupported() throws IOException {
        importer.importFiles(List.of(file("fake.ogg", "this is text, not audio".getBytes())), events::add);
        assertEquals(ImportPipeline.UNSUPPORTED, last().errorKey());
    }

    @Test
    void tooLargeFilesAreRejectedWithTheLimit() throws IOException {
        importer.importFiles(List.of(file("big.wav", new byte[MAX + 1])), events::add);
        assertEquals(Stage.FAILED, last().stage());
        assertEquals(ImportPipeline.TOO_LARGE, last().errorKey());
        assertEquals(List.of(ImportPipeline.megabytes(MAX + 1), ImportPipeline.megabytes(MAX)), last().errorArgs());
        assertTrue(wire.isEmpty());
    }

    @Test
    void aBrokenOggIsInvalid() throws IOException {
        byte[] broken = "OggS".getBytes();
        byte[] junk = new byte[400];
        System.arraycopy(broken, 0, junk, 0, 4);
        importer.importFiles(List.of(file("broken.ogg", junk)), events::add);
        assertEquals(Stage.FAILED, last().stage());
        assertEquals(ImportPipeline.INVALID, last().errorKey());
        assertEquals(1, last().errorArgs().size());
        assertTrue(wire.isEmpty());
    }

    @Test
    void aTruncatedWavIsInvalid() throws IOException {
        byte[] wav = Fixtures.bytes(Fixtures.MONO_WAV);
        importer.importFiles(List.of(file("cut.wav", java.util.Arrays.copyOf(wav, wav.length / 2))), events::add);
        assertEquals(ImportPipeline.INVALID, last().errorKey());
    }

    @Test
    void missingFileReportsUnreadable() {
        importer.importFiles(List.of(dir.resolve("gone.ogg")), events::add);
        assertEquals(ImportPipeline.UNREADABLE, last().errorKey());
    }

    @Test
    void goodFileGoesThroughEveryStageAndUploads() throws IOException {
        byte[] bytes = Fixtures.bytes(Fixtures.MONO_WAV);
        assertTrue(bytes.length < MAX);
        String sha = Sha256.hex(bytes);
        importer.importFiles(List.of(file("My Tone.WAV", bytes)), events::add);
        assertEquals(List.of(Stage.READING, Stage.VALIDATING, Stage.HASHING, Stage.UPLOADING, Stage.UPLOADING), // queued, then started
                events.stream().map(Progress::stage).toList());
        assertEquals(1, wire.size());
        assertEquals("init " + sha + " " + bytes.length + " WAV My Tone", wire.get(0));

        uploader.onStatus(new UploadStatus(sha, UploadStatus.Status.NEED_CHUNKS, "", 0));
        uploader.tick();
        uploader.onStatus(new UploadStatus(sha, UploadStatus.Status.COMPLETE, "", 0));
        assertEquals(Stage.DONE, last().stage());
        assertEquals(1, librarySyncs.get());
        var result = last().result();
        assertNotNull(result);
        assertEquals(sha, result.sha256());
        assertEquals("My Tone", result.displayName());
        assertEquals(AudioFormat.WAV, result.format());
        assertEquals(22_050, result.sampleRate());
        assertEquals(1, result.channels());
        assertTrue(result.totalSamples() > 0);
        assertNull(last().errorKey());
    }

    @Test
    void severalFilesQueueBehindEachOther() throws IOException {
        byte[] a = Fixtures.bytes(Fixtures.MONO_WAV);
        byte[] b = Fixtures.bytes(Fixtures.SWEEP_OGG);
        importer.importFiles(List.of(file("a.wav", a), file("b.ogg", b)), events::add);
        assertEquals(1, wire.size()); // one upload session at a time
        assertEquals(1, uploader.queued());
        uploader.onStatus(new UploadStatus(Sha256.hex(a), UploadStatus.Status.ALREADY_EXISTS, "", 0));
        assertEquals(2, wire.size());
        assertTrue(wire.get(1).startsWith("init " + Sha256.hex(b)));
    }

    @Test
    void uploadsDisabledOrForbiddenIsReported() throws IOException {
        settings = new ServerSettings(false, true, MAX, 0L, 0L, 0, false);
        assertFalse(importer.uploadsAllowed());
        assertEquals(AudioImporterImpl.DISABLED_KEY, importer.uploadsUnavailableKey());
        importer.importFiles(List.of(file("x.ogg", new byte[10])), events::add);
        assertEquals(AudioImporterImpl.DISABLED_KEY, last().errorKey());

        settings = new ServerSettings(true, false, MAX, 0L, 0L, 0, false);
        assertEquals(AudioImporterImpl.NO_PERMISSION_KEY, importer.uploadsUnavailableKey());

        settings = new ServerSettings(true, true, MAX, 0L, 0L, 0, false);
        assertTrue(importer.uploadsAllowed());
        assertNull(importer.uploadsUnavailableKey());
    }

    @Test
    void serverRejectionReachesTheListener() throws IOException {
        byte[] bytes = Fixtures.bytes(Fixtures.MONO_WAV);
        importer.importFiles(List.of(file("q.wav", bytes)), events::add);
        uploader.onStatus(new UploadStatus(Sha256.hex(bytes), UploadStatus.Status.REJECTED,
                "error.acoustic_architect.upload_quota", 0));
        assertEquals(Stage.FAILED, last().stage());
        assertEquals("error.acoustic_architect.upload_quota", last().errorKey());
        assertEquals(0, librarySyncs.get());
    }

    @Test
    void pipelineNamesAndErrors() {
        assertEquals("song", ImportPipeline.displayName("C:\\music\\song.ogg"));
        assertEquals("a.b", ImportPipeline.displayName("a.b.wav"));
        assertEquals(64, ImportPipeline.displayName("x".repeat(100) + ".ogg").length());
        assertEquals("audio", ImportPipeline.displayName(".ogg"));
        StudioException e = assertThrows(StudioException.class, () -> ImportPipeline.checkExtension("a.flac"));
        assertEquals(ImportPipeline.UNSUPPORTED, e.translationKey());
        ImportPipeline.checkExtension("A.OGG");
        AudioImporter.Stage[] stages = AudioImporter.Stage.values();
        assertEquals(6, stages.length);
    }
}
