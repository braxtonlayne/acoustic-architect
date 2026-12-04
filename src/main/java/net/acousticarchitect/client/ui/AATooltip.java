package net.acousticarchitect.client.ui;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * Theme-matched tooltips. A widget owns one {@code AATooltip} and calls {@link #update} every frame with whether
 * it is hovered; after a short delay the tooltip asks to be shown, and the screen draws the one pending tooltip
 * last, above everything ({@link #renderPending}). The wrapped lines are built once.
 *
 * <p>{@link #drawBox} and {@link #place} are also used directly for readouts that follow the cursor (waveform
 * handles), whose text lives in reusable buffers.
 */
public final class AATooltip {
    public static final int DELAY_MS = 350;
    public static final int MAX_WIDTH = 176;
    private static final int LINE_H = 10;
    private static final int BOX_BG = 0xF5090B10;

    @Nullable
    private static AATooltip pending;

    private final Component text;
    @Nullable
    private List<FormattedCharSequence> lines;
    private int width;
    private boolean wasHovered;
    private long hoverStart;

    private AATooltip(Component text) {
        this.text = text;
    }

    public static AATooltip of(Component text) {
        return new AATooltip(text);
    }

    public static AATooltip of(String text) {
        return new AATooltip(Component.literal(text));
    }

    public Component text() {
        return text;
    }

    /** Call once per frame from the owning widget's render. Shows the tooltip once the hover has lasted. */
    public void update(boolean hovered) {
        if (hovered != wasHovered) {
            wasHovered = hovered;
            hoverStart = Util.getMillis();
        }
        if (hovered && Util.getMillis() - hoverStart >= DELAY_MS) {
            pending = this;
        }
    }

    /** Shows the tooltip this frame without the hover delay. */
    public void showNow() {
        pending = this;
    }

    /** Draws the tooltip that asked to be shown this frame, if any. Call at the very end of a screen's render. */
    public static void renderPending(GuiGraphics g, Font font, int mouseX, int mouseY, int screenW, int screenH) {
        AATooltip tip = pending;
        pending = null;
        if (tip == null) {
            return;
        }
        if (tip.lines == null) {
            tip.lines = font.split(tip.text, MAX_WIDTH);
            int widest = 0;
            for (int i = 0; i < tip.lines.size(); i++) {
                widest = Math.max(widest, font.width(tip.lines.get(i)));
            }
            tip.width = widest;
        }
        int w = tip.width + 8, h = tip.lines.size() * LINE_H + 6;
        int x = place(mouseX + 10, w, screenW, mouseX - 6 - w);
        int y = place(mouseY + 14, h, screenH, mouseY - 6 - h);
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 400f);
        drawBox(g, x, y, w, h);
        for (int i = 0; i < tip.lines.size(); i++) {
            AATheme.text(g, font, tip.lines.get(i), x + 4, y + 4 + i * LINE_H, AATheme.TEXT);
        }
        g.pose().popPose();
    }

    /** Drops a pending tooltip without drawing it (when a screen closes or a popup covers the widget). */
    public static void clearPending() {
        pending = null;
    }

    /**
     * Picks a coordinate for a box of {@code size}: the preferred one if it fits in {@code limit}, otherwise the
     * fallback (the other side of the cursor), clamped on screen either way.
     */
    public static int place(int preferred, int size, int limit, int fallback) {
        int p = preferred + size <= limit - 2 ? preferred : fallback;
        return Math.max(2, Math.min(p, limit - 2 - size));
    }

    /** The tooltip surface: near-black body, a bright hairline border. */
    public static void drawBox(GuiGraphics g, int x, int y, int w, int h) {
        AATheme.rect(g, x + 1, y + 1, x + w - 1, y + h - 1, BOX_BG);
        AATheme.outline(g, x, y, w, h, AATheme.BORDER_STRONG);
    }
}
