package net.acousticarchitect.core.cue;

import java.util.Objects;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * One clip of a cue: an audio source, the range of it to play, and (for {@link PlaybackMode#LAYERED} cues) the rule
 * that decides when this stem is audible. Other modes ignore the layer.
 */
public record CueClip(AudioSourceRef source, ClipRange range, LayerRule layer) {
    public CueClip {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(range, "range");
        Objects.requireNonNull(layer, "layer");
    }

    /** A clip whose layer rule is ALWAYS. */
    public CueClip(AudioSourceRef source, ClipRange range) {
        this(source, range, LayerRule.ALWAYS);
    }

    public CueClip withRange(ClipRange newRange) {
        return new CueClip(source, newRange, layer);
    }

    public CueClip withLayer(LayerRule newLayer) {
        return new CueClip(source, range, newLayer);
    }

    public CueClip sanitized() {
        AudioSourceRef s = source.sanitized();
        long total = s instanceof AudioSourceRef.Custom c ? c.totalSamples() : -1L;
        return new CueClip(s, range.sanitized(total), layer);
    }

    public void write(FriendlyByteBuf buf) {
        source.write(buf);
        range.write(buf);
        CoreCodec.writeEnum(buf, layer);
    }

    public static CueClip read(FriendlyByteBuf buf) {
        return new CueClip(AudioSourceRef.read(buf), ClipRange.read(buf), CoreCodec.readEnum(buf, LayerRule.values()));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("source", source.save());
        tag.put("range", range.save());
        if (layer != LayerRule.ALWAYS) {
            tag.putString("layer", layer.name());
        }
        return tag;
    }

    /** A missing or unknown {@code layer} loads as ALWAYS. */
    public static CueClip load(CompoundTag tag) {
        return new CueClip(AudioSourceRef.load(tag.getCompound("source")), ClipRange.load(tag.getCompound("range")),
                LayerRule.byName(tag.getString("layer")));
    }
}
