package net.acousticarchitect.client.studio.impl;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.audio.AudioFormatException;
import net.acousticarchitect.audio.ClipSpec;
import net.acousticarchitect.audio.ClippedVorbisStream;
import net.acousticarchitect.audio.Gain;
import net.acousticarchitect.audio.PcmClip;
import net.acousticarchitect.audio.PeakExtractor;
import net.acousticarchitect.audio.VorbisDecoder;
import net.acousticarchitect.audio.WavReader;
import net.acousticarchitect.client.AudioFetcher;
import net.acousticarchitect.client.audio.AcousticMixer;
import net.acousticarchitect.client.audio.AcousticSoundInstance;
import net.acousticarchitect.client.audio.CueSource;
import net.acousticarchitect.client.audio.PcmAudioStream;
import net.acousticarchitect.client.studio.ClipEditor;
import net.acousticarchitect.client.studio.StudioException;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import org.lwjgl.system.MemoryUtil;

/**
 * The Studio's {@link ClipEditor}: loads one clip (vanilla resource or custom file, downloading it first if needed),
 * keeps its compressed bytes in a native buffer (Ogg) or its decoded samples (WAV), and does peaks, normalize, preview
 * and Bake Trim off the client thread. Everything the {@link net.acousticarchitect.client.ui.WaveformModel} getters
 * return is a plain field written on the client thread; workers publish through {@code Minecraft#execute}.
 */
final class ClipEditorImpl implements ClipEditor {
    static final String ERR_MISSING = "error.acoustic_architect.studio_audio_missing";
    static final String ERR_UNREADABLE = "error.acoustic_architect.studio_audio_unreadable";
    static final String ERR_DOWNLOAD = "error.acoustic_architect.studio_download_failed";
    static final String ERR_NOT_READY = "error.acoustic_architect.studio_not_ready";

    private static final UUID PREVIEW_ID = new UUID(0xAA570D10L, 1L);
    /** The loop-transition test starts this long before End. */
    private static final int LOOP_TEST_SECONDS = 2;
    /** A custom download that has not finished after this long is given up. */
    private static final long DOWNLOAD_TIMEOUT_MILLIS = 180_000L;
    private static final int DOWNLOAD_NUDGE_TICKS = 40;
    private static final float BAKE_PREP_SHARE = 0.15f;

    private enum Seam { NONE, WAIT_INTRO_END, WAIT_DELAY }

    /** What the worker found in the file. */
    private record Loaded(@Nullable RefBuffer ogg, @Nullable PcmClip wav, int rate, int channels, long frames) {
    }

    private final AudioSourceRef source;
    private final ClipRange initialRange;
    private final AudioImporterImpl importer;
    private final StudioAudioProvider owner;
    private final Executor client = Minecraft.getInstance();

    private LoadState state = LoadState.LOADING;
    @Nullable
    private String errorKey;
    private volatile boolean closed;
    private long downloadStartedAt;
    private int downloadTicks;

    private int sampleRate;
    private int channels = 1;
    private long total;
    @Nullable
    private Handles handles;
    @Nullable
    private RefBuffer ogg;
    @Nullable
    private PcmClip wav;
    @Nullable
    private ResourceLocation vanillaFile;
    private float gainDb;

    private final LatestOnly peakJobs = new LatestOnly();
    private final LatestOnly normalizeJobs = new LatestOnly();
    @Nullable
    private float[] peaks;
    private long peaksFrom;
    private long peaksTo;
    private int peaksVersion;
    private boolean hasPendingPeaks;
    private long pendingFrom;
    private long pendingTo;
    private int pendingBuckets;

    @Nullable
    private AcousticSoundInstance inst;
    private boolean playing;
    private long parked;
    private long stageStart;
    private long stageEnd;
    private long stageLoop;
    private boolean stageLooping;
    private Seam seam = Seam.NONE;
    private long seamAt;
    @Nullable
    private CompletableFuture<Baked> bake;
    private float bakeProgress = -1f;

