package net.acousticarchitect.client.ui;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * A whole number between a minimum and a maximum: {@code [-] label  value [+]}.
 *
 * <ul>
 *   <li>The steppers change it by 1 (10 with Shift) and repeat while held.</li>
 *   <li>Wheel and Up/Down do the same.</li>
 *   <li>With keyboard focus, typing digits replaces the value; Enter (or leaving the field) commits it clamped to
 *       the range, Escape puts the old value back.</li>
 *   <li>A field may have an {@link #openEnd open end}: one value just outside the range that is shown as a word
 *       ("off", "no limit"). Stepping past that end of the range, or clearing the field, selects it.</li>
 * </ul>
 */
public class AANumberField extends AbstractWidget implements AATickable {
    private static final int STEPPER_W = 14;

    private final int min, max;
    private final IntConsumer onChange;
    private final String suffix;
    private int value;

    /** Digits typed so far while editing; empty when not editing. */
    private final StringBuilder typed = new StringBuilder(11);
    private boolean editing;
    private int blink;

    private int heldDir;
    private int heldTicks;

    private final AATextBuf valueText = new AATextBuf(16);
    private boolean valueDirty = true;
    private String label = "";
    private boolean labelDirty = true;
    @Nullable
    private AATooltip tooltip;

    private boolean open;
    private int openValue, resumeValue;
    private String openText = "";

    public AANumberField(int x, int y, int width, Component label, int min, int max, int value, String suffix,
                         IntConsumer onChange) {
        super(x, y, width, AATheme.CTRL_H, label);
        if (max < min) {
            throw new IllegalArgumentException("number field needs max >= min");
        }
        this.min = min;
        this.max = max;
        this.suffix = suffix;
        this.value = clamp(value);
        this.onChange = onChange;
    }

    public AANumberField(int x, int y, int width, Component label, int min, int max, int value,
                         IntConsumer onChange) {
        this(x, y, width, label, min, max, value, "", onChange);
    }

    public AANumberField tooltip(@Nullable Component text) {
        tooltip = text == null ? null : AATooltip.of(text);
        return this;
    }

    /**
     * Gives the field an open end: {@code openValue} (outside {@code min..max}) is a valid value shown as
     * {@code text}. The first step away from it lands on {@code resume}. Call {@link #setValue} afterwards if the
     * field should start on the open value (the constructor clamped it into the range).
     */
    public AANumberField openEnd(int openValue, int resume, String text) {
        if (openValue >= min && openValue <= max) {
            throw new IllegalArgumentException("the open value must lie outside the range");
        }
        this.open = true;
        this.openValue = openValue;
        this.resumeValue = Math.max(min, Math.min(max, resume));
        this.openText = text;
        valueDirty = true;
        return this;
    }

    private int clamp(long v) {
        if (open && v == openValue) {
            return openValue;
        }
        return (int) Math.max(min, Math.min(max, v));
    }

    /**
     * The value {@code delta} steps away from {@code value} in a field of {@code min..max}. With an open end
     * ({@code open}): stepping out of the range on the open value's side selects it, and any step from the open
     * value lands on {@code resume}.
     */
    public static int step(int value, long delta, int min, int max, boolean open, int openValue, int resume) {
        if (open && value == openValue) {
            return delta == 0 ? value : resume;
        }
        long next = value + delta;
        if (open && ((openValue < min && next < min) || (openValue > max && next > max))) {
            return openValue;
        }
        return (int) Math.max(min, Math.min(max, next));
    }

    private int stepped(long delta) {
        return step(value, delta, min, max, open, openValue, resumeValue);
    }

    public int value() {
        return value;
    }

    /** Sets the value without calling the change listener. */
    public void setValue(int next) {
        int c = clamp(next);
        if (c != value) {
            value = c;
            valueDirty = true;
        }
    }

    private void change(long next) {
        int c = clamp(next);
        if (c != value) {
            value = c;
            valueDirty = true;
            onChange.accept(c);
        }
    }

    private void commit() {
        if (!editing) {
            return;
        }
        editing = false;
        valueDirty = true;
        if (typed.length() > 0 && !(typed.length() == 1 && typed.charAt(0) == '-')) {
            boolean negative = typed.charAt(0) == '-';
            long parsed = 0;
            for (int i = negative ? 1 : 0; i < typed.length(); i++) {
                parsed = parsed * 10 + (typed.charAt(i) - '0');
            }
            change(negative ? -parsed : parsed);
        } else if (open && typed.length() == 0) {
            // An emptied field means the open end: "no limit", "off".
            change(openValue);
        }
        typed.setLength(0);
    }

    private void cancel() {
        editing = false;
        typed.setLength(0);
        valueDirty = true;
    }

    // ---- render -----------------------------------------------------------------------------------------------

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        labelDirty = true;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = width, h = height;
        boolean focused = isFocused();
        boolean hot = isHovered && active;
        AATheme.well(g, x, y, w, h, editing ? AATheme.ACCENT : hot ? AATheme.BORDER_STRONG : AATheme.BORDER);

        int zone = !hot ? 0 : mouseX < x + STEPPER_W ? -1 : mouseX >= x + w - STEPPER_W ? 1 : 0;
        stepper(g, x + 1, y + 1, AAIcon.MINUS, zone == -1, heldDir == -1, stepped(-1) != value);
        stepper(g, x + w - STEPPER_W, y + 1, AAIcon.PLUS, zone == 1, heldDir == 1, stepped(1) != value);
        if (focused && !editing && AATheme.focusVisible(this)) {
            AATheme.focusRing(g, x, y, w, h);
        }

        Font font = Minecraft.getInstance().font;
        if (valueDirty) {
            StringBuilder sb = valueText.clear().sb;
            if (editing) {
                sb.append(typed);
            } else if (open && value == openValue) {
                sb.append(openText);
            } else {
                if (value < 0) {
                    sb.append('-');
                }
                TimeFormat.digits(sb, Math.abs((long) value)).append(suffix);
            }
            valueText.width = font.width(valueText);
            valueDirty = false;
            labelDirty = true;
        }
        int textLeft = x + STEPPER_W + 4, textRight = x + w - STEPPER_W - 4;
        if (labelDirty) {
            label = AATheme.fit(font, getMessage().getString(), textRight - textLeft - valueText.width - 6);
            labelDirty = false;
        }
        AATheme.text(g, font, label, textLeft, y + AATheme.TEXT_DY, active ? AATheme.TEXT_DIM
                : AATheme.TEXT_DISABLED);
        int vx = textRight - valueText.width;
        AATheme.text(g, font, valueText, vx, y + AATheme.TEXT_DY, active ? AATheme.TEXT : AATheme.TEXT_DISABLED);
        if (editing && blink / 6 % 2 == 0) {
            AATheme.rect(g, textRight + 1, y + 3, textRight + 2, y + h - 3, AATheme.TEXT);
        }
        if (tooltip != null) {
            tooltip.update(isHovered && !editing && heldDir == 0);
        }
    }

    private void stepper(GuiGraphics g, int x, int y, AAIcon icon, boolean hovered, boolean held, boolean usable) {
        int w = STEPPER_W - 1, h = height - 2;
        boolean on = usable && active;
        AATheme.rect(g, x, y, x + w, y + h, !on ? AATheme.PANEL : held ? AATheme.RAISED_PRESSED
                : hovered ? AATheme.RAISED_HOVER : AATheme.RAISED);
        icon.drawCentered(g, x, y, w, h, !on ? AATheme.TEXT_DISABLED : hovered ? AATheme.TEXT : AATheme.TEXT_DIM);
    }

    // ---- input ------------------------------------------------------------------------------------------------

    private static int stepSize() {
        return Screen.hasShiftDown() ? 10 : 1;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        commit();
        int dir = mouseX < getX() + STEPPER_W ? -1 : mouseX >= getX() + width - STEPPER_W ? 1 : 0;
        heldDir = dir;
        heldTicks = 0;
        if (dir != 0) {
            change(stepped(dir * stepSize()));
        }
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        heldDir = 0;
    }

    @Override
    public void aaTick() {
        blink++;
        if (heldDir != 0 && ++heldTicks > 8 && heldTicks % 2 == 0) {
            change(stepped(heldDir * stepSize()));
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!active || !visible || delta == 0) {
            return false;
        }
        commit();
        change(stepped((delta > 0 ? 1 : -1) * stepSize()));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!active || !visible) {
            return false;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_UP -> {
                commit();
                change(stepped(stepSize()));
            }
            case GLFW.GLFW_KEY_DOWN -> {
                commit();
                change(stepped(-stepSize()));
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (!editing) {
                    return false;
                }
                commit();
            }
            case GLFW.GLFW_KEY_ESCAPE -> {
                if (!editing) {
                    return false;
                }
                cancel();
            }
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (!editing) {
                    editing = true;
                    typed.setLength(0);
                } else if (typed.length() > 0) {
                    typed.setLength(typed.length() - 1);
                }
                blink = 0;
                valueDirty = true;
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (!active || !visible || !isFocused()) {
            return false;
        }
        boolean digit = codePoint >= '0' && codePoint <= '9';
        boolean sign = codePoint == '-' && min < 0 && (!editing || typed.length() == 0);
        if (!digit && !sign) {
            return false;
        }
        if (!editing) {
            editing = true;
            typed.setLength(0);
        }
        if (typed.length() < 10) {
            typed.append(codePoint);
        }
        blink = 0;
        valueDirty = true;
        return true;
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) {
            commit();
            heldDir = 0;
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.empty().append(getMessage()).append(": ")
                .append(open && value == openValue ? openText : Integer.toString(value) + suffix));
    }
}
