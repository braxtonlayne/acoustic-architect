package net.acousticarchitect.client.ui.preview;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.acousticarchitect.client.studio.AudioImporter;
import net.acousticarchitect.client.studio.ClipEditor;
import net.acousticarchitect.client.studio.ClipEditors;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;

/**
 * Dev-only stand-in for the Studio's audio implementation, so {@code AcousticStudioScreen} can be looked at (and
 * screenshotted) in a build that has no real {@link ClipEditors.Provider}: every clip is the made-up
 * {@link SyntheticWaveformModel}, playback is simulated, and "bake" and "import" only act out their progress.
 * Installed by {@link UiPreviewHooks} only when the game runs with {@code -Dacoustic_architect.uiPreview=true} and
 * only if nothing real is installed.
 */
final class PreviewClipEditors implements ClipEditors.Provider {
    private static final long LOAD_MILLIS = 350L, BAKE_MILLIS = 1600L;
    private int serial;

    /** Installs the stand-in unless a provider is already there. Returns true if it installed itself. */
    static boolean installIfMissing() {
        try {
            ClipEditors.importer();
            return false;
        } catch (IllegalStateException e) {
            ClipEditors.install(new PreviewClipEditors());
            return true;
        }
    }

    @Override
    public ClipEditor open(AudioSourceRef source, ClipRange range) {
        return new Editor(source, range);
    }

    @Override
    public AudioImporter importer() {
        return new Importer();
    }

    private AudioSourceRef.Custom madeUpClip(String name) {
        String sha = String.format(Locale.ROOT, "%064x", 0xA11CE000L + ++serial);
        return new AudioSourceRef.Custom(sha, name, AudioFormat.OGG, 44100, 2, 44100L * 12);
    }

    private static Executor clientThreadAfter(long millis) {
        Executor delayed = CompletableFuture.delayedExecutor(millis, TimeUnit.MILLISECONDS);
        return task -> delayed.execute(() -> Minecraft.getInstance().execute(task));
    }

    private final class Editor implements ClipEditor {
        private final SyntheticWaveformModel model = new SyntheticWaveformModel();
        private final AudioSourceRef source;
        private final long openedAt = Util.getMillis();
        private float gainDb;
        private int edgeFadeMs;
        private long bakeStartedAt = -1L;

        Editor(AudioSourceRef source, ClipRange range) {
            this.source = source;
            this.gainDb = range.normalizeGainDb();
            this.edgeFadeMs = range.edgeFadeMs();
            if (!range.equals(ClipRange.FULL)) {
                long total = model.totalFrames();
                long end = range.effectiveEnd(total);
                model.setEndFrame(end);
                model.setStartFrame(Math.min(range.startSample(), end - 1));
                model.setLoopFrame(Math.min(range.effectiveLoopStart(), end - 1));
            }
        }

        private boolean loaded() {
            return Util.getMillis() - openedAt >= LOAD_MILLIS;
        }

        @Override
        public AudioSourceRef source() {
            return source;
        }

        @Override
        public LoadState state() {
            return loaded() ? LoadState.READY : LoadState.LOADING;
        }

        @Nullable
        @Override
        public String errorKey() {
            return null;
        }

        @Override
        public ClipRange range() {
            long end = model.endFrame() >= model.totalFrames() ? -1L : model.endFrame();
            return new ClipRange(model.startFrame(), end, model.loopFrame(), gainDb, edgeFadeMs);
        }

        @Override
        public void playSelection() {
            model.playSelection();
        }

        @Override
        public void testLoopTransition() {
            model.testLoop();
        }

        @Override
        public void stop() {
            model.stop();
        }

        @Override
        public void normalize() {
            gainDb = 3.2f;
        }

        @Override
        public float normalizeGainDb() {
            return gainDb;
        }

        @Override
        public CompletableFuture<Baked> bakeSlice() {
            bakeStartedAt = Util.getMillis();
            long length = model.endFrame() - model.startFrame();
            String name = source instanceof AudioSourceRef.Custom c ? c.displayName()
                    : ((AudioSourceRef.Vanilla) source).location().getPath();
            AudioSourceRef.Custom made = madeUpClip(name + " (slice)");
            AudioSourceRef.Custom baked = new AudioSourceRef.Custom(made.sha256(), made.displayName(), made.format(),
                    model.sampleRate(), model.channels(), length);
            ClipRange residual = new ClipRange(0L, -1L, Math.max(0L, model.loopFrame() - model.startFrame()), 0f, 5);
            return CompletableFuture.supplyAsync(() -> {
                bakeStartedAt = -1L;
                return new Baked(baked, residual);
            }, clientThreadAfter(BAKE_MILLIS));
        }

