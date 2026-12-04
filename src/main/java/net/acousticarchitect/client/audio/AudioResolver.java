package net.acousticarchitect.client.audio;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import javax.annotation.Nullable;
import net.acousticarchitect.audio.AudioFormatException;
import net.acousticarchitect.audio.AudioSources;
import net.acousticarchitect.audio.ClipSpec;
import net.acousticarchitect.audio.PcmSource;
import net.acousticarchitect.audio.VorbisDecoder;
import net.acousticarchitect.audio.WavInfo;
import net.acousticarchitect.audio.WavReader;
import net.acousticarchitect.client.AudioFetcher;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import org.lwjgl.system.MemoryUtil;

/**
 * Turns a cue clip's {@link AudioSourceRef} into playable PCM. Two steps so the cheap decision stays on the client
 * thread and the I/O does not: {@link #locate} (client thread, no I/O except a cache lookup) says where the bytes are
 * or that they are still downloading; {@link #open} (any thread, meant for {@code Util.backgroundExecutor()}) reads
 * and decodes them into a {@link PcmSource}.
 *
 * <p>Vanilla refs name a sound event (one of its sounds is picked, so {@code minecraft:music.menu} works) or a sound
 * file directly ({@code ns:path.ogg} or {@code ns:path}, which means {@code ns:sounds/path.ogg}); the {@code .ogg} is
 * read from the resource manager. Custom refs come from the {@link AudioFetcher} cache.
 */
public final class AudioResolver {
    public enum Status {
        READY,
        /** A custom file is not cached yet; a download was requested. */
        PENDING,
        /** Nothing playable (unknown sound, empty sound). */
        MISSING
    }

    /** Where the bytes of a clip are. Immutable. */
    public static final class Located {
        public static final Located PENDING = new Located(Status.PENDING, null, null, AudioFormat.OGG, "pending", "pending", null);
        public static final Located MISSING = new Located(Status.MISSING, null, null, AudioFormat.OGG, "missing", "missing", null);

        private final Status status;
        @Nullable
        private final ResourceLocation resource;
        @Nullable
        private final Path file;
        private final AudioFormat format;
        private final String description;
        private final String identity;
        @Nullable
        private final AudioHeader declared;

        private Located(Status status, @Nullable ResourceLocation resource, @Nullable Path file, AudioFormat format,
                        String description, String identity, @Nullable AudioHeader declared) {
            this.identity = identity;
            this.declared = declared;
            this.status = status;
            this.resource = resource;
            this.file = file;
            this.format = format;
            this.description = description;
        }

        public Status status() {
            return status;
        }

        public AudioFormat format() {
            return format;
        }

        /** Stable identity of the underlying file (vanilla resource path or custom hash), for caches. */
        public String identity() {
            return identity;
        }

        /** The header known without reading the file (custom refs carry it), else null. */
        @Nullable
        public AudioHeader declaredHeader() {
            return declared;
        }

        @Override
        public String toString() {
            return description;
        }
    }

    private AudioResolver() {
    }

    /** Finds where the clip's audio is. Custom audio that is not cached triggers a download request. */
    public static Located locate(AudioSourceRef ref, SoundManager sounds, RandomSource random) {
        if (ref instanceof AudioSourceRef.Custom custom) {
            Optional<Path> cached = AudioFetcher.get().cached(custom.sha256());
            if (cached.isEmpty()) {
                AudioFetcher.get().request(custom.sha256());
                return Located.PENDING;
            }
            Path path = cached.get();
            AudioFormat format = path.getFileName().toString().endsWith(".wav") ? AudioFormat.WAV : custom.format();
            AudioHeader declared = custom.sampleRate() > 0 && custom.totalSamples() > 0
                    ? new AudioHeader(custom.channels(), custom.sampleRate(), custom.totalSamples()) : null;
            return new Located(Status.READY, null, path, format, "custom " + custom.sha256(), "custom:" + custom.sha256(),
                    declared);
        }
        ResourceLocation id = ((AudioSourceRef.Vanilla) ref).location();
        WeighedSoundEvents event = sounds.getSoundEvent(id);
        if (event != null) {
            Sound sound = event.getSound(random);
            if (sound == SoundManager.EMPTY_SOUND || sound == SoundManager.INTENTIONALLY_EMPTY_SOUND) {
                return Located.MISSING;
            }
            return new Located(Status.READY, sound.getPath(), null, AudioFormat.OGG, "vanilla " + id,
                    "vanilla:" + sound.getPath(), null);
        }
        ResourceLocation file = id.getPath().endsWith(".ogg") ? id : id.withPrefix("sounds/").withSuffix(".ogg");
        return new Located(Status.READY, file, null, AudioFormat.OGG, "vanilla file " + file,
                "vanilla:" + file, null);
    }

    /**
     * Reads and opens the located audio as a clip stream for {@code range}. Blocking; call it off the client thread.
     *
     * @param loop      loop {@code loopStart -> end} after the intro
     * @param mono      downmix stereo to mono (3D playback)
     * @param extraGain linear gain on top of the clip's normalize gain, applied before the limiter
     */
    public static PcmSource open(Located located, ResourceManager resources, ClipRange range, boolean loop,
                                 boolean mono, float extraGain) throws IOException, AudioFormatException {
        if (located.status != Status.READY) {
            throw new IOException("Audio is not available: " + located);
        }
        byte[] bytes = readBytes(located, resources);
        if (located.format == AudioFormat.WAV) {
            WavInfo info = WavReader.readInfo(bytes);
            return AudioSources.openWav(bytes, ClipSpecs.map(range, info.sampleRate(), loop, mono, extraGain));
        }
        ByteBuffer direct = MemoryUtil.memAlloc(bytes.length);
        direct.put(bytes).flip();
        ClipSpec spec;
        try {
            spec = ClipSpecs.map(range, VorbisDecoder.probe(direct).sampleRate(), loop, mono, extraGain);
        } catch (AudioFormatException | RuntimeException e) {
            MemoryUtil.memFree(direct);
            throw e;
        }
        return AudioSources.open(direct, true, spec);
    }

    /**
     * Reads the header of the located audio (frames, rate, channels) without decoding it. Blocking; call it off the
     * client thread.
     */
    public static AudioHeader probe(Located located, ResourceManager resources) throws IOException, AudioFormatException {
        if (located.status != Status.READY) {
            throw new IOException("Audio is not available: " + located);
        }
        byte[] bytes = readBytes(located, resources);
        try {
            if (located.format == AudioFormat.WAV) {
                WavInfo info = WavReader.readInfo(bytes);
                return new AudioHeader(info.channels(), info.sampleRate(), info.frames());
            }
            ByteBuffer direct = MemoryUtil.memAlloc(bytes.length);
            try {
                direct.put(bytes).flip();
                VorbisDecoder.VorbisInfo info = VorbisDecoder.probe(direct);
                return new AudioHeader(info.channels(), info.sampleRate(), info.totalFrames());
            } finally {
                MemoryUtil.memFree(direct);
            }
        } catch (IllegalArgumentException e) {
            throw new AudioFormatException("Audio has no frames: " + located, e);
        }
    }

    private static byte[] readBytes(Located located, ResourceManager resources) throws IOException {
        if (located.file != null) {
            return Files.readAllBytes(located.file);
        }
        ResourceLocation res = located.resource;
        Optional<Resource> resource = resources.getResource(res);
        if (resource.isEmpty()) {
            throw new IOException("Sound file not found: " + res);
        }
        try (InputStream in = resource.get().open()) {
            return in.readAllBytes();
        }
    }
}
