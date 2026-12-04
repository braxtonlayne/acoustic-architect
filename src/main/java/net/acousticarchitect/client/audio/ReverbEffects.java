package net.acousticarchitect.client.audio;

import com.mojang.blaze3d.audio.Channel;
import java.util.Arrays;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.core.zone.ReverbParams;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.mixin.client.ChannelAccessor;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * Zone reverb through the EFX extension: one auxiliary effect slot per concrete {@link ReverbPreset}, created lazily
 * the first time a sound needs it (so at most six exist), each holding an EAX reverb (or the standard reverb when
 * the device lacks EAX reverb) configured from the preset. A sound is routed to a slot on auxiliary send 0 through
 * one shared low-pass filter whose gain is the send level (OpenAL copies a filter's values when it is attached, so
 * one filter object serves every source). Everything here runs on the sound thread (reached through
 * {@code ChannelHandle#execute}). Without {@code ALC_EXT_EFX} (or after an AL error) it does nothing and sounds stay
 * dry. A sound engine reload destroys the OpenAL context and every object in it; {@link #onSoundEngineLoaded} makes
 * the next call forget the old ids and detect EFX again on the new device.
 */
final class ReverbEffects {
    private static final int UNKNOWN = 0;
    private static final int AVAILABLE = 1;
    private static final int UNAVAILABLE = 2;

    private static final int[] SLOTS = new int[ReverbPreset.values().length];
    private static int sendFilter;
    private static volatile int state = UNKNOWN;
    private static volatile boolean resetPending;
    private static volatile String lastResult = "not used";

    private ReverbEffects() {
    }

    /** Called (on any thread) after the sound engine has made a new OpenAL context. */
    static void onSoundEngineLoaded() {
        resetPending = true;
    }

    /** True once EFX reverb has been detected and works. */
    static boolean isAvailable() {
        return state == AVAILABLE;
    }

    /** Diagnostic text of the last attempt. */
    static String lastResult() {
        return lastResult;
    }

    /** Routes the channel's source to the reverb of {@code key} (a {@link ReverbRouting} key); sound thread only. */
    static void apply(Channel channel, int key) {
        if (resetPending) {
            forget();
        }
        if (state == UNAVAILABLE) {
            return;
        }
        try {
            if (state == UNKNOWN && !detect()) {
                return;
            }
            int source = ((ChannelAccessor) channel).acoustic_architect$getSource();
            if (key == ReverbRouting.DRY) {
                AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0,
                        EXTEfx.AL_FILTER_NULL);
                check("reverb send cleared");
                return;
            }
            ReverbPreset preset = ReverbRouting.preset(key);
            int slot = slotFor(preset);
            if (slot == 0) {
                return;
            }
            if (sendFilter == 0) {
                sendFilter = EXTEfx.alGenFilters();
                EXTEfx.alFilteri(sendFilter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            }
            EXTEfx.alFilterf(sendFilter, EXTEfx.AL_LOWPASS_GAIN, ReverbRouting.send(key));
            EXTEfx.alFilterf(sendFilter, EXTEfx.AL_LOWPASS_GAINHF, 1f);
            AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, slot, 0, sendFilter);
            check("reverb send applied");
        } catch (RuntimeException | LinkageError e) {
            disable("EFX unusable: " + e);
        }
    }

    /** The slot of a concrete preset, made on first use; 0 when it could not be made. */
    private static int slotFor(ReverbPreset preset) {
        int i = preset.ordinal();
        if (SLOTS[i] != 0) {
            return SLOTS[i];
        }
        ReverbParams p = preset.params();
        if (p == null) {
            return 0;
        }
        AL10.alGetError();
        int effect = EXTEfx.alGenEffects();
        EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_EAXREVERB);
        if (AL10.alGetError() == AL10.AL_NO_ERROR) {
            configureEax(effect, p);
        } else {
            EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
            configureStandard(effect, p);
        }
        int slot = EXTEfx.alGenAuxiliaryEffectSlots();
        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
        int err = AL10.alGetError();
        if (err != AL10.AL_NO_ERROR) {
            EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
            EXTEfx.alDeleteEffects(effect);
            disable("AL error 0x" + Integer.toHexString(err) + " making the " + preset + " reverb");
            return 0;
        }
        EXTEfx.alDeleteEffects(effect); // the slot keeps its own copy of the effect
        SLOTS[i] = slot;
        return slot;
    }

    private static void configureEax(int e, ReverbParams p) {
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_DENSITY, p.density());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_DIFFUSION, p.diffusion());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_GAIN, p.gain());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_GAINHF, p.gainHF());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_GAINLF, p.gainLF());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_DECAY_TIME, p.decayTime());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_DECAY_HFRATIO, p.decayHFRatio());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_DECAY_LFRATIO, p.decayLFRatio());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_REFLECTIONS_GAIN, p.reflectionsGain());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_REFLECTIONS_DELAY, p.reflectionsDelay());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_LATE_REVERB_GAIN, p.lateReverbGain());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_LATE_REVERB_DELAY, p.lateReverbDelay());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_ECHO_TIME, p.echoTime());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_ECHO_DEPTH, p.echoDepth());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_MODULATION_TIME, p.modulationTime());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_MODULATION_DEPTH, p.modulationDepth());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_AIR_ABSORPTION_GAINHF, p.airAbsorptionGainHF());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_HFREFERENCE, p.hfReference());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_LFREFERENCE, p.lfReference());
        EXTEfx.alEffectf(e, EXTEfx.AL_EAXREVERB_ROOM_ROLLOFF_FACTOR, p.roomRolloffFactor());
        EXTEfx.alEffecti(e, EXTEfx.AL_EAXREVERB_DECAY_HFLIMIT, p.decayHFLimit() ? AL10.AL_TRUE : AL10.AL_FALSE);
    }

    private static void configureStandard(int e, ReverbParams p) {
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_DENSITY, p.density());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_DIFFUSION, p.diffusion());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_GAIN, p.gain());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_GAINHF, p.gainHF());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_DECAY_TIME, p.decayTime());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_DECAY_HFRATIO, p.decayHFRatio());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_REFLECTIONS_GAIN, p.reflectionsGain());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_REFLECTIONS_DELAY, p.reflectionsDelay());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_LATE_REVERB_GAIN, p.lateReverbGain());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_LATE_REVERB_DELAY, p.lateReverbDelay());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_AIR_ABSORPTION_GAINHF, p.airAbsorptionGainHF());
        EXTEfx.alEffectf(e, EXTEfx.AL_REVERB_ROOM_ROLLOFF_FACTOR, p.roomRolloffFactor());
        EXTEfx.alEffecti(e, EXTEfx.AL_REVERB_DECAY_HFLIMIT, p.decayHFLimit() ? AL10.AL_TRUE : AL10.AL_FALSE);
    }

    private static void check(String ok) {
        int err = AL10.alGetError();
        if (err != AL10.AL_NO_ERROR) {
            disable("AL error 0x" + Integer.toHexString(err) + " routing a sound to reverb");
        } else {
            lastResult = ok;
        }
    }

    private static void disable(String why) {
        state = UNAVAILABLE;
        lastResult = why + ", zone reverb is off";
        AcousticArchitect.LOG.warn("EFX reverb unavailable ({}); sounds stay dry", lastResult);
    }

    /** Drops the ids of a destroyed context (the objects died with it) and detects EFX again next time. */
    private static void forget() {
        resetPending = false;
        Arrays.fill(SLOTS, 0);
        sendFilter = 0;
        state = UNKNOWN;
        lastResult = "sound engine reloaded";
    }

    private static boolean detect() {
        long device = ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext());
        if (device == 0L || !ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")) {
            state = UNAVAILABLE;
            lastResult = "ALC_EXT_EFX not present, zone reverb is off";
            return false;
        }
        AL10.alGetError();
        state = AVAILABLE;
        return true;
    }
}
