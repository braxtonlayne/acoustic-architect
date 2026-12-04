package net.acousticarchitect.client;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Gets custom audio files onto this client. The network layer implements it (lazy download into the client LRU cache
 * via {@code C2S_RequestAudio}) and installs it during client setup; the audio mixer and the Studio use it.
 */
public interface AudioFetcher {
    /** The cached file for a hash if it is already on disk (marks it recently used), else empty. Never blocks on network. */
    Optional<Path> cached(String sha256);

    /**
     * Ask the server for a file if it is not cached and not already being downloaded. Cheap to call repeatedly
     * (the preload scan calls it for every zone within {@code syncPreloadRadius}).
     */
    void request(String sha256);

    /** True while a download of this hash is in flight. */
    boolean isDownloading(String sha256);

    final class Holder {
        private static AudioFetcher fetcher;

        private Holder() {
        }
    }

    static void install(AudioFetcher fetcher) {
        Holder.fetcher = fetcher;
    }

    static AudioFetcher get() {
        AudioFetcher f = Holder.fetcher;
        if (f == null) {
            throw new IllegalStateException("Acoustic Architect audio fetcher is not installed");
        }
        return f;
    }
}
