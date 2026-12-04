package net.acousticarchitect.client.studio.impl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

/** Fixture loading for the studio tests. */
final class Fixtures {
    static final String STEREO_OGG = "tone_stereo_44k.ogg";
    static final String SWEEP_OGG = "sweep_mono_22k.ogg";
    static final String LONG_OGG = "long_mono_8s.ogg";
    static final String STEREO_WAV = "tone_stereo_44k.wav";
    static final String MONO_WAV = "tone_mono_22k.wav";

    private Fixtures() {
    }

    static byte[] bytes(String name) {
        try (InputStream in = Fixtures.class.getResourceAsStream("/fixtures/" + name)) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A memAlloc'd direct copy; the caller (or an owning stream) frees it. */
    static ByteBuffer direct(byte[] b) {
        ByteBuffer buf = MemoryUtil.memAlloc(b.length);
        buf.put(b).flip();
        return buf;
    }
}