    ClipEditorImpl(AudioSourceRef source, ClipRange range, AudioImporterImpl importer, StudioAudioProvider owner) {
        this.source = source;
        this.initialRange = range;
        this.importer = importer;
        this.owner = owner;
        owner.register(this);
        if (source instanceof AudioSourceRef.Custom custom) {
            beginCustom(custom);
        } else {
            beginVanilla((AudioSourceRef.Vanilla) source);
        }
    }

    // ------------------------------------------------------------------------------------------------ loading

    private void beginVanilla(AudioSourceRef.Vanilla ref) {
        ResourceLocation id = ref.location();
        ResourceLocation file;
        WeighedSoundEvents event = Minecraft.getInstance().getSoundManager().getSoundEvent(id);
        if (event != null) {
            Sound sound = event.getSound(RandomSource.create());
            if (sound == SoundManager.EMPTY_SOUND || sound == SoundManager.INTENTIONALLY_EMPTY_SOUND) {
                fail(ERR_MISSING);
                return;
            }
            file = sound.getPath();
        } else {
            file = id.getPath().endsWith(".ogg") ? id : id.withPrefix("sounds/").withSuffix(".ogg");
        }
        vanillaFile = file;
        loadBytes(() -> {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(file);
            if (res.isEmpty()) {
                throw new StudioException(ERR_MISSING, file.toString());
            }
            try (InputStream in = res.get().open()) {
                return in.readAllBytes();
            }
        });
    }

    private void beginCustom(AudioSourceRef.Custom custom) {
        downloadStartedAt = System.nanoTime() / 1_000_000L;
        try {
            AudioFetcher fetcher = AudioFetcher.get();
            Optional<Path> cached = fetcher.cached(custom.sha256());
            if (cached.isPresent()) {
                loadFile(cached.get());
                return;
            }
            state = LoadState.DOWNLOADING;
            fetcher.request(custom.sha256());
        } catch (IllegalStateException e) {
            fail(ERR_DOWNLOAD);
        }
    }

    /** Once per client tick (from {@link StudioAudioProvider}). Cheap when nothing is going on. */
    void tick() {
        if (closed) {
            return;
        }
        if (state == LoadState.DOWNLOADING) {
            pollDownload();
        }
        if (seam != Seam.NONE || inst != null) {
            tickPlayback();
        }
    }

    private void pollDownload() {
        String sha = ((AudioSourceRef.Custom) source).sha256();
        try {
            AudioFetcher fetcher = AudioFetcher.get();
            Optional<Path> cached = fetcher.cached(sha);
            if (cached.isPresent()) {
                state = LoadState.LOADING;
                loadFile(cached.get());
                return;
            }
            if (System.nanoTime() / 1_000_000L - downloadStartedAt > DOWNLOAD_TIMEOUT_MILLIS) {
                fail(ERR_DOWNLOAD);
                return;
            }
            if (!fetcher.isDownloading(sha)) {
                fetcher.request(sha);
                if (!fetcher.isDownloading(sha)) {
                    fail(ERR_DOWNLOAD);
                }
            } else if (++downloadTicks % DOWNLOAD_NUDGE_TICKS == 0) {
                fetcher.request(sha); // lets the fetcher restart a stalled download
            }
        } catch (IllegalStateException e) {
            fail(ERR_DOWNLOAD);
        }
    }

    private void loadFile(Path file) {
        loadBytes(() -> Files.readAllBytes(file));
    }

    /** Reads the bytes and the header on the IO pool, then publishes on the client thread. */
    private void loadBytes(Callable<byte[]> reader) {
        Util.ioPool().execute(() -> {
            Loaded loaded = null;
            String error = null;
            try {
                loaded = decodeHeader(reader.call());
            } catch (StudioException e) {
                error = e.translationKey();
            } catch (Exception e) {
                AcousticArchitect.LOG.warn("Studio could not load {}: {}", source, e.toString());
                error = ERR_UNREADABLE;
            }
            Loaded result = loaded;
            String err = error;
            client.execute(() -> {
                if (result == null) {
                    fail(err == null ? ERR_UNREADABLE : err);
                } else {
                    onLoaded(result);
                }
            });
        });
    }

