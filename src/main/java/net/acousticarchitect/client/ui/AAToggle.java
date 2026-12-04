package net.acousticarchitect.client.ui;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * An on/off control with its label to the right: a sliding {@link Kind#SWITCH} for settings that take effect at
 * once, or a {@link Kind#CHECKBOX} for options in a form. The whole row is the click target.
 */
public class AAToggle extends AbstractWidget {
    public enum Kind { SWITCH, CHECKBOX }

    private static final int SWITCH_W = 18, SWITCH_H = 10, BOX = 10;

    private final Kind kind;
    private final BooleanConsumer onChange;
    private boolean value;
    /** Knob position 0..1, eased toward the value. */
    private float knob;
    private long lastFrame;
    @Nullable
    private AATooltip tooltip;
    private String label = "";
    private boolean labelDirty = true;

    public AAToggle(int x, int y, int width, Component label, Kind kind, boolean value, BooleanConsumer onChange) {
        super(x, y, width, AATheme.CTRL_H, label);
        this.kind = kind;
        this.value = value;
        this.knob = value ? 1f : 0f;
        this.onChange = onChange;
    }

    public static AAToggle toggle(int x, int y, int width, Component label, boolean value, BooleanConsumer onChange) {
        return new AAToggle(x, y, width, label, Kind.SWITCH, value, onChange);
    }

    public static AAToggle checkbox(int x, int y, int width, Component label, boolean value,
                                    BooleanConsumer onChange) {
        return new AAToggle(x, y, width, label, Kind.CHECKBOX, value, onChange);
    }

    public AAToggle tooltip(@Nullable Component text) {
        tooltip = text == null ? null : AATooltip.of(text);
        return this;
    }

    public boolean value() {
        return value;
    }

    /** Sets the value without calling the change listener. */
    public void setValue(boolean next) {
        value = next;
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        labelDirty = true;
    }

    @Override
    public void setMessage(Component message) {
        super.setMessage(message);
        labelDirty = true;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        float dt = lastFrame == 0 ? 1f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float target = value ? 1f : 0f;
        knob += (target - knob) * Math.min(1f, dt * 18f);
        if (Math.abs(target - knob) < 0.02f) {
            knob = target;
        }

        int x = getX(), y = getY();
        boolean hot = isHovered && active;
        int controlW;
        if (kind == Kind.SWITCH) {
            controlW = SWITCH_W;
            int ty = y + (height - SWITCH_H) / 2;
            int track = !active ? AATheme.PANEL : AATheme.mix(AATheme.WELL, AATheme.ACCENT, knob);
            int border = !active ? AATheme.BORDER
                    : AATheme.mix(hot ? AATheme.BORDER_STRONG : AATheme.BORDER, hot ? AATheme.ACCENT_HOVER
                    : AATheme.ACCENT, knob);
            AATheme.rect(g, x + 1, ty + 1, x + SWITCH_W - 1, ty + SWITCH_H - 1, track);
            AATheme.outline(g, x, ty, SWITCH_W, SWITCH_H, border);
            int travel = SWITCH_W - 4 - 6;
            int kx = x + 2 + Math.round(travel * knob);
            int knobColor = !active ? AATheme.TEXT_DISABLED : AATheme.mix(hot ? AATheme.TEXT : AATheme.TEXT_DIM,
                    0xFFFFFFFF, knob);
            AATheme.rect(g, kx, ty + 2, kx + 6, ty + SWITCH_H - 2, knobColor);
        } else {
            controlW = BOX;
            int by = y + (height - BOX) / 2;
            int body = !active ? AATheme.PANEL : value ? (hot ? AATheme.ACCENT_HOVER : AATheme.ACCENT) : AATheme.WELL;
            int border = !active ? AATheme.BORDER : value ? body : hot ? AATheme.BORDER_STRONG : AATheme.BORDER;
            AATheme.rect(g, x + 1, by + 1, x + BOX - 1, by + BOX - 1, body);
            AATheme.outline(g, x, by, BOX, BOX, border);
            if (value) {
                AAIcon.CHECK.draw(g, x + 1, by + 1, active ? AATheme.TEXT_ON_ACCENT : AATheme.TEXT_DISABLED);
            }
        }
        if (AATheme.focusVisible(this)) {
            AATheme.focusRing(g, x - 2, y, width + 2, height);
        }
        Font font = Minecraft.getInstance().font;
        if (labelDirty) {
            label = AATheme.fit(font, getMessage().getString(), width - controlW - 6);
            labelDirty = false;
        }
        AATheme.text(g, font, label, x + controlW + 6, y + AATheme.TEXT_DY,
                !active ? AATheme.TEXT_DISABLED : hot ? AATheme.TEXT : AATheme.TEXT_DIM);
        if (tooltip != null) {
            tooltip.update(isHovered);
        }
    }

    private void flip() {
        value = !value;
        onChange.accept(value);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        flip();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (active && visible && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || keyCode == GLFW.GLFW_KEY_SPACE)) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            flip();
            return true;
        }
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE,
                CommonComponents.optionStatus(getMessage(), value));
        if (active) {
            output.add(NarratedElementType.USAGE, Component.translatable(isFocused()
                    ? "narration.checkbox.usage.focused" : "narration.checkbox.usage.hovered"));
        }
    }
}
