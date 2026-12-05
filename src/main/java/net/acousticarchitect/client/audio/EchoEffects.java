package net.acousticarchitect.client.audio;

import com.mojang.blaze3d.audio.Channel;
import java.util.Arrays;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.mixin.client.ChannelAccessor;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * Zone echo through the EFX extension. Reverb uses auxiliary send 0 ({@link ReverbEffects}); echo uses send 1, so a
 * sound can have both. Echo slots are a small pool ({@link #MAX_SLOTS}) keyed by the echo's shape
 * ({@link ZoneFxRouting#echoShape}: every value but the mix), made lazily: sounds with the same echo share a slot,
 * and when the pool is full the least recently used slot is reconfigured. One effect object (type
 * {@code AL_EFFECT_ECHO}) is reused to configure slots (a slot keeps its own copy) and one low-pass filter carries
 * the send gain (the mix; OpenAL copies a filter's values when it is attached). So objects are made once per OpenAL
 * context, never per tick, and an update allocates nothing.
 *
 * <p>Everything runs on the sound thread. Without {@code ALC_EXT_EFX}, with fewer than two auxiliary sends per
 * source, or after an AL error it does nothing (logged once) and sounds play without echo. A sound engine reload
 * destroys the context; {@link #onSoundEngineLoaded} makes the next call forget the old ids.
 */
final class EchoEffects {
    /** Echo slots kept at most (each distinct echo heard at once needs one). */
    static final int MAX_SLOTS = 4;
    /** The auxiliary send echo goes on (reverb has send 0). */
    static final int SEND = 1;

    private static final int UNKNOWN = 0;
    private static final int AVAILABLE = 1;
    private static final int UNAVAILABLE = 2;

    private static final int[] SLOTS = new int[MAX_SLOTS];
    private static final long[] SHAPES = new long[MAX_SLOTS];
    private static final long[] USED = new long[MAX_SLOTS];
    private static long useCounter;
    private static int effect;
    private static int sendFilter;
    private static volatile int state = UNKNOWN;
    private static volatile boolean resetPending;
    private static volatile String lastResult = "not used";

    private EchoEffects() {
    }

    /** Called (on any thread) after the sound engine has made a new OpenAL context. */
    static void onSoundEngineLoaded() {
        resetPending = true;
    }

    /** True once EFX echo has been detected and works. */
    static boolean isAvailable() {
        return state == AVAILABLE;
    }

    /** True when echo is known not to work on this device (missing EFX, too few sends, or an AL error). */
    static boolean isUnavailable() {
        return state == UNAVAILABLE;
    }

    /** Diagnostic text of the last attempt. */
    static String lastResult() {
        return lastResult;
    }

    /** Routes the channel's source to the echo in {@code fx} (its pending key), or clears the send; sound thread. */
    static void apply(Channel channel, ZoneFxState fx) {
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
            long key = fx.echoPending;
            if (key == ZoneFxRouting.NO_ECHO) {
                AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, SEND,
                        EXTEfx.AL_FILTER_NULL);
                if (check()) {
                    fx.recordEcho(ZoneFxRouting.NO_ECHO, 0);
                    lastResult = "echo send cleared";
                }
                return;
            }
            int slot = slotFor(ZoneFxRouting.echoShape(key));
            if (slot == 0) {
                return;
            }
            if (sendFilter == 0) {
                sendFilter = EXTEfx.alGenFilters();
                EXTEfx.alFilteri(sendFilter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            }
            EXTEfx.alFilterf(sendFilter, EXTEfx.AL_LOWPASS_GAIN, ZoneFxRouting.echoMix(key));
            EXTEfx.alFilterf(sendFilter, EXTEfx.AL_LOWPASS_GAINHF, 1f);
            AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, slot, SEND, sendFilter);
            if (check()) {
                fx.recordEcho(key, slot);
                lastResult = "echo send applied";
            }
        } catch (RuntimeException | LinkageError e) {
            disable("EFX unusable: " + e);
        }
    }

    /** A slot holding the echo of {@code shape}: an existing one, a new one, or the least recently used one. */
    private static int slotFor(long shape) {
        int free = -1;
        int oldest = 0;
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (SLOTS[i] == 0) {
                if (free < 0) {
                    free = i;
                }
            } else if (SHAPES[i] == shape) {
                USED[i] = ++useCounter;
                return SLOTS[i];
            } else if (USED[i] < USED[oldest] || SLOTS[oldest] == 0) {
                oldest = i;
            }
        }
        int i = free >= 0 ? free : oldest;
        AL10.alGetError();
        if (effect == 0) {
            effect = EXTEfx.alGenEffects();
            EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_ECHO);
        }
        EXTEfx.alEffectf(effect, EXTEfx.AL_ECHO_DELAY, ZoneFxRouting.echoDelay(shape));
        EXTEfx.alEffectf(effect, EXTEfx.AL_ECHO_LRDELAY, ZoneFxRouting.echoLrDelay(shape));
        EXTEfx.alEffectf(effect, EXTEfx.AL_ECHO_DAMPING, ZoneFxRouting.echoDamping(shape));
        EXTEfx.alEffectf(effect, EXTEfx.AL_ECHO_FEEDBACK, ZoneFxRouting.echoFeedback(shape));
        EXTEfx.alEffectf(effect, EXTEfx.AL_ECHO_SPREAD, ZoneFxRouting.echoSpread(shape));
        boolean made = SLOTS[i] == 0;
        int slot = made ? EXTEfx.alGenAuxiliaryEffectSlots() : SLOTS[i];
        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
        int err = AL10.alGetError();
        if (err != AL10.AL_NO_ERROR) {
            if (made) {
                EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
            }
            disable("AL error 0x" + Integer.toHexString(err) + " making an echo slot");
            return 0;
        }
        SLOTS[i] = slot;
        SHAPES[i] = shape;
        USED[i] = ++useCounter;
        return slot;
    }

    private static boolean check() {
        int err = AL10.alGetError();
        if (err == AL10.AL_NO_ERROR) {
            return true;
        }
        disable("AL error 0x" + Integer.toHexString(err) + " routing a sound to echo");
        return false;
    }

    private static void disable(String why) {
        state = UNAVAILABLE;
        lastResult = why + ", zone echo is off";
        AcousticArchitect.LOG.warn("EFX echo unavailable ({}); sounds play without echo", lastResult);
    }

    /** Drops the ids of a destroyed context (the objects died with it) and detects EFX again next time. */
    private static void forget() {
        resetPending = false;
        Arrays.fill(SLOTS, 0);
        Arrays.fill(SHAPES, 0L);
        Arrays.fill(USED, 0L);
        effect = 0;
        sendFilter = 0;
        state = UNKNOWN;
        lastResult = "sound engine reloaded";
    }

    private static boolean detect() {
        long device = ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext());
        if (device == 0L || !ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")) {
            state = UNAVAILABLE;
            lastResult = "ALC_EXT_EFX not present, zone echo is off";
            AcousticArchitect.LOG.info("No EFX on this audio device: zone echo is off");
            return false;
        }
        int sends = ALC10.alcGetInteger(device, EXTEfx.ALC_MAX_AUXILIARY_SENDS);
        if (sends <= SEND) {
            state = UNAVAILABLE;
            lastResult = "only " + sends + " auxiliary send(s) per source, zone echo is off";
            AcousticArchitect.LOG.info("Audio device has {} auxiliary send(s) per source: zone echo is off", sends);
            return false;
        }
        AL10.alGetError();
        state = AVAILABLE;
        return true;
    }
}
