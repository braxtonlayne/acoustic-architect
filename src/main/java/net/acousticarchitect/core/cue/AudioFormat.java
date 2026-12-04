package net.acousticarchitect.core.cue;

/** Stored custom audio container formats. */
public enum AudioFormat {
    OGG("ogg"),
    WAV("wav");

    private final String extension;

    AudioFormat(String extension) {
        this.extension = extension;
    }

    /** File extension without the dot. */
    public String extension() {
        return extension;
    }
}
