package net.acousticarchitect.core.cue;

import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** One clip of a cue: an audio source and the range of it to play. */
public record CueClip(AudioSourceRef source, ClipRange range) {
    public CueClip {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(range, "range");
    }

    public CueClip sanitized() {
        AudioSourceRef s = source.sanitized();
        long total = s instanceof AudioSourceRef.Custom c ? c.totalSamples() : -1L;
        return new CueClip(s, range.sanitized(total));
    }

    public void write(FriendlyByteBuf buf) {
        source.write(buf);
        range.write(buf);
    }

    public static CueClip read(FriendlyByteBuf buf) {
        return new CueClip(AudioSourceRef.read(buf), ClipRange.read(buf));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("source", source.save());
        tag.put("range", range.save());
        return tag;
    }

    public static CueClip load(CompoundTag tag) {
        return new CueClip(AudioSourceRef.load(tag.getCompound("source")), ClipRange.load(tag.getCompound("range")));
    }
}
