package net.acousticarchitect.core;

import io.netty.handler.codec.DecoderException;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Shared defensive read/write/clamp helpers for the core data types. */
public final class CoreCodec {
    /** Maximum length of a resource location string accepted from the network. */
    public static final int MAX_ID_LEN = 256;

    private CoreCodec() {
    }

    public static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    public static long clamp(long v, long lo, long hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    /** Clamps to [lo, hi]; NaN becomes {@code lo}. */
    public static float clamp(float v, float lo, float hi) {
        if (Float.isNaN(v)) {
            return lo;
        }
        return v < lo ? lo : Math.min(v, hi);
    }

    /** Clamps to [lo, hi]; NaN becomes {@code lo}. */
    public static double clamp(double v, double lo, double hi) {
        if (Double.isNaN(v)) {
            return lo;
        }
        return v < lo ? lo : Math.min(v, hi);
    }

    public static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    public static <E extends Enum<E>> void writeEnum(FriendlyByteBuf buf, E value) {
        buf.writeVarInt(value.ordinal());
    }

    /** Reads an enum ordinal; out of range throws {@link DecoderException}. */
    public static <E extends Enum<E>> E readEnum(FriendlyByteBuf buf, E[] values) {
        int ordinal = buf.readVarInt();
        if (ordinal < 0 || ordinal >= values.length) {
            throw new DecoderException("Enum ordinal " + ordinal + " out of range 0.." + (values.length - 1));
        }
        return values[ordinal];
    }

    /** Reads a count in [min, max] or throws {@link DecoderException}. */
    public static int readCount(FriendlyByteBuf buf, int min, int max) {
        int n = buf.readVarInt();
        if (n < min || n > max) {
            throw new DecoderException("Count " + n + " out of range " + min + ".." + max);
        }
        return n;
    }

    public static <E extends Enum<E>> void saveEnum(CompoundTag tag, String key, E value) {
        tag.putString(key, value.name());
    }

    /** Loads an enum by name; unknown or missing names throw {@link IllegalArgumentException}. */
    public static <E extends Enum<E>> E loadEnum(CompoundTag tag, String key, E[] values) {
        String name = tag.getString(key);
        for (E e : values) {
            if (e.name().equals(name)) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown enum value '" + name + "' for key " + key);
    }

    public static void writeId(FriendlyByteBuf buf, ResourceLocation id) {
        buf.writeUtf(id.toString(), MAX_ID_LEN);
    }

    /** Reads a bounded, validated resource location or throws {@link DecoderException}. */
    public static ResourceLocation readId(FriendlyByteBuf buf) {
        return parseId(buf.readUtf(MAX_ID_LEN));
    }

    /** Parses a resource location or throws {@link IllegalArgumentException}. */
    public static ResourceLocation parseId(String s) {
        ResourceLocation id = s.length() > MAX_ID_LEN ? null : ResourceLocation.tryParse(s);
        if (id == null) {
            throw new IllegalArgumentException("Invalid resource location '" + s + "'");
        }
        return id;
    }

    public static void writeNullableId(FriendlyByteBuf buf, @Nullable ResourceLocation id) {
        buf.writeBoolean(id != null);
        if (id != null) {
            writeId(buf, id);
        }
    }

    @Nullable
    public static ResourceLocation readNullableId(FriendlyByteBuf buf) {
        return buf.readBoolean() ? readId(buf) : null;
    }

    public static UUID loadUuid(CompoundTag tag, String key) {
        if (!tag.hasUUID(key)) {
            throw new IllegalArgumentException("Missing UUID " + key);
        }
        return tag.getUUID(key);
    }

    /** True if {@code s} is exactly 64 lowercase hexadecimal characters. */
    public static boolean isLowerHex64(String s) {
        if (s.length() != 64) {
            return false;
        }
        for (int i = 0; i < 64; i++) {
            char c = s.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                return false;
            }
        }
        return true;
    }
}