        @Override
        public float bakeProgress() {
            return bakeStartedAt < 0L ? -1f
                    : Math.min(1f, (Util.getMillis() - bakeStartedAt) / (float) BAKE_MILLIS);
        }

        @Override
        public void close() {
            model.stop();
        }

        // ---- WaveformModel: the made-up clip, hidden until the pretend load is over ----

        @Override
        public int sampleRate() {
            return model.sampleRate();
        }

        @Override
        public long totalFrames() {
            return loaded() ? model.totalFrames() : 0L;
        }

        @Override
        public int channels() {
            return model.channels();
        }

        @Override
        public void requestPeaks(long from, long to, int buckets) {
            model.requestPeaks(from, to, buckets);
        }

        @Nullable
        @Override
        public float[] peaks() {
            return model.peaks();
        }

        @Override
        public long peaksFrom() {
            return model.peaksFrom();
        }

        @Override
        public long peaksTo() {
            return model.peaksTo();
        }

        @Override
        public int peaksVersion() {
            return model.peaksVersion();
        }

        @Override
        public long startFrame() {
            return model.startFrame();
        }

        @Override
        public long loopFrame() {
            return model.loopFrame();
        }

        @Override
        public long endFrame() {
            return model.endFrame();
        }

        @Override
        public void setStartFrame(long frame) {
            model.setStartFrame(frame);
        }

        @Override
        public void setLoopFrame(long frame) {
            model.setLoopFrame(frame);
        }

        @Override
        public void setEndFrame(long frame) {
            model.setEndFrame(frame);
        }

        @Override
        public long playheadFrame() {
            // Called once a frame by the waveform view: the made-up clip advances its pretend playback here.
            model.update();
            return model.playheadFrame();
        }

        @Override
        public void seek(long frame) {
            model.seek(frame);
        }

        @Override
        public boolean isPlaying() {
            return model.isPlaying();
        }
    }

    private final class Importer implements AudioImporter {
        @Override
        public void openFileDialog(Consumer<Progress> listener) {
            act("Chosen File.ogg", listener, 0L);
        }

        @Override
        public void importFiles(List<Path> files, Consumer<Progress> listener) {
            long delay = 0L;
            for (Path file : files) {
                act(String.valueOf(file.getFileName()), listener, delay);
                delay += 250L;
            }
        }

        /** Acts out one import: read, hash, upload in three steps, done (or failed for anything but ogg/wav). */
        private void act(String fileName, Consumer<Progress> listener, long delay) {
            String lower = fileName.toLowerCase(Locale.ROOT);
            step(listener, delay, new Progress(fileName, Stage.READING, -1f, null, List.of(), null));
            if (!lower.endsWith(".ogg") && !lower.endsWith(".wav")) {
                step(listener, delay + 300L, new Progress(fileName, Stage.FAILED, -1f,
                        "screen.acoustic_architect.import.unsupported", List.of(fileName), null));
                return;
            }
            step(listener, delay + 300L, new Progress(fileName, Stage.HASHING, -1f, null, List.of(), null));
            for (int i = 0; i <= 4; i++) {
                step(listener, delay + 600L + i * 350L,
                        new Progress(fileName, Stage.UPLOADING, i / 4f, null, List.of(), null));
            }
            int dot = fileName.lastIndexOf('.');
            AudioSourceRef.Custom result = madeUpClip(fileName.substring(0, dot));
            step(listener, delay + 2300L, new Progress(fileName, Stage.DONE, -1f, null, List.of(), result));
        }

        private void step(Consumer<Progress> listener, long delay, Progress progress) {
            clientThreadAfter(delay).execute(() -> listener.accept(progress));
        }

        @Override
        public boolean uploadsAllowed() {
            return true;
        }

        @Nullable
        @Override
        public String uploadsUnavailableKey() {
            return null;
        }
    }
}