    private static Loaded decodeHeader(byte[] bytes) throws AudioFormatException {
        if (bytes.length >= 4 && bytes[0] == 'O' && bytes[1] == 'g' && bytes[2] == 'g' && bytes[3] == 'S') {
            ByteBuffer direct = MemoryUtil.memAlloc(bytes.length);
            direct.put(bytes).flip();
            try {
                VorbisDecoder.VorbisInfo info = VorbisDecoder.probe(direct);
                return new Loaded(new RefBuffer(direct), null, info.sampleRate(), info.channels(), info.totalFrames());
            } catch (AudioFormatException | RuntimeException e) {
                MemoryUtil.memFree(direct);
                throw e;
            }
        }
        PcmClip clip = WavReader.read(bytes);
        return new Loaded(null, clip, clip.sampleRate(), clip.channels(), clip.frames());
    }

    private void onLoaded(Loaded l) {
        if (closed || l.frames() < 1) {
            if (l.ogg() != null) {
                l.ogg().close();
            }
            if (!closed) {
                fail(ERR_UNREADABLE);
            }
            return;
        }
        ogg = l.ogg();
        wav = l.wav();
        sampleRate = l.rate();
        channels = l.channels();
        total = l.frames();
        handles = new Handles(total, sampleRate, initialRange);
        gainDb = Math.max(-24f, Math.min(24f, initialRange.normalizeGainDb()));
        parked = handles.start();
        state = LoadState.READY;
        if (hasPendingPeaks) {
            hasPendingPeaks = false;
            submitPeaks(pendingFrom, pendingTo, pendingBuckets);
        }
    }

    private void fail(String key) {
        state = LoadState.FAILED;
        errorKey = key;
    }

    // ------------------------------------------------------------------------------------------ the model

    @Override
    public AudioSourceRef source() {
        return source;
    }

    @Override
    public LoadState state() {
        return state;
    }

    @Nullable
    @Override
    public String errorKey() {
        return errorKey;
    }

    @Override
    public int sampleRate() {
        return sampleRate;
    }

    @Override
    public long totalFrames() {
        return total;
    }

    @Override
    public int channels() {
        return channels;
    }

    @Override
    public void requestPeaks(long from, long to, int buckets) {
        if (closed) {
            return;
        }
        if (state != LoadState.READY) {
            hasPendingPeaks = state != LoadState.FAILED;
            pendingFrom = from;
            pendingTo = to;
            pendingBuckets = buckets;
            return;
        }
        submitPeaks(from, to, buckets);
    }

    private void submitPeaks(long from, long to, int buckets) {
        long lo = Math.max(0L, Math.min(from, total));
        long hi = Math.max(lo, Math.min(to, total));
        int n = Math.max(1, Math.min(buckets, PeakExtractor.MAX_BUCKETS));
        long id = peakJobs.next();
        if (hi <= lo) {
            return;
        }
        BooleanSupplier cancelled = peakJobs.cancelled(id, () -> closed);
        RefBuffer buf = ogg;
        PcmClip clip = wav;
        Util.backgroundExecutor().execute(() -> {
            float[] result;
            try {
                result = extractPeaks(buf, clip, lo, hi, n, cancelled);
            } catch (CancellationException e) {
                return;
            } catch (AudioFormatException | RuntimeException e) {
                AcousticArchitect.LOG.warn("Studio peak extraction failed: {}", e.toString());
                return;
            }
            if (result == null) {
                return;
            }
            client.execute(() -> {
                if (peakJobs.isCurrent(id) && !closed) {
                    peaks = result;
                    peaksFrom = lo;
                    peaksTo = hi;
                    peaksVersion++;
                }
            });
        });
    }

    @Nullable
    private static float[] extractPeaks(@Nullable RefBuffer buf, @Nullable PcmClip clip, long from, long to,
                                        int buckets, BooleanSupplier cancelled) throws AudioFormatException {
        if (clip != null) {
            return PeakExtractor.extract(clip, from, to, buckets, cancelled);
        }
        ByteBuffer b = buf == null ? null : buf.acquire();
        if (b == null) {
            return null;
        }
        try {
            return PeakExtractor.extract(b, from, to, buckets, cancelled);
        } finally {
            buf.release();
        }
    }

