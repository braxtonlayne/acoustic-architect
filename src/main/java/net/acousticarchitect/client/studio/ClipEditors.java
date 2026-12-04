package net.acousticarchitect.client.studio;

import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;

/**
 * Entry point the Studio screen uses to get real audio editing and importing. The audio implementation installs
 * itself during client setup with {@link #install}.
 */
public final class ClipEditors {
    /** What the implementation provides. */
    public interface Provider {
        ClipEditor open(AudioSourceRef source, ClipRange range);

        AudioImporter importer();
    }

    private static Provider provider;

    private ClipEditors() {
    }

    public static void install(Provider p) {
        provider = p;
    }

    /** True once the audio implementation is installed (client setup has run). */
    public static boolean isInstalled() {
        return provider != null;
    }

    private static Provider provider() {
        Provider p = provider;
        if (p == null) {
            throw new IllegalStateException("Acoustic Architect studio audio is not installed");
        }
        return p;
    }

    public static ClipEditor open(AudioSourceRef source, ClipRange range) {
        return provider().open(source, range);
    }

    public static AudioImporter importer() {
        return provider().importer();
    }
}
