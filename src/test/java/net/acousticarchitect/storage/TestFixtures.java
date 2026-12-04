package net.acousticarchitect.storage;

import java.io.IOException;
import java.io.InputStream;

/** Test helper: loads audio fixtures from the test classpath. */
final class TestFixtures {
    private TestFixtures() {
    }

    static byte[] load(String name) throws IOException {
        try (InputStream in = TestFixtures.class.getResourceAsStream("/fixtures/" + name)) {
            if (in == null) {
                throw new IOException("missing fixture " + name);
            }
            return in.readAllBytes();
        }
    }

    /** Offset of the body of the first RIFF chunk with this 4-character id. */
    static int chunkBody(byte[] wav, String id) {
        int pos = 12;
        while (pos + 8 <= wav.length) {
            String found = new String(wav, pos, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int size = (wav[pos + 4] & 0xFF) | (wav[pos + 5] & 0xFF) << 8 | (wav[pos + 6] & 0xFF) << 16 | (wav[pos + 7] & 0xFF) << 24;
            if (found.equals(id)) {
                return pos + 8;
            }
            pos += 8 + size + (size & 1);
        }
        throw new IllegalStateException("no " + id + " chunk");
    }
}
