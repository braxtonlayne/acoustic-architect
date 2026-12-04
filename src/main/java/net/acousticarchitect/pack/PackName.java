package net.acousticarchitect.pack;

/** Pack file names: 1 to 32 characters of {@code [a-z0-9_-]}, so a name can never be a path. */
public final class PackName {
    public static final int MAX_LENGTH = 32;

    private PackName() {
    }

    public static boolean isValid(String name) {
        if (name == null || name.isEmpty() || name.length() > MAX_LENGTH) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
