package net.acousticarchitect.core.cue;

import java.util.Objects;
import javax.annotation.Nullable;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * AND-combined environmental conditions. {@code maxSkyLight}/{@code maxBlockLight} of 15 mean no limit, a null
 * dimension means any dimension, and the Y range is inclusive on both ends (default -2048..2048 = any).
 */
public record Conditions(TimeOfDay time, Weather weather, int maxSkyLight, int maxBlockLight,
                         @Nullable ResourceLocation dimension, int minY, int maxY) {
    public static final int Y_MIN = -2048;
    public static final int Y_MAX = 2048;
    public static final Conditions ALWAYS = new Conditions(TimeOfDay.ANY, Weather.ANY, 15, 15, null, Y_MIN, Y_MAX);

    public Conditions {
        Objects.requireNonNull(time, "time");
        Objects.requireNonNull(weather, "weather");
    }

    /** Zero-allocation evaluation against {@code ctx}. */
    public boolean test(ConditionContext ctx) {
        if (time != TimeOfDay.ANY) {
            long t = ctx.dayTime() % 24000L;
            if (t < 0L) {
                t += 24000L;
            }
            if (!time.matches(t)) {
                return false;
            }
        }
        if (weather != Weather.ANY && !weather.matches(ctx.raining(), ctx.thundering())) {
            return false;
        }
        if (ctx.skyLight() > maxSkyLight || ctx.blockLight() > maxBlockLight) {
            return false;
        }
        if (dimension != null && !dimension.equals(ctx.dimension())) {
            return false;
        }
        double y = ctx.y();
        return y >= minY && y <= maxY;
    }

    /** True if these conditions never reject anything. */
    public boolean isAlways() {
        return equals(ALWAYS);
    }

    public Conditions sanitized() {
        int lo = CoreCodec.clamp(minY, Y_MIN, Y_MAX);
        int hi = CoreCodec.clamp(maxY, Y_MIN, Y_MAX);
        return new Conditions(time, weather, CoreCodec.clamp(maxSkyLight, 0, 15),
                CoreCodec.clamp(maxBlockLight, 0, 15), dimension, lo, Math.max(lo, hi));
    }

    public void write(FriendlyByteBuf buf) {
        CoreCodec.writeEnum(buf, time);
        CoreCodec.writeEnum(buf, weather);
        buf.writeByte(maxSkyLight);
        buf.writeByte(maxBlockLight);
        CoreCodec.writeNullableId(buf, dimension);
        buf.writeVarInt(minY);
        buf.writeVarInt(maxY);
    }

    public static Conditions read(FriendlyByteBuf buf) {
        TimeOfDay time = CoreCodec.readEnum(buf, TimeOfDay.values());
        Weather weather = CoreCodec.readEnum(buf, Weather.values());
        int sky = buf.readByte();
        int block = buf.readByte();
        ResourceLocation dim = CoreCodec.readNullableId(buf);
        int minY = buf.readVarInt();
        int maxY = buf.readVarInt();
        return new Conditions(time, weather, sky, block, dim, minY, maxY);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        CoreCodec.saveEnum(tag, "time", time);
        CoreCodec.saveEnum(tag, "weather", weather);
        tag.putByte("sky", (byte) maxSkyLight);
        tag.putByte("block", (byte) maxBlockLight);
        if (dimension != null) {
            tag.putString("dim", dimension.toString());
        }
        tag.putInt("minY", minY);
        tag.putInt("maxY", maxY);
        return tag;
    }

    public static Conditions load(CompoundTag tag) {
        ResourceLocation dim = tag.contains("dim") ? CoreCodec.parseId(tag.getString("dim")) : null;
        return new Conditions(CoreCodec.loadEnum(tag, "time", TimeOfDay.values()),
                CoreCodec.loadEnum(tag, "weather", Weather.values()), tag.getByte("sky"), tag.getByte("block"), dim,
                tag.getInt("minY"), tag.getInt("maxY"));
    }
}
