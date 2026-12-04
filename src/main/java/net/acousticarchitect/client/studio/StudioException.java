package net.acousticarchitect.client.studio;

import java.util.List;

/** A user-facing failure in the Studio's audio work, described by a translation key and its arguments. */
public final class StudioException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String translationKey;
    private final List<String> args;

    public StudioException(String translationKey, List<String> args, Throwable cause) {
        super(translationKey, cause);
        this.translationKey = translationKey;
        this.args = List.copyOf(args);
    }

    public StudioException(String translationKey, String... args) {
        super(translationKey);
        this.translationKey = translationKey;
        this.args = List.of(args);
    }

    public String translationKey() {
        return translationKey;
    }

    public List<String> args() {
        return args;
    }
}
