package net.acousticarchitect.client.studio;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.acousticarchitect.core.cue.AudioSourceRef;

/**
 * Imports audio files into the server library: validates (.ogg/.wav only), hashes, and uploads them in chunks with
 * rate-limit backoff. Obtain with {@link ClipEditors#importer()}. Progress callbacks arrive on the client thread.
 */
public interface AudioImporter {
    /** Opens the native file chooser off the render thread; chosen files are imported. */
    void openFileDialog(Consumer<Progress> listener);

    /** Imports files dropped on the window ({@code Screen#onFilesDrop}). */
    void importFiles(List<Path> files, Consumer<Progress> listener);

    /** True when the server allows this player to upload (from the server settings message). */
    boolean uploadsAllowed();

    /** Translation key explaining why uploads are unavailable, or null when they are allowed. */
    @Nullable
    String uploadsUnavailableKey();

    enum Stage { READING, VALIDATING, HASHING, UPLOADING, DONE, FAILED }

    /**
     * @param fileName  the file's name as shown to the user
     * @param progress  0..1 within the upload stage, else -1
     * @param errorKey  translation key when {@code stage == FAILED}
     * @param errorArgs arguments for errorKey
     * @param result    the stored clip when {@code stage == DONE}
     */
    record Progress(String fileName, Stage stage, float progress, @Nullable String errorKey, List<String> errorArgs,
                    @Nullable AudioSourceRef.Custom result) {
    }
}
