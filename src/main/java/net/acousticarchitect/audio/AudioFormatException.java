package net.acousticarchitect.audio;

/** Thrown when audio bytes are not a well-formed, supported WAV / Ogg Vorbis file. The message is user-presentable. */
public final class AudioFormatException extends Exception {
    private static final long serialVersionUID = 1L;

    public AudioFormatException(String message) {
        super(message);
    }

    public AudioFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
