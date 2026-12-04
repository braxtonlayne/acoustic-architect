package net.acousticarchitect.client.render;

import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;

/**
 * Colour rules for the world overlay. Colours are 0xRRGGBB; the alpha helpers pack the translucency in.
 *
 * <p>Zone precedence, first match wins: silence zone or vanilla-mute zone is crimson (a warning outranks everything),
 * then an event-driven zone (conditions or non-presence triggers) is amber, then the channel decides: MUSIC cyan,
 * AMBIENT blue, SFX neutral grey. A selected zone is lightened towards white so it reads brighter.
 */
public final class OverlayStyle {
    public static final int CYAN = 0x00E5FF;
    public static final int BLUE = 0x3A7BFF;
    public static final int AMBER = 0xFFB000;
    public static final int CRIMSON = 0xDC143C;
    public static final int NEUTRAL = 0xE0E0E0;

    /** Alpha of translucent faces: 0.25. */
    public static final int FACE_ALPHA = 64;
    /** Alpha of wireframe lines: 0.9. */
    public static final int LINE_ALPHA = 230;
    /** Alpha of the billboarded label icon. */
    public static final int ICON_ALPHA = 230;

    /** Share of the distance to white a selected zone's colour moves. */
    private static final float SELECTED_LIGHTEN = 0.35F;

    private OverlayStyle() {
    }

    /** The overlay colour (0xRRGGBB) for a zone, following the precedence in the class comment. */
    public static int colourFor(AcousticZone zone, boolean selected) {
        int rgb;
        if (zone.silenceZone() || zone.muteVanillaSound()) {
            rgb = CRIMSON;
        } else if (zone.isEventDriven()) {
            rgb = AMBER;
        } else {
            rgb = channelColour(zone.channel());
        }
        return selected ? lighten(rgb) : rgb;
    }

    /**
     * The overlay colour (0xRRGGBB) for a block binding's icon. A vanilla-muting binding is crimson; any other binding
     * fires on an event, so it is amber unless it is music or ambient, which keep the channel colour.
     */
    public static int colourForBinding(AcousticBinding binding) {
        if (binding.muteVanillaSound()) {
            return CRIMSON;
        }
        Channel channel = binding.channel();
        return channel == Channel.SFX ? AMBER : channelColour(channel);
    }

    /** Packs the face alpha into a colour: 0xAARRGGBB. */
    public static int faceArgb(int rgb) {
        return (FACE_ALPHA << 24) | (rgb & 0xFFFFFF);
    }

    /** Packs the line alpha into a colour: 0xAARRGGBB. */
    public static int lineArgb(int rgb) {
        return (LINE_ALPHA << 24) | (rgb & 0xFFFFFF);
    }

    /** Packs the icon alpha into a colour: 0xAARRGGBB. */
    public static int iconArgb(int rgb) {
        return (ICON_ALPHA << 24) | (rgb & 0xFFFFFF);
    }

    private static int channelColour(Channel channel) {
        return switch (channel) {
            case MUSIC -> CYAN;
            case AMBIENT -> BLUE;
            case SFX -> NEUTRAL;
        };
    }

    private static int lighten(int rgb) {
        int r = channel(rgb, 16);
        int g = channel(rgb, 8);
        int b = channel(rgb, 0);
        return (lift(r) << 16) | (lift(g) << 8) | lift(b);
    }

    private static int channel(int rgb, int shift) {
        return (rgb >> shift) & 0xFF;
    }

    private static int lift(int c) {
        return c + Math.round((255 - c) * SELECTED_LIGHTEN);
    }
}
