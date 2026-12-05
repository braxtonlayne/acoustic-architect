package net.acousticarchitect.core.cue;

import java.util.Objects;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * One clip of a cue: an audio source, the range of it to play, and (for {@link PlaybackMode#LAYERED} cues) the rule
 * that decides when this stem is audible. Other modes ignore the layer.
 */
public record CueClip(AudioSourceRef source, ClipRange range, LayerRule layer, int delayTicks) {
    /** Longest {@link #delayTicks()}: 5 minutes. */
    public static final int MAX_DELAY_TICKS = 6000;

    public CueClip {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(layer, "layer");
    }

    /** A clip with no delay. */
    public CueClip(AudioSourceRef source, ClipRange range, LayerRule layer) {
        this(source, range, layer, 0);
    }

    /** A clip whose layer rule is ALWAYS and that has no delay. */
    public CueClip(AudioSourceRef source, ClipRange range) {
        this(source, range, LayerRule.ALWAYS, 0);
    }

    public CueClip withRange(ClipRange newRange) {
        return new CueClip(source, newRange, layer, delayTicks);
    }

    public CueClip withDelayTicks(int newDelay) {
        return new CueClip(source, range, layer, newDelay);
    }

    public CueClip withLayer(LayerRule newLayer) {
        return new CueClip(source, range, newLayer, delayTicks);
    }

    public CueClip sanitized() {
        AudioSourceRef s = source.sanitized();
        long total = s instanceof AudioSourceRef.Custom c ? c.totalSamples() : -1L;
        return new CueClip(s, range.sanitized(total), layer, CoreCodec.clamp(delayTicks, 0, MAX_DELAY_TICKS));
    }

    public void write(FriendlyByteBuf buf) {
        source.write(buf);
        range.write(buf);
        CoreCodec.writeEnum(buf, layer);
        buf.writeVarInt(delayTicks);
    }

    public static CueClip read(FriendlyByteBuf buf) {
        AudioSourceRef source = AudioSourceRef.read(buf);
        ClipRange range = ClipRange.read(buf);
        LayerRule layer = CoreCodec.readEnum(buf, LayerRule.values());
        return new CueClip(source, range, layer, buf.readVarInt());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("source", source.save());
        tag.put("range", range.save());
        if (layer != LayerRule.ALWAYS) {
            tag.putString("layer", layer.name());
        }
        if (delayTicks != 0) {
            tag.putInt("delay", delayTicks);
        }
        return tag;
    }

    /** A missing or unknown {@code layer} loads as ALWAYS; a missing {@code delay} as 0. */
    public static CueClip load(CompoundTag tag) {
        return new CueClip(AudioSourceRef.load(tag.getCompound("source")), ClipRange.load(tag.getCompound("range")),
                LayerRule.byName(tag.getString("layer")), tag.getInt("delay"));
    }
}
