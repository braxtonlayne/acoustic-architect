package net.acousticarchitect.client.audio;

import com.mojang.blaze3d.audio.SoundBuffer;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.audio.AudioFormatException;
import net.acousticarchitect.audio.PcmSource;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.ClipRange;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * Short, non-looping clips play as STATIC sounds so they do not take one of the ~8 streaming channels (the static pool
 * has ~247). A clip is decoded once off-thread through our pipeline (clip range, downmix, gain, edge fades, the
 * {@link net.acousticarchitect.audio.PcmLimiter}) into 16-bit PCM and wrapped in a {@link SoundBuffer}. Minecraft asks
 * for static sounds with {@code SoundBufferLibrary#getCompleteBuffer(path)}; the {@code SoundBufferLibraryMixin} answers
 * paths of {@link StaticClipKey#NAMESPACE} / {@code sounds/pcm/} from {@link #serve} and lets everything else through.
 *
 * <p>Prepared clips live in a {@link ByteBudgetLru} (32 MB). An evicted buffer is not deleted at once (it may still be
 * attached to a playing source, which OpenAL refuses to delete): it waits in a graveyard for
 * {@link #GRAVE_DELAY_TICKS} and its OpenAL buffer is discarded then. The cache is cleared when Minecraft's sound
 * buffers are cleared (resource reload) and on logout. Headers of files are probed off-thread once and remembered, so
 * the decision static-or-stream never does I/O on the client thread (until then a clip streams).
 *
 * <p>Client-thread owner; {@link #serve} is called by the sound engine on the client thread too.
 */
public final class StaticPcmCache {
    /** Byte budget of the prepared PCM. */
    public static final long BUDGET_BYTES = 32L * 1024L * 1024L;
    /** Ticks an evicted buffer waits before its OpenAL buffer is deleted (a 5 s clip at half pitch lasts 10 s). */
    public static final int GRAVE_DELAY_TICKS = 300;
    private static final int HEADER_LIMIT = 4096;
    private static final StaticPcmCache INSTANCE = new StaticPcmCache();

    /** One prepared (or preparing) clip. */
    public static final class Entry {
        private final String path;
        private final CompletableFuture<SoundBuffer> future = new CompletableFuture<>();
        private volatile boolean failed;

        private Entry(String path) {
            this.path = path;
        }

        /** True when the clip could not be prepared (the sound plays silence and the instance reports failure). */
        public boolean failed() {
            return failed;
        }

        public CompletableFuture<SoundBuffer> future() {
            return future;
        }
    }

    private record Grave(Entry entry, long deadline) {
    }

    private final ByteBudgetLru<StaticClipKey, Entry> lru = new ByteBudgetLru<>(BUDGET_BYTES, this::retire);
    private final ConcurrentHashMap<String, Entry> byPath = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AudioHeader> headers = new ConcurrentHashMap<>();
    private final Set<String> probing = ConcurrentHashMap.newKeySet();
    private final Set<String> notStatic = ConcurrentHashMap.newKeySet();
    private final ArrayDeque<Grave> graveyard = new ArrayDeque<>();
    private final AtomicLong served = new AtomicLong();
    private final AtomicLong prepared = new AtomicLong();
    private volatile long nowTick;

    private StaticPcmCache() {
    }

    public static StaticPcmCache get() {
        return INSTANCE;
    }

    // ---------------------------------------------------------------------------------------------- decision

    /**
     * The header of the located audio if known (custom refs declare it; other files are probed off-thread once, until
     * then null, which means "stream"). Files that turned out longer than declared are never reported.
     */
    @Nullable
    public AudioHeader header(AudioResolver.Located located) {
        String id = located.identity();
        if (notStatic.contains(id)) {
            return null;
        }
        AudioHeader declared = located.declaredHeader();
        if (declared != null) {
            return declared;
        }
        AudioHeader known = headers.get(id);
        if (known != null) {
            return known;
        }
        if (probing.add(id)) {
            Util.backgroundExecutor().execute(() -> probeHeader(id, located));
        }
        return null;
    }

    private void probeHeader(String id, AudioResolver.Located located) {
        try {
            AudioHeader h = AudioResolver.probe(located, Minecraft.getInstance().getResourceManager());
            if (headers.size() >= HEADER_LIMIT) {
                headers.clear();
            }
            headers.put(id, h);
        } catch (IOException | AudioFormatException | RuntimeException e) {
            notStatic.add(id);
            AcousticArchitect.LOG.debug("Could not probe {}: {}", located, e.toString());
        } finally {
            probing.remove(id);
        }
    }

    // ---------------------------------------------------------------------------------------------- prepare

    /**
     * Returns the (new or existing) prepared clip for {@code key}; a new one is decoded on a worker thread. The entry
     * is the most recently used one, so it is not evicted before the sound engine asks for it.
     */
    public Entry acquire(StaticClipKey key, AudioResolver.Located located, ClipRange range, long estimatedBytes) {
        synchronized (lru) {
            Entry existing = lru.get(key);
            if (existing != null) {
                return existing;
            }
            Entry entry = new Entry(key.path());
            byPath.put(entry.path, entry);
            lru.put(key, entry, estimatedBytes);
            Util.backgroundExecutor().execute(() -> prepare(key, entry, located, range));
            return entry;
        }
    }

    private void prepare(StaticClipKey key, Entry entry, AudioResolver.Located located, ClipRange range) {
        SoundBuffer buffer;
        try (PcmSource source = AudioResolver.open(located, Minecraft.getInstance().getResourceManager(), range, false,
                key.mono(), key.gain())) {
            PcmRender.Rendered r = PcmRender.render(source, (int) StaticPcmPolicy.maxFrames(source.sampleRate()));
            buffer = new SoundBuffer(r.pcm(), new AudioFormat(r.sampleRate(), 16, r.channels(), true, false));
            lru.reweigh(key, r.bytes());
            prepared.incrementAndGet();
        } catch (IOException | AudioFormatException | RuntimeException e) {
            entry.failed = true;
            notStatic.add(key.source()); // never try this file as static again
            AcousticArchitect.LOG.warn("Could not prepare static clip {}: {}", located, e.toString());
            buffer = silence();
            lru.remove(key);
        }
        entry.future.complete(buffer);
    }

    private static SoundBuffer silence() {
        return new SoundBuffer(ByteBuffer.allocateDirect(2), new AudioFormat(8000f, 16, 1, true, false));
    }

    /** The location the sound engine will ask for: its {@code sounds/<path>.ogg} form is what {@link #serve} matches. */
    public static ResourceLocation locationOf(StaticClipKey key) {
        return CoreCodec.parseId(StaticClipKey.NAMESPACE + ":" + key.path());
    }

    // ---------------------------------------------------------------------------------------------- engine hook

    /**
     * Answers {@code SoundBufferLibrary#getCompleteBuffer(soundPath)} for our synthetic sounds; null for every other
     * path (vanilla and other mods go through untouched). Never allocates for foreign paths.
     */
    @Nullable
    public CompletableFuture<SoundBuffer> serve(ResourceLocation soundPath) {
        if (!StaticClipKey.NAMESPACE.equals(soundPath.getNamespace())) {
            return null;
        }
        String p = soundPath.getPath();
        if (!p.startsWith("sounds/pcm/") || !p.endsWith(".ogg")) {
            return null;
        }
        served.incrementAndGet();
        Entry e = byPath.get(p.substring("sounds/".length(), p.length() - ".ogg".length()));
        if (e == null) {
            CompletableFuture<SoundBuffer> f = new CompletableFuture<>();
            f.complete(silence()); // evicted before the engine asked: play nothing rather than hang a channel
            return f;
        }
        return e.future;
    }

    // ---------------------------------------------------------------------------------------------- lifecycle

    private void retire(Entry entry) {
        byPath.remove(entry.path, entry);
        synchronized (graveyard) {
            graveyard.add(new Grave(entry, nowTick + GRAVE_DELAY_TICKS));
        }
    }

    /** Client tick: deletes the OpenAL buffers of evicted clips whose delay is over. Allocation-free when idle. */
    public void tick(long tick) {
        nowTick = tick;
        synchronized (graveyard) {
            while (!graveyard.isEmpty() && graveyard.peekFirst().deadline <= tick) {
                discard(graveyard.pollFirst().entry);
            }
        }
    }

    /** Drops every prepared clip; their buffers are deleted after the grace delay (logout, sounds still fading). */
    public void clearSoon() {
        lru.clear();
    }

    /**
     * Drops every prepared clip and deletes their OpenAL buffers now: the sound engine is being reset (resource
     * reload), so nothing is playing.
     */
    public void clearNow() {
        lru.clear();
        headers.clear();
        notStatic.clear();
        synchronized (graveyard) {
            while (!graveyard.isEmpty()) {
                discard(graveyard.pollFirst().entry);
            }
        }
    }

    private static void discard(Entry entry) {
        CompletableFuture<SoundBuffer> f = entry.future;
        if (f.isDone() && !f.isCompletedExceptionally()) {
            f.join().discardAlBuffer(); // an OpenAL buffer exists only once a source has used it; otherwise a no-op
        }
    }

    // ---------------------------------------------------------------------------------------------- diagnostics

    /** How many times the sound engine was answered from this cache (dev smoke test). */
    public long servedCount() {
        return served.get();
    }

    /** How many clips were decoded into buffers so far. */
    public long preparedCount() {
        return prepared.get();
    }

    public int cachedClips() {
        return lru.size();
    }

    public long cachedBytes() {
        return lru.bytes();
    }
}
