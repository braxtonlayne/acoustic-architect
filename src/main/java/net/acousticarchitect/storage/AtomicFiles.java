package net.acousticarchitect.storage;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** Package-private helper: writes a file so readers see either the old or the new contents, never a partial one. */
final class AtomicFiles {
    private AtomicFiles() {
    }

    /** Writes {@code data} to a temp file in the destination's directory, then moves it over {@code dest}. */
    static void write(Path dest, byte[] data) throws IOException {
        Path dir = dest.toAbsolutePath().getParent();
        Path temp = Files.createTempFile(dir, dest.getFileName().toString(), ".tmp");
        try {
            Files.write(temp, data);
            try {
                Files.move(temp, dest, ATOMIC_MOVE, REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, dest, REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
