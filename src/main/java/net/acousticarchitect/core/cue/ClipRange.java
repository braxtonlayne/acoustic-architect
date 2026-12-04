package net.acousticarchitect.core.cue;

import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Sample range of a clip. {@code endSample == -1} means end of file; {@code normalizeGainDb} is -24..+24 (0 = none);
 * {@code edgeFadeMs} is 0..50.
 */
public record ClipRange(long startSample, long endSample, long loopStartSample, float normalizeGainDb,
                        int edgeFadeMs) {
    public static final ClipRange FULL = new ClipRange(0L, -1L, 0L, 0f, 0);

    /** End sample resolved against the file length; {@code totalSamples < 0} means unknown. */
    public long effectiveEnd(long totalSamples) {
        if (endSample < 0L) {
            return totalSamples;
        }
        return totalSamples >= 0L ? Math.min(endSample, totalSamples) : endSample;
    }

    /** Loop start, never earlier than the clip start. */
    public long effectiveLoopStart() {
        return loopStartSample >= startSample ? loopStartSample : startSample;
    }

    /**
     * Clamps to 0 &lt;= start &lt; end &lt;= total and start &lt;= loopStart &lt; end. {@code totalSamplesOrMinus1}
     * of -1 means the file length is unknown.
     */
    public ClipRange sanitized(long totalSamplesOrMinus1) {
        long total = totalSamplesOrMinus1 < 0L ? -1L : totalSamplesOrMinus1;
        float gain = CoreCodec.clamp(normalizeGainDb, -24f, 24f);
        int fade = CoreCodec.clamp(edgeFadeMs, 0, 50);
        if (total == 0L) {
            return new ClipRange(0L, -1L, 0L, gain, fade);
        }
        long start = Math.max(0L, startSample);
        if (total > 0L) {
            start = Math.min(start, total - 1L);
        }
        long end = endSample;
        if (end >= 0L) {
            if (total > 0L) {
                end = Math.min(end, total);
            }
            if (end <= start) {
                end = start + 1L;
            }
        } else {
            end = -1L;
        }
        long effEnd = end >= 0L ? end : total;
        long loop = Math.max(loopStartSample, start);
        if (effEnd >= 0L) {
            loop = Math.min(loop, effEnd - 1L);
        }
        return new ClipRange(start, end, loop, gain, fade);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeLong(startSample);
        buf.writeLong(endSample);
        buf.writeLong(loopStartSample);
        buf.writeFloat(normalizeGainDb);
        buf.writeVarInt(edgeFadeMs);
    }

    public static ClipRange read(FriendlyByteBuf buf) {
        return new ClipRange(buf.readLong(), buf.readLong(), buf.readLong(), buf.readFloat(), buf.readVarInt());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("start", startSample);
        tag.putLong("end", endSample);
        tag.putLong("loop", loopStartSample);
        tag.putFloat("gain", normalizeGainDb);
        tag.putInt("fade", edgeFadeMs);
        return tag;
    }

    public static ClipRange load(CompoundTag tag) {
        return new ClipRange(tag.getLong("start"), tag.getLong("end"), tag.getLong("loop"), tag.getFloat("gain"),
                tag.getInt("fade"));
    }
}
