package net.acousticarchitect.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientAudioCacheTest {

    private static byte[] blob(int seed) {
        byte[] data = new byte[10];
        java.util.Arrays.fill(data, (byte) ('a' + seed));
        return data;
    }

    private static String sha(byte[] data) {
        return Sha256.hex(data);
    }

    @Test
    void lruEvictionOrder(@TempDir Path dir) throws IOException {
        ClientAudioCache cache = new ClientAudioCache(dir, 30);
        byte[] a = blob(0), b = blob(1), c = blob(2), d = blob(3);
        cache.put(sha(a), StoredFormat.OGG, a);
        cache.put(sha(b), StoredFormat.OGG, b);
        cache.put(sha(c), StoredFormat.WAV, c);
        assertEquals(30, cache.totalBytes());

        assertTrue(cache.get(sha(a)).isPresent());
        cache.put(sha(d), StoredFormat.OGG, d);

        assertFalse(cache.contains(sha(b)));
        assertFalse(Files.exists(dir.resolve(sha(b) + ".ogg")));
        assertTrue(cache.contains(sha(a)));
        assertTrue(cache.contains(sha(c)));
        assertTrue(cache.contains(sha(d)));
        assertEquals(30, cache.totalBytes());
    }

    @Test
    void persistsAcrossRestart(@TempDir Path dir) throws IOException {
        byte[] a = blob(4);
        String sha = sha(a);
        new ClientAudioCache(dir, 100).put(sha, StoredFormat.WAV, a);

        ClientAudioCache reopened = new ClientAudioCache(dir, 100);
        assertTrue(reopened.contains(sha));
        assertEquals(10, reopened.totalBytes());
        Optional<Path> path = reopened.get(sha);
        assertTrue(path.isPresent());
        assertEquals(dir.toAbsolutePath().normalize().resolve(sha + ".wav"), path.get());
    }

    @Test
    void startupIgnoresBadNamesAndDeletesTempFiles(@TempDir Path dir) throws IOException {
        Files.write(dir.resolve("leftover.tmp"), new byte[]{1});
        Files.write(dir.resolve("notahash.ogg"), new byte[]{1});
        new ClientAudioCache(dir, 100);
        assertFalse(Files.exists(dir.resolve("leftover.tmp")));
        assertTrue(Files.exists(dir.resolve("notahash.ogg")));
    }

    @Test
    void badHashIsRejected(@TempDir Path dir) throws IOException {
        ClientAudioCache cache = new ClientAudioCache(dir, 100);
        byte[] data = blob(5);
        String wrong = sha(blob(6));
        assertThrows(IOException.class, () -> cache.put(wrong, StoredFormat.OGG, data));
        assertThrows(IllegalArgumentException.class, () -> cache.put("../evil", StoredFormat.OGG, data));
        assertFalse(cache.contains(wrong));
        assertEquals(0, cache.totalBytes());
        assertTrue(cache.get("../evil").isEmpty());
    }

    @Test
    void oversizeSingleFileIsRejected(@TempDir Path dir) throws IOException {
        ClientAudioCache cache = new ClientAudioCache(dir, 5);
        byte[] big = blob(7);
        assertThrows(IOException.class, () -> cache.put(sha(big), StoredFormat.OGG, big));
        assertEquals(0, cache.totalBytes());
        assertFalse(cache.contains(sha(big)));
    }
}
