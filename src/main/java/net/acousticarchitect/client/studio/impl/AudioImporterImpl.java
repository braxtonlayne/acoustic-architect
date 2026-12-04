package net.acousticarchitect.client.studio.impl;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.acousticarchitect.client.studio.AudioImporter;
import net.acousticarchitect.client.studio.StudioException;
import net.acousticarchitect.storage.AudioInfo;
import net.acousticarchitect.network.s2c.ServerSettings;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * {@link AudioImporter} over the {@link ClientUploader}. File reading, validation and hashing run on {@code io}; every
 * callback and every uploader call happens on {@code client}. The native file chooser gets its own thread because it
 * blocks until the user closes it.
 */
final class AudioImporterImpl implements AudioImporter {
    static final String DISABLED_KEY = "error.acoustic_architect.upload_disabled";
    static final String NO_PERMISSION_KEY = "error.acoustic_architect.upload_no_permission";

    private final Executor io;
    private final Executor client;
    private final Supplier<ServerSettings> settings;
    private final ClientUploader uploader;
    private final Runnable librarySync;
    private final Supplier<List<Path>> chooser;
    private final AtomicBoolean dialogOpen = new AtomicBoolean();

    /**
     * @param librarySync asks the server for the library list again (called after every finished upload)
     * @param chooser     blocks until the user picks files; runs on its own thread
     */
    AudioImporterImpl(Executor io, Executor client, Supplier<ServerSettings> settings, ClientUploader uploader,
                      Runnable librarySync, Supplier<List<Path>> chooser) {
        this.io = io;
        this.client = client;
        this.settings = settings;
        this.uploader = uploader;
        this.librarySync = librarySync;
        this.chooser = chooser;
    }

    @Override
    public void openFileDialog(Consumer<Progress> listener) {
        if (!dialogOpen.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(() -> {
            List<Path> picked;
            try {
                picked = chooser.get();
            } finally {
                dialogOpen.set(false);
            }
            if (!picked.isEmpty()) {
                client.execute(() -> importFiles(picked, listener));
            }
        }, "Acoustic Architect file dialog");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void importFiles(List<Path> files, Consumer<Progress> listener) {
        String blocked = uploadsUnavailableKey();
        if (blocked != null) {
            for (Path f : files) {
                listener.accept(failed(nameOf(f), blocked, List.of()));
            }
            return;
        }
        long maxBytes = settings.get().maxSingleFileBytes();
        List<Path> copy = List.copyOf(files);
        io.execute(() -> {
            for (Path f : copy) {
                importOne(f, maxBytes, listener);
            }
        });
    }

    /** Worker thread: read, validate and hash one file, then hand it to the uploader on the client thread. */
    private void importOne(Path file, long maxBytes, Consumer<Progress> listener) {
        String name = nameOf(file);
        try {
            emit(listener, new Progress(name, Stage.READING, -1f, null, List.of(), null));
            ImportPipeline.checkExtension(name);
            ImportPipeline.checkSize(Files.size(file), maxBytes);
            byte[] data = Files.readAllBytes(file);
            emit(listener, new Progress(name, Stage.VALIDATING, -1f, null, List.of(), null));
            AudioInfo info = ImportPipeline.validate(data, name, maxBytes);
            emit(listener, new Progress(name, Stage.HASHING, -1f, null, List.of(), null));
            ImportPipeline.Prepared prepared = ImportPipeline.hash(data, name, info);
            client.execute(() -> upload(prepared, name, listener));
        } catch (StudioException e) {
            emit(listener, failed(name, e.translationKey(), e.args()));
        } catch (IOException | RuntimeException e) {
            emit(listener, failed(name, ImportPipeline.UNREADABLE, List.of(String.valueOf(e.getMessage()))));
        }
    }

    private void upload(ImportPipeline.Prepared prepared, String fileName, Consumer<Progress> listener) {
        String blocked = uploadsUnavailableKey();
        if (blocked != null) {
            listener.accept(failed(fileName, blocked, List.of()));
            return;
        }
        listener.accept(new Progress(fileName, Stage.UPLOADING, 0f, null, List.of(), null));
        upload(prepared, new ClientUploader.Callbacks() {
            @Override
            public void progress(float fraction) {
                listener.accept(new Progress(fileName, Stage.UPLOADING, fraction, null, List.of(), null));
            }

            @Override
            public void done() {
                listener.accept(new Progress(fileName, Stage.DONE, 1f, null, List.of(), prepared.toSource()));
            }

            @Override
            public void failed(String reasonKey) {
                listener.accept(AudioImporterImpl.failed(fileName, reasonKey, List.of()));
            }
        });
    }

    /**
     * Queues an already validated file for upload (client thread); asks the server for a fresh library after it
     * finished. Used by the importer itself and by Bake Trim.
     */
    void upload(ImportPipeline.Prepared prepared, ClientUploader.Callbacks callbacks) {
        uploader.enqueue(new ClientUploader.Job(prepared.sha256(), prepared.data(), prepared.format(),
                prepared.displayName(), new ClientUploader.Callbacks() {
            @Override
            public void progress(float fraction) {
                callbacks.progress(fraction);
            }

            @Override
            public void done() {
                librarySync.run();
                callbacks.done();
            }

            @Override
            public void failed(String reasonKey) {
                callbacks.failed(reasonKey);
            }
        }));
    }

    @Override
    public boolean uploadsAllowed() {
        return uploadsUnavailableKey() == null;
    }

    @Nullable
    @Override
    public String uploadsUnavailableKey() {
        ServerSettings s = settings.get();
        if (!s.allowCustomUploads()) {
            return DISABLED_KEY;
        }
        if (!s.canUpload()) {
            return NO_PERMISSION_KEY;
        }
        return null;
    }

    /** Largest file the server accepts from this player, in bytes. */
    long maxFileBytes() {
        return settings.get().maxSingleFileBytes();
    }

    private void emit(Consumer<Progress> listener, Progress p) {
        client.execute(() -> listener.accept(p));
    }

    private static Progress failed(String fileName, String key, List<String> args) {
        return new Progress(fileName, Stage.FAILED, -1f, key, List.copyOf(args), null);
    }

    private static String nameOf(Path p) {
        Path n = p.getFileName();
        return n == null ? p.toString() : n.toString();
    }

    /** The native open-file dialog (blocks; call from its own thread). Empty when cancelled or unavailable. */
    static List<Path> chooseFiles() {
        String result;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer filters = stack.mallocPointer(2);
            filters.put(stack.UTF8("*.ogg")).put(stack.UTF8("*.wav")).flip();
            result = TinyFileDialogs.tinyfd_openFileDialog("Import audio", null, filters,
                    "Audio files (*.ogg, *.wav)", true);
        }
        List<Path> out = new ArrayList<>();
        if (result != null) {
            for (String part : result.split("\\|")) {
                if (!part.isBlank()) {
                    out.add(Path.of(part));
                }
            }
        }
        return out;
    }

}
