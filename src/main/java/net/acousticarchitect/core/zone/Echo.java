package net.acousticarchitect.core.zone;

import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * A zone's echo, in the units and ranges of the OpenAL EFX echo effect, so a runtime can hand the values over as
 * they are ({@code AL_ECHO_DELAY}, {@code AL_ECHO_LRDELAY}, {@code AL_ECHO_DAMPING}, {@code AL_ECHO_FEEDBACK},
 * {@code AL_ECHO_SPREAD}); {@code mix} is the send gain to the effect slot.
 *
 * @param delay    seconds before the first echo tap, {@code 0..}{@link #MAX_DELAY}
 * @param lrDelay  seconds between the first and second tap, {@code 0..}{@link #MAX_LR_DELAY}
 * @param damping  high-frequency loss per repeat, {@code 0..}{@link #MAX_DAMPING}
 * @param feedback how much of each repeat is fed back (0 = one repeat, 1 = endless), {@code 0..1}
 * @param spread   stereo spread of the taps, {@code -1..1}
 * @param mix      send gain, {@code 0..1}; 0 is off
 */
public record Echo(float delay, float lrDelay, float damping, float feedback, float spread, float mix) {
    public static final float MAX_DELAY = 0.207f;
    public static final float MAX_LR_DELAY = 0.404f;
    public static final float MAX_DAMPING = 0.99f;
    /** No echo; the other values are the EFX defaults, so turning the mix up starts from a sensible echo. */
    public static final Echo OFF = new Echo(0.1f, 0.1f, 0.5f, 0.5f, -1f, 0f);
    /** A sensible send level for a newly enabled echo (what a GUI should start from). */
    public static final float DEFAULT_MIX = 0.35f;

    /** True when sounds of the zone get any echo. */
    public boolean isActive() {
        return mix > 0f;
    }

    /** Copy with every value clamped to its range (NaN becomes the range's low end). */
    public Echo sanitized() {
        Echo e = new Echo(CoreCodec.clamp(delay, 0f, MAX_DELAY), CoreCodec.clamp(lrDelay, 0f, MAX_LR_DELAY),
                CoreCodec.clamp(damping, 0f, MAX_DAMPING), CoreCodec.clamp(feedback, 0f, 1f),
                CoreCodec.clamp(spread, -1f, 1f), CoreCodec.clamp(mix, 0f, 1f));
        return e.equals(this) ? this : e;
    }

    public Echo withMix(float v) {
        return new Echo(delay, lrDelay, damping, feedback, spread, v);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeFloat(delay);
        buf.writeFloat(lrDelay);
        buf.writeFloat(damping);
        buf.writeFloat(feedback);
        buf.writeFloat(spread);
        buf.writeFloat(mix);
    }

    public static Echo read(FriendlyByteBuf buf) {
        return new Echo(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("delay", delay);
        tag.putFloat("lrDelay", lrDelay);
        tag.putFloat("damping", damping);
        tag.putFloat("feedback", feedback);
        tag.putFloat("spread", spread);
        tag.putFloat("mix", mix);
        return tag;
    }

    /** Loads a saved tag; missing values are {@link #OFF}'s, and the result is sanitized. */
    public static Echo load(CompoundTag tag) {
        return new Echo(get(tag, "delay", OFF.delay), get(tag, "lrDelay", OFF.lrDelay),
                get(tag, "damping", OFF.damping), get(tag, "feedback", OFF.feedback), get(tag, "spread", OFF.spread),
                get(tag, "mix", 0f)).sanitized();
    }

    private static float get(CompoundTag tag, String key, float fallback) {
        return tag.contains(key) ? tag.getFloat(key) : fallback;
    }
}
