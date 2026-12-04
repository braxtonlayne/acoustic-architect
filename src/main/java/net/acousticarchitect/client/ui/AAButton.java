package net.acousticarchitect.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * A push button in one of four looks. {@link Style#PRIMARY} is the one filled accent button a panel may have (the
 * action the player most likely wants); {@link Style#SECONDARY} is the default raised button;
 * {@link Style#DANGER} is for destructive actions; {@link Style#GHOST} has no body until hovered and is used for
 * icon-only buttons in toolbars and list rows.
 *
 * <p>A button can carry an icon, a label or both; with no room for the label it falls back to the icon alone.
 * {@link #setLatched} holds it visually down for on/off tools ("muted", "loop on").
 */
public class AAButton extends AbstractWidget {
    public enum Style { PRIMARY, SECONDARY, DANGER, GHOST }

    private final Style style;
    private final Runnable onPress;
    @Nullable
    private AAIcon icon;
    @Nullable
    private AATooltip tooltip;
    private boolean pressed;
    private boolean latched;
    private int iconTint;
    private boolean iconOnly;

    private String label = "";
    private int labelWidth;
    private boolean labelDirty = true;

    public AAButton(int x, int y, int width, int height, Component message, @Nullable AAIcon icon, Style style,
                    Runnable onPress) {
        super(x, y, width, height, message);
        this.icon = icon;
        this.style = style;
        this.onPress = onPress;
    }

    public static AAButton primary(int x, int y, int width, Component label, @Nullable AAIcon icon, Runnable onPress) {
        return new AAButton(x, y, width, AATheme.CTRL_H, label, icon, Style.PRIMARY, onPress);
    }

    public static AAButton secondary(int x, int y, int width, Component label, @Nullable AAIcon icon,
                                     Runnable onPress) {
        return new AAButton(x, y, width, AATheme.CTRL_H, label, icon, Style.SECONDARY, onPress);
    }

    public static AAButton danger(int x, int y, int width, Component label, @Nullable AAIcon icon, Runnable onPress) {
        return new AAButton(x, y, width, AATheme.CTRL_H, label, icon, Style.DANGER, onPress);
    }

    /** A square 16-px icon button with no label; {@code description} is narrated and shown as its tooltip. */
    public static AAButton icon(int x, int y, AAIcon icon, Component description, Runnable onPress) {
        AAButton button = new AAButton(x, y, AATheme.CTRL_H, AATheme.CTRL_H, description, icon, Style.GHOST, onPress);
        button.iconOnly = true;
        return button.tooltip(description);
    }

    /** The width a labelled button wants: text plus 6 px either side, plus the icon if there is one. */
    public static int widthFor(Font font, Component label, boolean hasIcon) {
        return font.width(label) + 12 + (hasIcon ? AAIcon.SIZE + 4 : 0);
    }

    public AAButton tooltip(@Nullable Component text) {
        tooltip = text == null ? null : AATooltip.of(text);
        return this;
    }

    public AAButton setIcon(@Nullable AAIcon next) {
        icon = next;
        return this;
    }

    /** Tints the icon (0 = follow the label colour): a green play triangle, a red record dot. */
    public AAButton iconTint(int argb) {
        iconTint = argb;
        return this;
    }

    /** Draws only the icon, whatever the width; the message is still narrated. */
    public AAButton iconOnly(boolean only) {
        iconOnly = only;
        return this;
    }

    public AAButton setLatched(boolean on) {
        latched = on;
        return this;
    }

    public boolean isLatched() {
        return latched;
    }

    @Override
    public void setMessage(Component message) {
        super.setMessage(message);
        labelDirty = true;
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        labelDirty = true;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = width, h = height;
        boolean down = pressed || latched;
        boolean hot = isHovered && active;

        int body, border, fg;
        switch (style) {
            case PRIMARY -> {
                body = !active ? AATheme.RAISED : down ? AATheme.ACCENT_PRESSED : hot ? AATheme.ACCENT_HOVER
                        : AATheme.ACCENT;
                border = !active ? AATheme.BORDER : body;
                fg = active ? AATheme.TEXT_ON_ACCENT : AATheme.TEXT_DISABLED;
            }
            case DANGER -> {
                body = !active ? AATheme.PANEL : down ? AATheme.DANGER : hot ? AATheme.DANGER_HOVER
                        : AATheme.DANGER_DIM;
                border = !active ? AATheme.BORDER : hot || down ? body : AATheme.DANGER_BORDER;
                fg = !active ? AATheme.TEXT_DISABLED : hot || down ? 0xFFFFFFFF : AATheme.DANGER_TEXT;
            }
            case GHOST -> {
                body = !active ? 0 : latched ? AATheme.ACCENT_DIM : pressed ? AATheme.RAISED_PRESSED
                        : hot ? AATheme.RAISED_HOVER : 0;
                border = !active ? 0 : latched ? AATheme.ACCENT : hot || pressed ? AATheme.BORDER_STRONG : 0;
                fg = !active ? AATheme.TEXT_DISABLED : latched ? AATheme.ACCENT_HOVER : hot ? AATheme.TEXT
                        : AATheme.TEXT_DIM;
            }
            default -> {
                body = !active ? AATheme.PANEL : latched ? AATheme.ACCENT_DIM : pressed ? AATheme.RAISED_PRESSED
                        : hot ? AATheme.RAISED_HOVER : AATheme.RAISED;
                border = !active ? AATheme.BORDER : latched ? AATheme.ACCENT : hot ? AATheme.BORDER_STRONG
                        : AATheme.BORDER;
                fg = !active ? AATheme.TEXT_DISABLED : latched ? AATheme.ACCENT_HOVER : AATheme.TEXT;
            }
        }

        AATheme.rect(g, x + 1, y + 1, x + w - 1, y + h - 1, body);
        AATheme.outline(g, x, y, w, h, border);
        if (active && !down && style != Style.GHOST) {
            AATheme.rect(g, x + 1, y + 1, x + w - 1, y + 2, style == Style.PRIMARY ? 0x40FFFFFF : AATheme.HILITE);
        }
        if (AATheme.focusVisible(this)) {
            AATheme.focusRing(g, x, y, w, h);
        }

        Font font = Minecraft.getInstance().font;
        boolean showLabel = !iconOnly;
        if (showLabel && labelDirty) {
            int room = w - 8 - (icon != null ? AAIcon.SIZE + 4 : 0);
            label = AATheme.fit(font, getMessage().getString(), room);
            labelWidth = font.width(label);
            labelDirty = false;
        }
        if (showLabel && icon != null && (label.isEmpty() || w < 28)) {
            showLabel = false;
        }
        int nudge = pressed ? 1 : 0;
        int iconColor = iconTint != 0 && active ? iconTint : fg;
        if (!showLabel) {
            if (icon != null) {
                icon.drawCentered(g, x, y + nudge, w, h, iconColor);
            }
        } else {
            int content = labelWidth + (icon != null ? AAIcon.SIZE + 4 : 0);
            int cx = x + (w - content) / 2;
            if (icon != null) {
                icon.draw(g, cx, y + (h - AAIcon.SIZE) / 2 + nudge, iconColor);
                cx += AAIcon.SIZE + 4;
            }
            AATheme.text(g, font, label, cx, y + (h - 8) / 2 + nudge, fg);
        }
        if (tooltip != null) {
            tooltip.update(isHovered);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        pressed = true;
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        if (pressed) {
            pressed = false;
            // Fire on release inside the button, so a press can be abandoned by dragging off it.
            if (active && visible && mouseX >= getX() && mouseX < getX() + width && mouseY >= getY()
                    && mouseY < getY() + height) {
                onPress.run();
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (active && visible && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || keyCode == GLFW.GLFW_KEY_SPACE)) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            onPress.run();
            return true;
        }
        return false;
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) {
            pressed = false;
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
