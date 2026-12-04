package net.acousticarchitect.pack;

/** A pack file or JSON document that is malformed, unsafe or too large. The message is safe to show to an operator. */
public final class PackException extends Exception {
    private static final long serialVersionUID = 1L;

    public PackException(String message) {
        super(message);
    }

    public PackException(String message, Throwable cause) {
        super(message, cause);
    }
}
