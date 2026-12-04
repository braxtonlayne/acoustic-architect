package net.acousticarchitect.storage;

/** Package-private byte comparison helpers for container magic and chunk IDs. */
final class ByteMatch {
    private ByteMatch() {
    }

    /** True when the ASCII text {@code tag} occurs at {@code offset} in {@code data}, fully in bounds. */
    static boolean at(byte[] data, int offset, String tag) {
        if (offset < 0 || offset > data.length - tag.length()) {
            return false;
        }
        for (int i = 0; i < tag.length(); i++) {
            if (data[offset + i] != (byte) tag.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