    @Nullable
    @Override
    public float[] peaks() {
        return peaks;
    }

    @Override
    public long peaksFrom() {
        return peaksFrom;
    }

    @Override
    public long peaksTo() {
        return peaksTo;
    }

    @Override
    public int peaksVersion() {
        return peaksVersion;
    }

    @Override
    public long startFrame() {
        Handles h = handles;
        return h == null ? 0L : h.start();
    }

    @Override
    public long loopFrame() {
        Handles h = handles;
        return h == null ? 0L : h.loop();
    }

    @Override
    public long endFrame() {
        Handles h = handles;
        return h == null ? total : h.end();
    }

    @Override
    public void setStartFrame(long frame) {
        Handles h = handles;
        if (h != null) {
            h.setStart(frame);
        }
    }

    @Override
    public void setLoopFrame(long frame) {
        Handles h = handles;
        if (h != null) {
            h.setLoop(frame);
        }
    }

    @Override
    public void setEndFrame(long frame) {
        Handles h = handles;
        if (h != null) {
            h.setEnd(frame);
        }
    }

    @Override
    public ClipRange range() {
        Handles h = handles;
        return h == null ? initialRange : h.toRange(gainDb);
    }

    @Override
    public float normalizeGainDb() {
        return gainDb;
    }

    // ------------------------------------------------------------------------------------------ transport

    @Override
    public void playSelection() {
        Handles h = handles;
        if (h == null || closed) {
            return;
        }
        long pos = playheadFrame();
        long from = pos >= h.start() && pos < h.end() ? pos : h.start();
        halt();
        if (!launch(from, h.end(), from, false, h.edgeFadeMs())) {
            parked = from;
        }
    }

    @Override
    public void testLoopTransition() {
        Handles h = handles;
        if (h == null || closed) {
            return;
        }
        long from = Math.max(h.start(), h.end() - (long) LOOP_TEST_SECONDS * sampleRate);
        halt();
        if (h.loop() >= from) {
            // the loop point lies inside the played tail: one stream does intro and loop exactly
            if (!launch(from, h.end(), h.loop(), true, 0)) {
                parked = from;
            }
        } else if (launch(from, h.end(), h.loop(), false, 0)) {
            seam = Seam.WAIT_INTRO_END;
        } else {
            parked = from;
        }
    }

    @Override
    public void stop() {
        halt();
    }

    @Override
    public long playheadFrame() {
        return inst != null ? currentPosition() : parked;
    }

    @Override
    public void seek(long frame) {
        Handles h = handles;
        if (h == null) {
            return;
        }
        long f = Math.max(0L, Math.min(frame, total));
        boolean wasPlaying = playing;
        halt();
        parked = f;
        if (wasPlaying && f >= h.start() && f < h.end() && !launch(f, h.end(), f, false, h.edgeFadeMs())) {
            parked = f;
        }
    }

    @Override
    public boolean isPlaying() {
        return playing;
    }

    /** Starts one preview stream. Plays {@code from -> end}, then loops {@code loopTo -> end} when {@code loop}. */
    private boolean launch(long from, long end, long loopTo, boolean loop, int fadeMs) {
        ClipRange range = new ClipRange(from, end >= total ? -1L : end, loopTo, gainDb, fadeMs);
        AcousticSoundInstance started;
        try {
            started = AcousticMixer.get().playPreview(previewSource(range), 0, loop, 0.0, 0.0, 0.0);
        } catch (IllegalStateException e) {
            started = null;
        }
        if (started == null) {
            return false;
        }
        inst = started;
        playing = true;
        stageStart = from;
        stageEnd = end;
        stageLoop = loopTo;
        stageLooping = loop;
        return true;
    }

