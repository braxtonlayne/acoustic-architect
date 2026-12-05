package net.acousticarchitect.client.audio;

import com.mojang.blaze3d.audio.Channel;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.mixin.client.ChannelAccessor;
import org.lwjgl.openal.AL10;

/**
 * Sets OpenAL's source cone (AL_CONE_INNER_ANGLE, AL_CONE_OUTER_ANGLE, AL_CONE_OUTER_GAIN, AL_DIRECTION) on a playing
 * sound's source. Runs on the sound thread only (reached through {@code ChannelHandle#execute}). The core OpenAL cone
 * is part of AL 1.0, so there is no extension to probe; the one failure mode is an AL error on these calls, after which
 * {@link #isAvailable()} turns false for the session and every instance falls back to scaling its volume.
 */
final class ConeEffect {
    private static volatile boolean available = true;
    private static volatile String lastResult = "not used";

    private ConeEffect() {
    }

    /** False after an AL error on a cone call: directional sounds then use the volume fallback. */
    static boolean isAvailable() {
        return available;
    }

    static String lastResult() {
        return lastResult;
    }

    /** Applies the cone of {@code cone} and the axis (ax, ay, az) to {@code channel}'s source; sound thread only. */
    static void apply(Channel channel, Directivity cone, float ax, float ay, float az) {
        if (!available) {
            return;
        }
        try {
            int source = ((ChannelAccessor) channel).acoustic_architect$getSource();
            AL10.alGetError();
            AL10.alSourcef(source, AL10.AL_CONE_INNER_ANGLE, cone.innerAngle());
            AL10.alSourcef(source, AL10.AL_CONE_OUTER_ANGLE, cone.outerAngle());
            AL10.alSourcef(source, AL10.AL_CONE_OUTER_GAIN, cone.outerGain());
            AL10.alSource3f(source, AL10.AL_DIRECTION, ax, ay, az);
            int err = AL10.alGetError();
            if (err != AL10.AL_NO_ERROR) {
                available = false;
                lastResult = "AL error 0x" + Integer.toHexString(err) + ", cones use the volume fallback";
                AcousticArchitect.LOG.warn("OpenAL cone failed ({}); directivity falls back to volume scaling", lastResult);
                AL10.alSourcef(source, AL10.AL_CONE_OUTER_GAIN, 1f);
                AL10.alSourcef(source, AL10.AL_CONE_INNER_ANGLE, 360f);
                AL10.alSourcef(source, AL10.AL_CONE_OUTER_ANGLE, 360f);
                AL10.alGetError();
            } else {
                lastResult = "cone applied";
            }
        } catch (RuntimeException | LinkageError e) {
            available = false;
            lastResult = "cone unusable: " + e;
            AcousticArchitect.LOG.warn("OpenAL cone unavailable; directivity falls back to volume scaling", e);
        }
    }
}
