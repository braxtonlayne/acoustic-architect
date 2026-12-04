package net.acousticarchitect.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Sha256Test {
    private static final String ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @Test
    void knownVectorForBytesAndFile(@TempDir Path dir) throws Exception {
        byte[] abc = "abc".getBytes(StandardCharsets.US_ASCII);
        assertEquals(ABC, Sha256.hex(abc));
        Path file = dir.resolve("abc.bin");
        Files.write(file, abc);
        assertEquals(ABC, Sha256.hex(file));
    }

    @Test
    void validatesHexStrictly() {
        assertTrue(Sha256.isValidHex(ABC));
        assertFalse(Sha256.isValidHex(null));
        assertFalse(Sha256.isValidHex(""));
        assertFalse(Sha256.isValidHex(ABC.substring(1)));
        assertFalse(Sha256.isValidHex(ABC + "0"));
        assertFalse(Sha256.isValidHex(ABC.toUpperCase(java.util.Locale.ROOT)));
        assertFalse(Sha256.isValidHex(ABC.substring(0, 63) + "g"));
        assertFalse(Sha256.isValidHex("../evil" + ABC.substring(7)));
    }
}
