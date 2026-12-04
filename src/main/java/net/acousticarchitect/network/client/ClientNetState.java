package net.acousticarchitect.network.client;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.acousticarchitect.network.s2c.EditResult;
import net.acousticarchitect.network.s2c.LibraryList;
import net.acousticarchitect.network.s2c.ServerSettings;
import net.acousticarchitect.network.s2c.UploadStatus;

/**
 * What the client knows from server replies: its permissions and quota ({@link ServerSettings}), the custom clip
 * library, pending edit requests waiting for their {@link EditResult}, and upload status listeners (used by the
 * Studio). Client thread only; contains no Minecraft client classes.
 */
public final class ClientNetState {
    private static final int MAX_PENDING_EDITS = 256;
    /** Before the server says otherwise: nothing allowed. */
    private static final ServerSettings NO_SETTINGS = new ServerSettings(false, false, 0, 0L, 0L, 0, false);

    private static ServerSettings settings = NO_SETTINGS;
    private static List<LibraryList.Entry> library = List.of();
    private static long libraryRevision;
    private static int nextRequestId = 1;
    private static final Int2ObjectLinkedOpenHashMap<Consumer<EditResult>> PENDING_EDITS =
            new Int2ObjectLinkedOpenHashMap<>();
    private static final List<Consumer<UploadStatus>> UPLOAD_LISTENERS = new ArrayList<>();

    private ClientNetState() {
    }

    public static ServerSettings settings() {
        return settings;
    }

    public static List<LibraryList.Entry> library() {
        return library;
    }

    /** Increases every time a library list arrives. */
    public static long libraryRevision() {
        return libraryRevision;
    }

    /**
     * Reserves a request id for an edit packet; {@code callback} (may be null) receives the matching
     * {@link EditResult}. Callbacks for requests the server never answers are dropped after 256 newer ones.
     */
    public static int newRequest(@Nullable Consumer<EditResult> callback) {
        int id = nextRequestId++;
        if (callback != null) {
            PENDING_EDITS.put(id, callback);
            while (PENDING_EDITS.size() > MAX_PENDING_EDITS) {
                PENDING_EDITS.removeFirst();
            }
        }
        return id;
    }

    /** Registers a listener for upload progress; returns a handle that removes it. */
    public static Runnable addUploadListener(Consumer<UploadStatus> listener) {
        UPLOAD_LISTENERS.add(listener);
        return () -> UPLOAD_LISTENERS.remove(listener);
    }

    static void setSettings(ServerSettings value) {
        settings = value;
    }

    static void setLibrary(List<LibraryList.Entry> entries) {
        library = List.copyOf(entries);
        libraryRevision++;
    }

    static void completeEdit(EditResult result) {
        Consumer<EditResult> callback = PENDING_EDITS.remove(result.requestId());
        if (callback != null) {
            callback.accept(result);
        }
    }

    static void uploadStatus(UploadStatus status) {
        for (Consumer<UploadStatus> listener : new ArrayList<>(UPLOAD_LISTENERS)) {
            listener.accept(status);
        }
    }

    /** Disconnected from a server: forget its permissions, library and outstanding requests. */
    public static void reset() {
        settings = NO_SETTINGS;
        library = List.of();
        PENDING_EDITS.clear();
    }
}
