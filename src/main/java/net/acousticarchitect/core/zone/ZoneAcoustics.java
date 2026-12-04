package net.acousticarchitect.core.zone;

import java.util.Objects;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * How a zone sounds as a space: its reverb preset and how much of each sound is sent to it.
 *
 * @param reverb    the preset; {@link ReverbPreset#AUTO} picks one from the zone's volume
 * @param reverbMix send gain to the reverb, {@code 0..1} (0 is dry)
 */
public record ZoneAcoustics(ReverbPreset reverb, float reverbMix) {
    /** Dry: no reverb. Also what saves and packets from before reverb existed load as. */
    public static final ZoneAcoustics NONE = new ZoneAcoustics(ReverbPreset.NONE, 0f);
    /** A sensible send level for a newly chosen preset (what a GUI should start from). */
    public static final float DEFAULT_MIX = 0.4f;

    public ZoneAcoustics {
        Objects.requireNonNull(reverb, "reverb");
    }

    /** True when sounds of this zone get any reverb at all. */
    public boolean isActive() {
        return reverb != ReverbPreset.NONE && reverbMix > 0f;
    }

    /** The concrete preset for a zone of this shape: AUTO resolved from its volume; NONE when inactive. */
    public ReverbPreset effectivePreset(ZoneShape shape) {
        if (!isActive()) {
            return ReverbPreset.NONE;
        }
        return reverb == ReverbPreset.AUTO ? ReverbPreset.forVolume(shape.volumeBlocks()) : reverb;
    }

    /** Copy with the mix clamped to {@code 0..1} (NaN becomes 0). */
    public ZoneAcoustics sanitized() {
        float mix = CoreCodec.clamp(reverbMix, 0f, 1f);
        return mix == reverbMix ? this : new ZoneAcoustics(reverb, mix);
    }

    public void write(FriendlyByteBuf buf) {
        CoreCodec.writeEnum(buf, reverb);
        buf.writeFloat(reverbMix);
    }

    public static ZoneAcoustics read(FriendlyByteBuf buf) {
        return new ZoneAcoustics(CoreCodec.readEnum(buf, ReverbPreset.values()), buf.readFloat());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        CoreCodec.saveEnum(tag, "reverb", reverb);
        tag.putFloat("mix", reverbMix);
        return tag;
    }

    /** Loads a saved tag; a missing or unknown preset loads as {@link #NONE}. */
    public static ZoneAcoustics load(CompoundTag tag) {
        String name = tag.getString("reverb");
        for (ReverbPreset p : ReverbPreset.values()) {
            if (p.name().equals(name)) {
                return new ZoneAcoustics(p, tag.getFloat("mix")).sanitized();
            }
        }
        return NONE;
    }
}
