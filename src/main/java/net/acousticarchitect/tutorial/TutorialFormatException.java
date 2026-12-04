package net.acousticarchitect.tutorial;

/** A tutorial file that does not follow docs/TUTORIAL_FORMAT.md. The message names the file, the place and the field. */
public final class TutorialFormatException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public TutorialFormatException(String message) {
        super(message);
    }
}
