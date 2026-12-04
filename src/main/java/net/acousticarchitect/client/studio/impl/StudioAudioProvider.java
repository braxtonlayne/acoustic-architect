package net.acousticarchitect.client.studio.impl;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.acousticarchitect.client.studio.AudioImporter;
import net.acousticarchitect.client.studio.ClipEditor;
import net.acousticarchitect.client.studio.ClipEditors;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.c2s.RequestLibrary;
import net.acousticarchitect.network.c2s.UploadChunk;
import net.acousticarchitect.network.c2s.UploadInit;
import net.acousticarchitect.network.client.ClientNetState;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;

/**
 * The real {@link ClipEditors.Provider}: owns the importer, the upload state machine and the list of open editors
 * that need a tick (download polling, preview supervision). Client thread only.
 */
public final class StudioAudioProvider implements ClipEditors.Provider {
    private static StudioAudioProvider instance;

    private final ClientUploader uploader;
    private final AudioImporterImpl importer;
    private final ObjectArrayList<ClipEditorImpl> editors = new ObjectArrayList<>();

    private StudioAudioProvider() {
        this.uploader = new ClientUploader(new ClientUploader.Transport() {
            @Override
            public void sendInit(String sha256, int byteSize, AudioFormat format, String displayName) {
                AANetwork.sendToServer(new UploadInit(sha256, byteSize, format, displayName));
            }

            @Override
            public void sendChunk(String sha256, int index, byte[] bytes) {
                AANetwork.sendToServer(new UploadChunk(sha256, index, bytes));
            }
        }, () -> System.nanoTime() / 1_000_000L);
        this.importer = new AudioImporterImpl(Util.ioPool(), Minecraft.getInstance(), ClientNetState::settings, uploader,
                () -> AANetwork.sendToServer(new RequestLibrary()), AudioImporterImpl::chooseFiles);
        ClientNetState.addUploadListener(uploader::onStatus);
    }

    /** Creates the provider and installs it into {@link ClipEditors}. Idempotent. */
    public static synchronized void install() {
        if (instance == null) {
            instance = new StudioAudioProvider();
            ClipEditors.install(instance);
        }
    }

    /** Client tick: drives uploads and open editors. */
    static void tickAll() {
        StudioAudioProvider p = instance;
        if (p != null) {
            p.tick();
        }
    }

    private void tick() {
        uploader.tick();
        for (int i = editors.size() - 1; i >= 0; i--) {
            if (i < editors.size()) {
                editors.get(i).tick();
            }
        }
    }

    void register(ClipEditorImpl editor) {
        editors.add(editor);
    }

    void unregister(ClipEditorImpl editor) {
        editors.remove(editor);
    }

    @Override
    public ClipEditor open(AudioSourceRef source, ClipRange range) {
        return new ClipEditorImpl(source, range, importer, this);
    }

    @Override
    public AudioImporter importer() {
        return importer;
    }
}
