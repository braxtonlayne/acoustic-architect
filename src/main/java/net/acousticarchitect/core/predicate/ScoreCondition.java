package net.acousticarchitect.core.predicate;

import java.util.Objects;
import javax.annotation.Nullable;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * True when {@code holder} has a score in {@code objective} and {@code min <= score <= max}. An empty holder means
 * the listening player's own score; otherwise it is a fixed score holder name such as {@code #global}.
 */
public record ScoreCondition(String objective, String holder, int min, int max) implements ServerPredicate {
    public static final int MAX_OBJECTIVE = 16;
    /** The scoreboard's own limit on holder names. */
    public static final int MAX_HOLDER = 40;

    public ScoreCondition {
        Objects.requireNonNull(objective, "objective");
        Objects.requireNonNull(holder, "holder");
    }

    /** True if the player's own score is used. */
    public boolean isOwn() {
        return holder.isEmpty();
    }

    public boolean inRange(int score) {
        return score >= min && score <= max;
    }

    /** Clamped lengths and ordered bounds; null if the objective name is blank (the condition is then dropped). */
    @Nullable
    public ScoreCondition sanitized() {
        String obj = CoreCodec.truncate(objective.strip(), MAX_OBJECTIVE);
        if (obj.isEmpty()) {
            return null;
        }
        String h = CoreCodec.truncate(holder.strip(), MAX_HOLDER);
        return new ScoreCondition(obj, h, Math.min(min, max), Math.max(min, max));
    }

    @Override
    public int hashCode() {
        return ((objective.hashCode() * 31 + holder.hashCode()) * 31 + min) * 31 + max;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(objective, MAX_OBJECTIVE);
        buf.writeUtf(holder, MAX_HOLDER);
        buf.writeInt(min);
        buf.writeInt(max);
    }

    public static ScoreCondition read(FriendlyByteBuf buf) {
        return new ScoreCondition(buf.readUtf(MAX_OBJECTIVE), buf.readUtf(MAX_HOLDER), buf.readInt(), buf.readInt());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("objective", objective);
        if (!holder.isEmpty()) {
            tag.putString("holder", holder);
        }
        tag.putInt("min", min);
        tag.putInt("max", max);
        return tag;
    }

    public static ScoreCondition load(CompoundTag tag) {
        return new ScoreCondition(tag.getString("objective"), tag.getString("holder"),
                tag.contains("min") ? tag.getInt("min") : Integer.MIN_VALUE,
                tag.contains("max") ? tag.getInt("max") : Integer.MAX_VALUE);
    }
}
