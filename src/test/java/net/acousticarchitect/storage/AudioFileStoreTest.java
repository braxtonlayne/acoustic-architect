package net.acousticarchitect.storage;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioFileStoreTest {

    @Test
    void commitFindReadDelete(@TempDir Path root) throws IOException {
        AudioFileStore store = new AudioFileStore(root);
        byte[] data = "OggS-pretend-payload".getBytes(StandardCharsets.US_ASCII);
        String sha = Sha256.hex(data);

        assertFalse(store.exists(sha));
        assertTrue(store.find(sha).isEmpty());
        store.commit(sha, StoredFormat.OGG, data);

        assertTrue(store.exists(sha));
        AudioFileStore.StoredFile file = store.find(sha).orElseThrow();
        assertEquals(StoredFormat.OGG, file.format());
        assertEquals(data.length, file.size());
        assertEquals(root.toAbsolutePath().normalize().resolve(sha + ".ogg"), file.path());
        assertArrayEquals(data, store.read(sha));

        assertTrue(store.delete(sha));
        assertFalse(store.delete(sha));
        assertFalse(store.exists(sha));
    }

    @Test
    void commitVerifiesHashAgain(@TempDir Path root) throws IOException {
        AudioFileStore store = new AudioFileStore(root);
        String shaOfOther = Sha256.hex("other".getBytes(StandardCharsets.US_ASCII));
        assertThrows(IOException.class,
                () -> store.commit(shaOfOther, StoredFormat.WAV, "content".getBytes(StandardCharsets.US_ASCII)));
        assertFalse(store.exists(shaOfOther));
    }

    @Test
    void rejectsPathTraversalBeforeTouchingDisk(@TempDir Path root) throws IOException {
        AudioFileStore store = new AudioFileStore(root);
        byte[] data = "x".getBytes(StandardCharsets.US_ASCII);
        assertFalse(store.exists("../evil"));
        assertTrue(store.find("../evil").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> store.commit("../evil", StoredFormat.OGG, data));
        assertThrows(IllegalArgumentException.class, () -> store.read("../evil"));
        assertThrows(IllegalArgumentException.class, () -> store.delete("../evil"));
        assertFalse(Files.exists(root.getParent().resolve("evil.ogg")));
    }

    @Test
    void readMissingFileFails(@TempDir Path root) throws IOException {
        AudioFileStore store = new AudioFileStore(root);
        String sha = Sha256.hex(new byte[]{1, 2, 3});
        assertThrows(NoSuchFileException.class, () -> store.read(sha));
    }

    @Test
    void ledgerSaveAndLoad(@TempDir Path root) throws IOException {
        AudioFileStore store = new AudioFileStore(root);
        assertEquals(0, store.loadLedger().usage(UUID.randomUUID()));

        QuotaLedger ledger = new QuotaLedger();
        UUID owner = UUID.fromString("33333333-3333-3333-3333-333333333333");
        String sha = Sha256.hex(new byte[]{9});
        ledger.claim(owner, sha, 1234);
        store.saveLedger(ledger);

        QuotaLedger loaded = store.loadLedger();
        assertEquals(1234, loaded.usage(owner));
        assertTrue(loaded.isReferenced(sha));
        assertTrue(Files.exists(root.resolve("quota.dat")));
        assertFalse(Files.exists(root.resolve("quota.dat.tmp")));
        CompoundTag tag = loaded.save();
        assertEquals(tag, QuotaLedger.load(tag).save());
    }
}
