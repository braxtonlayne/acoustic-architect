package net.acousticarchitect.tutorial;

import java.util.List;

/**
 * The colour names a tutorial file may use, with the same values as the world overlay ({@code OverlayStyle}) and the
 * Studio theme, so a highlight in a scene looks like the real thing. Values are 0xRRGGBB.
 */
public final class TutorialColors {
    public static final int MUSIC = 0x00E5FF;
    public static final int AMBIENT = 0x3A7BFF;
    public static final int SFX = 0xE0E0E0;
    public static final int EVENT = 0xFFB000;
    public static final int SILENCE = 0xDC143C;
    public static final int SELECTION = 0x5CFF8A;
    public static final int ACCENT = 0xB38EF3;

    public static final List<String> NAMES = List.of("music", "ambient", "sfx", "event", "silence", "selection",
            "accent");

    private TutorialColors() {
    }

    /** The colour for a name from {@link #NAMES}, or -1 if there is none. */
    public static int byName(String name) {
        return switch (name) {
            case "music" -> MUSIC;
            case "ambient" -> AMBIENT;
            case "sfx" -> SFX;
            case "event" -> EVENT;
            case "silence" -> SILENCE;
            case "selection" -> SELECTION;
            case "accent" -> ACCENT;
            default -> -1;
        };
    }
}
