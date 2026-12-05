package net.acousticarchitect.core.zone;

import java.util.Objects;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * How a zone sounds as a space: its reverb preset and how much of each sound is sent to it, an echo and a tone
 * filter.
 *
 * @param reverb       the preset; {@link ReverbPreset#AUTO} picks one from the zone's volume
 * @param reverbMix    send gain to the reverb, {@code 0..1} (0 is dry)
 * @param echo         the echo; {@link Echo#OFF} (mix 0) is none
 * @param filter       the tone filter; {@link ToneFilter#NONE} is none
 * @param filterAmount how strongly the filter applies, {@code 0..1} (see {@link ToneFilter} for the curves)
 */
public record ZoneAcoustics(ReverbPreset reverb, float reverbMix, Echo echo, ToneFilter filter, float filterAmount) {
    /** Dry: no reverb, echo or filter. Also what saves and packets from before reverb existed load as. */
    public static final ZoneAcoustics NONE = new ZoneAcoustics(ReverbPreset.NONE, 0f);
    /** A sensible send level for a newly chosen preset (what a GUI should start from). */
    public static final float DEFAULT_MIX = 0.4f;
    /** A sensible amount for a newly chosen filter. */
    public static final float DEFAULT_FILTER_AMOUNT = 0.7f;

    /** Reverb only: no echo, no filter. */
    public ZoneAcoustics(ReverbPreset reverb, float reverbMix) {
        this(reverb, reverbMix, Echo.OFF, ToneFilter.NONE, 0f);
    }

    public ZoneAcoustics {
        Objects.requireNonNull(reverb, "reverb");
        Objects.requireNonNull(echo, "echo");
        Objects.requireNonNull(filter, "filter");
    }

    /** True when sounds of this zone get any reverb at all. */
    public boolean isActive() {
        return reverb != ReverbPreset.NONE && reverbMix > 0f;
    }

    /** True when sounds of this zone get an echo. */
    public boolean hasEcho() {
        return echo.isActive();
    }

    /** True when sounds of this zone are filtered. */
    public boolean hasFilter() {
        return filter != ToneFilter.NONE && filterAmount > 0f;
    }

    /** High-frequency gain of the filter (1 when there is none). Allocation-free. */
    public float filterGainHf() {
        return filter.gainHf(filterAmount);
    }

    /** Low-frequency gain of the filter (1 when there is none). Allocation-free. */
    public float filterGainLf() {
        return filter.gainLf(filterAmount);
    }

    /** The concrete preset for a zone of this shape: AUTO resolved from its volume; NONE when inactive. */
    public ReverbPreset effectivePreset(ZoneShape shape) {
        if (!isActive()) {
            return ReverbPreset.NONE;
        }
        return reverb == ReverbPreset.AUTO ? ReverbPreset.forVolume(shape.volumeBlocks()) : reverb;
    }

    public ZoneAcoustics withReverb(ReverbPreset preset, float mix) {
        return new ZoneAcoustics(preset, mix, echo, filter, filterAmount);
    }

    public ZoneAcoustics withEcho(Echo v) {
        return new ZoneAcoustics(reverb, reverbMix, v, filter, filterAmount);
    }

    public ZoneAcoustics withFilter(ToneFilter v, float amount) {
        return new ZoneAcoustics(reverb, reverbMix, echo, v, amount);
    }

    /** Copy with the mixes and amount clamped to {@code 0..1} (NaN becomes 0) and the echo sanitized. */
    public ZoneAcoustics sanitized() {
        float mix = CoreCodec.clamp(reverbMix, 0f, 1f);
        Echo e = echo.sanitized();
        float amount = CoreCodec.clamp(filterAmount, 0f, 1f);
        return mix == reverbMix && e == echo && amount == filterAmount ? this
                : new ZoneAcoustics(reverb, mix, e, filter, amount);
    }

    public void write(FriendlyByteBuf buf) {
        CoreCodec.writeEnum(buf, reverb);
        buf.writeFloat(reverbMix);
        echo.write(buf);
        CoreCodec.writeEnum(buf, filter);
        buf.writeFloat(filterAmount);
    }

    public static ZoneAcoustics read(FriendlyByteBuf buf) {
        ReverbPreset reverb = CoreCodec.readEnum(buf, ReverbPreset.values());
        float mix = buf.readFloat();
        Echo echo = Echo.read(buf);
        ToneFilter filter = CoreCodec.readEnum(buf, ToneFilter.values());
        return new ZoneAcoustics(reverb, mix, echo, filter, buf.readFloat());
    }

    /** The echo and filter keys are written only when they are not the defaults. */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        CoreCodec.saveEnum(tag, "reverb", reverb);
        tag.putFloat("mix", reverbMix);
        if (!echo.equals(Echo.OFF)) {
            tag.put("echo", echo.save());
        }
        if (filter != ToneFilter.NONE) {
            CoreCodec.saveEnum(tag, "filter", filter);
        }
        if (filterAmount != 0f) {
            tag.putFloat("filterAmount", filterAmount);
        }
        return tag;
    }

    /**
     * Loads a saved tag; a missing or unknown preset loads as no reverb, a missing echo as {@link Echo#OFF}, a
     * missing or unknown filter as {@link ToneFilter#NONE}.
     */
    public static ZoneAcoustics load(CompoundTag tag) {
        String name = tag.getString("reverb");
        ReverbPreset reverb = ReverbPreset.NONE;
        float mix = 0f;
        for (ReverbPreset p : ReverbPreset.values()) {
            if (p.name().equals(name)) {
                reverb = p;
                mix = tag.getFloat("mix");
            }
        }
        Echo echo = tag.contains("echo", Tag.TAG_COMPOUND) ? Echo.load(tag.getCompound("echo")) : Echo.OFF;
        ToneFilter filter = ToneFilter.byName(tag.getString("filter"));
        ZoneAcoustics a = new ZoneAcoustics(reverb, mix, echo, filter, tag.getFloat("filterAmount")).sanitized();
        return a.equals(NONE) ? NONE : a;
    }
}
