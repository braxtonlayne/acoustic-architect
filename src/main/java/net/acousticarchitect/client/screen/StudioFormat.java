package net.acousticarchitect.client.screen;

import javax.annotation.Nullable;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.resources.ResourceLocation;

/** Small text helpers of the Studio's inspector. No client classes. */
public final class StudioFormat {
    private StudioFormat() {
    }

    /** Game ticks as seconds with one decimal: 20 is {@code "1.0"}, 30 is {@code "1.5"}, 1 is {@code "0.1"}. */
    public static String seconds(int ticks) {
        int tenths = Math.round(Math.max(0, ticks) / 2f);
        if (tenths == 0 && ticks > 0) {
            tenths = 1;
        }
        return tenths / 10 + "." + tenths % 10;
    }

    /**
     * What was typed into an id field as a resource location: trimmed, lower-cased, {@code minecraft:} assumed.
     * Null for an empty or malformed id.
     */
    @Nullable
    public static ResourceLocation parseId(String typed) {
        String s = typed.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.isEmpty() || s.length() > CoreCodec.MAX_ID_LEN) {
            return null;
        }
        return ResourceLocation.tryParse(s);
    }

    /** True if an id field's text is fine to leave as it is: empty (no condition) or a well-formed id. */
    public static boolean idFieldOk(String typed) {
        return typed.trim().isEmpty() || parseId(typed) != null;
    }
}
