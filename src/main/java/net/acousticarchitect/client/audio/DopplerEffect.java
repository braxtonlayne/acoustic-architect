package net.acousticarchitect.client.audio;

import com.mojang.blaze3d.audio.Channel;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.spatial.Doppler;
import net.acousticarchitect.mixin.client.ChannelAccessor;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

/**
 * Sets AL_VELOCITY on one of the mod's playing sources so OpenAL shifts its pitch (see {@link Doppler}). Runs on the
 * sound thread only (reached through {@code ChannelHandle#execute}).
 *
 * <p>Vanilla never sets a velocity, so its sources and the listener stay at rest and are never shifted: only our
 * sources move. The context-wide AL_DOPPLER_FACTOR (1) and AL_SPEED_OF_SOUND ({@link Doppler#SPEED_OF_SOUND}, blocks
 * as metres) are set once, on the first use; with every vanilla velocity at zero they change nothing for vanilla. The
 * per-zone factor is folded into the velocity. Each channel is a fresh OpenAL source that is deleted when its sound
 * ends, so a velocity never leaks into a later sound. After an AL error {@link #isAvailable()} turns false for the
 * session and instances fall back to multiplying the pitch estimate into their own pitch.
 */
final class DopplerEffect {
    private static volatile boolean available = true;
    private static volatile boolean contextSet;
    private static volatile String lastResult = "not used";

    private DopplerEffect() {
    }

    /** False after an AL error: Doppler sounds then shift their instance pitch instead. */
    static boolean isAvailable() {
        return available;
    }

    static String lastResult() {
        return lastResult;
    }

    /** Sets the source velocity (blocks per second, already relative and scaled) of {@code channel}; sound thread. */
    static void apply(Channel channel, float vx, float vy, float vz) {
        if (!available) {
            return;
        }
        try {
            int source = ((ChannelAccessor) channel).acoustic_architect$getSource();
            AL10.alGetError();
            if (!contextSet) {
                AL10.alDopplerFactor(1f);
                AL11.alSpeedOfSound(Doppler.SPEED_OF_SOUND);
                contextSet = true;
            }
            AL10.alSource3f(source, AL10.AL_VELOCITY, vx, vy, vz);
            int err = AL10.alGetError();
            if (err != AL10.AL_NO_ERROR) {
                available = false;
                lastResult = "AL error 0x" + Integer.toHexString(err) + ", Doppler uses the pitch fallback";
                AcousticArchitect.LOG.warn("OpenAL velocity failed ({}); Doppler falls back to pitch scaling", lastResult);
                AL10.alSource3f(source, AL10.AL_VELOCITY, 0f, 0f, 0f);
                AL10.alGetError();
            } else {
                lastResult = "velocity applied";
            }
        } catch (RuntimeException | LinkageError e) {
            available = false;
            lastResult = "velocity unusable: " + e;
            AcousticArchitect.LOG.warn("OpenAL velocity unavailable; Doppler falls back to pitch scaling", e);
        }
    }
}
