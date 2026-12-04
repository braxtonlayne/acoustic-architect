package net.acousticarchitect.client.screen;

import java.util.Locale;

/** Translation key names used by the Studio. No game classes, so tests can check them against {@code en_us.json}. */
public final class StudioKeys {
    public static final String SCREEN = "screen.acoustic_architect.";
    public static final String TOOLTIP = "tooltip.acoustic_architect.";

    private StudioKeys() {
    }

    /**
     * The key of an enum constant's display name: {@code screen.acoustic_architect.enum.<type>.<constant>}, with the
     * type's simple name in snake case ({@code PlaybackMode.ONE_SHOT} is {@code enum.playback_mode.one_shot}).
     */
    public static String enumKey(Enum<?> value) {
        String type = value.getDeclaringClass().getSimpleName();
        StringBuilder sb = new StringBuilder(SCREEN.length() + 8 + type.length() + value.name().length());
        sb.append(SCREEN).append("enum.");
        for (int i = 0; i < type.length(); i++) {
            char c = type.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.append('.').append(value.name().toLowerCase(Locale.ROOT)).toString();
    }
}
