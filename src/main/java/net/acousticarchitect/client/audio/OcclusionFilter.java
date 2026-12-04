package net.acousticarchitect.client.audio;

import com.mojang.blaze3d.audio.Channel;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.mixin.client.ChannelAccessor;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * Applies the occlusion low-pass to a playing sound's OpenAL source through the EFX extension. Everything here runs
 * on the sound thread (it is reached through {@code ChannelHandle#execute}). Without {@code ALC_EXT_EFX} (or after an
 * AL error) it does nothing and occlusion degrades to the gain duck.
 */
final class OcclusionFilter {
    private static final int UNKNOWN = 0;
    private static final int AVAILABLE = 1;
    private static final int UNAVAILABLE = 2;
    /** High-frequency gain at full occlusion. */
    private static final float MUFFLED_GAIN_HF = 0.12f;

    private static volatile int state = UNKNOWN;
    private static volatile String lastResult = "not used";

    private OcclusionFilter() {
    }

    /** True once EFX has been detected and works. */
    static boolean isAvailable() {
        return state == AVAILABLE;
    }

    /** Diagnostic text of the last attempt (shown by the dev smoke test). */
    static String lastResult() {
        return lastResult;
    }

    /** Sets the filter of {@code inst}'s source for an occlusion amount in {@code [0, 1]}; sound thread only. */
    static void apply(Channel channel, AcousticSoundInstance inst, float amount) {
        if (state == UNAVAILABLE) {
            return;
        }
        try {
            if (state == UNKNOWN && !detect()) {
                return;
            }
            int source = ((ChannelAccessor) channel).acoustic_architect$getSource();
            if (amount <= 0f) {
                if (inst.alFilter != 0) {
                    AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
                }
                lastResult = "filter cleared";
                return;
            }
            if (inst.alFilter == 0) {
                inst.alFilter = EXTEfx.alGenFilters();
                EXTEfx.alFilteri(inst.alFilter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            }
            float hf = 1f - (1f - MUFFLED_GAIN_HF) * amount;
            EXTEfx.alFilterf(inst.alFilter, EXTEfx.AL_LOWPASS_GAIN, 1f);
            EXTEfx.alFilterf(inst.alFilter, EXTEfx.AL_LOWPASS_GAINHF, hf);
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, inst.alFilter);
            int err = AL10.alGetError();
            if (err != AL10.AL_NO_ERROR) {
                state = UNAVAILABLE;
                lastResult = "AL error 0x" + Integer.toHexString(err) + ", occlusion is gain-only";
                AcousticArchitect.LOG.warn("EFX low-pass failed ({}); occlusion falls back to gain ducking", lastResult);
            } else {
                lastResult = "low-pass applied, gainHF=" + hf;
            }
        } catch (RuntimeException | LinkageError e) {
            state = UNAVAILABLE;
            lastResult = "EFX unusable: " + e;
            AcousticArchitect.LOG.warn("EFX low-pass unavailable; occlusion falls back to gain ducking", e);
        }
    }

    /** Deletes the instance's filter object; sound thread (called when its stream closes). */
    static void release(AcousticSoundInstance inst) {
        int filter = inst.alFilter;
        if (filter != 0) {
            inst.alFilter = 0;
            if (state == AVAILABLE) {
                try {
                    EXTEfx.alDeleteFilters(filter);
                } catch (RuntimeException | LinkageError e) {
                    state = UNAVAILABLE;
                }
            }
        }
    }

    private static boolean detect() {
        long device = ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext());
        if (device == 0L || !ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")) {
            state = UNAVAILABLE;
            lastResult = "ALC_EXT_EFX not present, occlusion is gain-only";
            return false;
        }
        AL10.alGetError();
        state = AVAILABLE;
        return true;
    }
}
