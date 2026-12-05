package net.acousticarchitect.client.audio;

import com.mojang.blaze3d.audio.Channel;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.mixin.client.ChannelAccessor;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * The EFX direct filter of a playing sound's OpenAL source: the occlusion low-pass and the zone tone filter folded
 * into one filter (see {@link DirectFilterMix}; OpenAL takes one direct filter per source). OpenAL copies a filter's
 * values into the source when it is attached, so one shared filter object, made once per OpenAL context, serves every
 * source: each update sets its type and gains and attaches it again. Everything here runs on the sound thread
 * (reached through {@code ChannelHandle#execute}) and allocates nothing on success. Without {@code ALC_EXT_EFX} (or
 * after an AL error) it does nothing, logged once: occlusion degrades to the gain duck and tone filters are off.
 */
final class OcclusionFilter {
    private static final int UNKNOWN = 0;
    private static final int AVAILABLE = 1;
    private static final int UNAVAILABLE = 2;

    private static int filter;
    private static volatile int state = UNKNOWN;
    private static volatile boolean resetPending;
    private static volatile String lastResult = "not used";

    private OcclusionFilter() {
    }

    /** Called (on any thread) after the sound engine has made a new OpenAL context: the old filter id died with it. */
    static void onSoundEngineLoaded() {
        resetPending = true;
    }

    /** True once EFX has been detected and works. */
    static boolean isAvailable() {
        return state == AVAILABLE;
    }

    /** Diagnostic text of the last attempt (shown by the dev smoke test and the e2e run). */
    static String lastResult() {
        return lastResult;
    }

    /**
     * Sets the direct filter of the channel's source from the tone key in {@code fx} and an occlusion amount in
     * {@code [0, 1]}, and records what was applied in {@code fx}; sound thread only.
     */
    static void apply(Channel channel, ZoneFxState fx, float occlusion) {
        if (resetPending) {
            resetPending = false;
            filter = 0;
            state = UNKNOWN;
        }
        if (state == UNAVAILABLE) {
            return;
        }
        try {
            if (state == UNKNOWN && !detect()) {
                return;
            }
            int source = ((ChannelAccessor) channel).acoustic_architect$getSource();
            int tone = fx.tonePending;
            ToneFilter.EfxType type = DirectFilterMix.type(tone, occlusion);
            if (type == ToneFilter.EfxType.NONE) {
                AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
                if (check()) {
                    fx.recordFilter(ToneFilter.EfxType.NONE, 1f, 1f);
                    lastResult = "filter cleared";
                }
                return;
            }
            if (filter == 0) {
                filter = EXTEfx.alGenFilters();
            }
            float lf = DirectFilterMix.gainLf(tone);
            float hf = DirectFilterMix.gainHf(tone, occlusion);
            switch (type) {
                case LOWPASS -> {
                    EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
                    EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, 1f);
                    EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, hf);
                    lf = 1f;
                }
                case HIGHPASS -> {
                    EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_HIGHPASS);
                    EXTEfx.alFilterf(filter, EXTEfx.AL_HIGHPASS_GAIN, 1f);
                    EXTEfx.alFilterf(filter, EXTEfx.AL_HIGHPASS_GAINLF, lf);
                    hf = 1f;
                }
                default -> {
                    EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_BANDPASS);
                    EXTEfx.alFilterf(filter, EXTEfx.AL_BANDPASS_GAIN, 1f);
                    EXTEfx.alFilterf(filter, EXTEfx.AL_BANDPASS_GAINLF, lf);
                    EXTEfx.alFilterf(filter, EXTEfx.AL_BANDPASS_GAINHF, hf);
                }
            }
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, filter);
            if (check()) {
                fx.recordFilter(type, lf, hf);
                lastResult = "filter applied";
            }
        } catch (RuntimeException | LinkageError e) {
            disable("EFX unusable: " + e);
        }
    }

    private static boolean check() {
        int err = AL10.alGetError();
        if (err == AL10.AL_NO_ERROR) {
            return true;
        }
        disable("AL error 0x" + Integer.toHexString(err));
        return false;
    }

    private static void disable(String why) {
        state = UNAVAILABLE;
        lastResult = why + ", occlusion is gain-only and tone filters are off";
        AcousticArchitect.LOG.warn("EFX direct filter unavailable ({})", lastResult);
    }

    private static boolean detect() {
        long device = ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext());
        if (device == 0L || !ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")) {
            state = UNAVAILABLE;
            lastResult = "ALC_EXT_EFX not present, occlusion is gain-only and tone filters are off";
            AcousticArchitect.LOG.info("No EFX on this audio device: occlusion is gain-only and tone filters are off");
            return false;
        }
        AL10.alGetError();
        state = AVAILABLE;
        return true;
    }
}
