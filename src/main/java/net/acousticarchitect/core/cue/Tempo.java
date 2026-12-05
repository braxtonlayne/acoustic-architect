package net.acousticarchitect.core.cue;

import java.util.Objects;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * A musical grid for a {@link PlaybackMode#LAYERED} cue: layer fades wait for the next beat or bar. {@code bpm} 0 is
 * off, otherwise {@value #MIN_BPM}..{@value #MAX_BPM}.
 */
public record Tempo(float bpm, int beatsPerBar, Quantize quantize) {
    public static final float MIN_BPM = 20f;
    public static final float MAX_BPM = 300f;
    public static final int MAX_BEATS_PER_BAR = 16;
    /** No tempo grid: changes apply immediately. */
    public static final Tempo OFF = new Tempo(0f, 4, Quantize.BAR);

    /** What a change waits for. */
    public enum Quantize {
        BEAT,
        BAR
    }

    public Tempo {
        Objects.requireNonNull(quantize, "quantize");
    }

    public boolean isOff() {
        return !(bpm > 0f);
    }

    /**
     * The first frame at or after {@code currentFrame} that lies on a beat or bar boundary, counted from frame 0 at
     * {@code sampleRate}. Returns {@code currentFrame} when the tempo is off. Allocation-free.
     */
    public long nextBoundaryFrame(long currentFrame, int sampleRate) {
        if (isOff() || sampleRate <= 0 || currentFrame <= 0L) {
            return Math.max(0L, currentFrame);
        }
        double beats = quantize == Quantize.BAR ? Math.max(1, beatsPerBar) : 1;
        double unit = sampleRate * 60.0 / bpm * beats;
        double k = Math.ceil(currentFrame / unit);
        long frame = (long) Math.ceil(k * unit - 1e-6);
        return Math.max(frame, currentFrame);
    }

    public Tempo sanitized() {
        float b = Float.isNaN(bpm) || bpm <= 0f ? 0f : CoreCodec.clamp(bpm, MIN_BPM, MAX_BPM);
        return new Tempo(b, CoreCodec.clamp(beatsPerBar, 1, MAX_BEATS_PER_BAR), quantize);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeFloat(bpm);
        buf.writeVarInt(beatsPerBar);
        CoreCodec.writeEnum(buf, quantize);
    }

    public static Tempo read(FriendlyByteBuf buf) {
        float bpm = buf.readFloat();
        int beats = buf.readVarInt();
        return new Tempo(bpm, beats, CoreCodec.readEnum(buf, Quantize.values()));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("bpm", bpm);
        tag.putInt("beats", beatsPerBar);
        CoreCodec.saveEnum(tag, "quantize", quantize);
        return tag;
    }

    /** Missing keys load as the defaults (off, 4 beats, BAR); an unknown quantize name loads as BAR. */
    public static Tempo load(CompoundTag tag) {
        float bpm = tag.contains("bpm") ? tag.getFloat("bpm") : 0f;
        int beats = tag.contains("beats") ? tag.getInt("beats") : 4;
        Quantize q = Quantize.BAR;
        for (Quantize v : Quantize.values()) {
            if (v.name().equals(tag.getString("quantize"))) {
                q = v;
            }
        }
        return new Tempo(bpm, beats, q);
    }
}