    private CueSource previewSource(ClipRange range) {
        AudioSourceRef ref = vanillaFile != null ? new AudioSourceRef.Vanilla(vanillaFile) : source;
        SoundCueProfile cue = new SoundCueProfile("Studio preview", List.of(new CueClip(ref, range)),
                PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
        return new CueSource(this, PREVIEW_ID, PREVIEW_ID, "Studio", "Studio preview", false, Channel.SFX, 0, 0, 0,
                false, SpatialMode.UI_2D, 16f, false, cue, Conditions.ALWAYS, false, false, false, 0.0, 0.0, 0.0);
    }

    /** Stops whatever is playing and parks the playhead where it was. */
    private void halt() {
        AcousticSoundInstance i = inst;
        if (i != null) {
            parked = currentPosition();
            inst = null;
            i.stopNow();
        }
        seam = Seam.NONE;
        playing = false;
    }

    private long currentPosition() {
        AcousticSoundInstance i = inst;
        PcmAudioStream stream = i == null ? null : i.pcmStream();
        long played = stream == null ? 0L : PlayMap.playedFrames(stream.bytesStreamed(), channels);
        return PlayMap.position(stageStart, stageEnd, stageLoop, stageLooping, played);
    }

    private void tickPlayback() {
        AcousticSoundInstance i = inst;
        if (i == null) {
            playing = false;
            seam = Seam.NONE;
            return;
        }
        if (seam == Seam.WAIT_INTRO_END) {
            PcmAudioStream stream = i.pcmStream();
            if (stream != null && stream.isEof()) {
                seamAt = System.nanoTime() / 1_000_000L + PlayMap.seamDelayMillis(sampleRate, channels);
                seam = Seam.WAIT_DELAY;
            }
            return;
        }
        if (seam == Seam.WAIT_DELAY) {
            if (System.nanoTime() / 1_000_000L >= seamAt) {
                seam = Seam.NONE;
                long loop = stageLoop;
                long end = stageEnd;
                // the intro keeps playing out its queued audio while the loop stream starts
                if (!launch(loop, end, loop, true, 0)) {
                    inst = null;
                    playing = false;
                    parked = end;
                }
            }
            return;
        }
        if (i.isStopped() || i.hasFailed() || !Minecraft.getInstance().getSoundManager().isActive(i)) {
            parked = i.hasFailed() ? stageStart : (stageLooping ? currentPosition() : stageEnd);
            inst = null;
            playing = false;
        }
    }

    // ------------------------------------------------------------------------------------------ normalize

    @Override
    public void normalize() {
        Handles h = handles;
        if (h == null || closed) {
            return;
        }
        long from = h.start();
        long to = h.end();
        long id = normalizeJobs.next();
        BooleanSupplier cancelled = normalizeJobs.cancelled(id, () -> closed);
        RefBuffer buf = ogg;
        PcmClip clip = wav;
        Util.backgroundExecutor().execute(() -> {
            float peak;
            try {
                peak = measurePeak(buf, clip, from, to, cancelled);
            } catch (CancellationException e) {
                return;
            } catch (AudioFormatException | RuntimeException e) {
                AcousticArchitect.LOG.warn("Studio normalize failed: {}", e.toString());
                return;
            }
            float db = Math.max(-24f, Math.min(24f, Gain.normalizeGainDb(peak, Gain.DEFAULT_TARGET_DBFS)));
            client.execute(() -> {
                if (normalizeJobs.isCurrent(id) && !closed) {
                    gainDb = db;
                }
            });
        });
    }

    private static float measurePeak(@Nullable RefBuffer buf, @Nullable PcmClip clip, long from, long to,
                                     BooleanSupplier cancelled) throws AudioFormatException {
        if (clip != null) {
            return Gain.peakOf(clip, from, to);
        }
        ByteBuffer b = buf == null ? null : buf.acquire();
        if (b == null) {
            throw new CancellationException("editor closed");
        }
        try (ClippedVorbisStream s = ClippedVorbisStream.open(b, false, ClipSpec.range(from, to))) {
            int ch = s.channels();
            float[] chunk = new float[8192 * ch];
            float peak = 0f;
            long remaining = to - from;
            while (remaining > 0) {
                if (cancelled.getAsBoolean()) {
                    throw new CancellationException("normalize cancelled");
                }
                int n = s.read(chunk, (int) Math.min(8192L, remaining));
                if (n <= 0) {
                    break;
                }
                peak = Math.max(peak, Gain.peakOf(chunk, 0, n * ch));
                remaining -= n;
            }
            return peak;
        } finally {
            buf.release();
        }
    }

    // ------------------------------------------------------------------------------------------ bake

    @Override
    public CompletableFuture<Baked> bakeSlice() {
        CompletableFuture<Baked> running = bake;
        if (running != null) {
            return running;
        }
        CompletableFuture<Baked> future = new CompletableFuture<>();
        Handles h = handles;
        if (h == null || closed) {
            future.completeExceptionally(new StudioException(ERR_NOT_READY));
            return future;
        }
        String blocked = importer.uploadsUnavailableKey();
        if (blocked != null) {
            future.completeExceptionally(new StudioException(blocked));
            return future;
        }
        long start = h.start();
        long end = h.end();
        long loop = h.loop();
        float gain = gainDb;
        long maxBytes = importer.maxFileBytes();
        String name = bakedName();
        RefBuffer buf = ogg;
        PcmClip clip = wav;
        bake = future;
        bakeProgress = 0f;
        Util.backgroundExecutor().execute(() -> {
            Baker.Result baked;
            ImportPipeline.Prepared prepared;
            try {
                baked = clip != null ? Baker.bakeWav(clip, start, end, loop, gain)
                        : Baker.bakeOgg(copyOf(buf), start, end, loop, gain);
                prepared = ImportPipeline.prepare(baked.file(), name + "." + baked.format().extension(), maxBytes);
            } catch (StudioException e) {
                client.execute(() -> finishBake(future, null, e));
                return;
            } catch (AudioFormatException | RuntimeException e) {
                client.execute(() -> finishBake(future, null,
                        new StudioException(ERR_UNREADABLE, List.of(String.valueOf(e.getMessage())), e)));
                return;
            }
            ClipRange residual = baked.residual();
            ImportPipeline.Prepared file = prepared;
            client.execute(() -> {
                bakeProgress = BAKE_PREP_SHARE;
                importer.upload(file, new ClientUploader.Callbacks() {
                    @Override
                    public void progress(float fraction) {
                        bakeProgress = BAKE_PREP_SHARE + (1f - BAKE_PREP_SHARE) * fraction;
                    }

                    @Override
                    public void done() {
                        finishBake(future, new Baked(file.toSource(), residual), null);
                    }

                    @Override
                    public void failed(String reasonKey) {
                        finishBake(future, null, new StudioException(reasonKey));
                    }
                });
            });
        });
        return future;
    }

    /** The compressed file as a heap array, for the page slicer. */
    private static byte[] copyOf(@Nullable RefBuffer buf) {
        ByteBuffer b = buf == null ? null : buf.acquire();
        if (b == null) {
            throw new StudioException(ERR_NOT_READY);
        }
        try {
            byte[] out = new byte[b.remaining()];
            b.get(out);
            return out;
        } finally {
            buf.release();
        }
    }

    private void finishBake(CompletableFuture<Baked> future, @Nullable Baked result, @Nullable StudioException error) {
        if (bake == future) {
            bake = null;
            bakeProgress = -1f;
        }
        if (result != null) {
            future.complete(result);
        } else {
            future.completeExceptionally(error);
        }
    }

    private String bakedName() {
        String base;
        if (source instanceof AudioSourceRef.Custom c) {
            base = c.displayName();
        } else {
            String path = ((AudioSourceRef.Vanilla) source).location().getPath();
            int slash = path.lastIndexOf('/');
            base = slash >= 0 ? path.substring(slash + 1) : path;
            if (base.endsWith(".ogg")) {
                base = base.substring(0, base.length() - 4);
            }
        }
        return CoreCodec.truncate(base, AudioSourceRef.MAX_NAME - " (trim)".length()) + " (trim)";
    }

    @Override
    public float bakeProgress() {
        return bakeProgress;
    }

    // ------------------------------------------------------------------------------------------ close

    @Override
    public void close() {
        if (closed) {
            return;
        }
        halt();
        closed = true;
        peakJobs.cancelAll();
        normalizeJobs.cancelAll();
        owner.unregister(this);
        RefBuffer buf = ogg;
        ogg = null;
        wav = null;
        if (buf != null) {
            buf.close();
        }
    }
}
