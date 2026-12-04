package net.acousticarchitect.storage;

/** Outcome of validating an uploaded audio file. */
public sealed interface ValidationResult permits ValidationResult.Valid, ValidationResult.Invalid {

    /** The file is a well-formed audio file within the accepted limits. */
    record Valid(AudioInfo info) implements ValidationResult {
    }

    /** The file was rejected; {@code reason} is safe to show to the uploader. */
    record Invalid(String reason) implements ValidationResult {
    }
}
