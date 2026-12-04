package net.acousticarchitect.client.ui;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import net.minecraft.Util;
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
 * A value bar: the whole control is the track, filled up to the value, with the label on the left and the live
 * value on the right (the compact slider of DAWs and 3D tools, which reads better in a dense inspector than a
 * thin rail with a knob).
 *
 * <ul>
 *   <li>Click or drag sets the value under the cursor; hold Shift while dragging for 10× finer movement.</li>
 *   <li>Wheel and Left/Right step by about 2% of the range; with Shift they move one {@code step}.</li>
 *   <li>Home/End jump to the ends; double-click resets to the default value.</li>
 * </ul>
 * The value text is rebuilt only when the value changes.
 */
public class AASlider extends AbstractWidget {
    /** Writes a value for display, e.g. {@code "1.25×"} or {@code "350 ms"}. */
    @FunctionalInterface
    public interface Formatter {
        void format(float value, StringBuilder out);
    }

    private final float min, max, step;
    private final Formatter formatter;
    private final FloatConsumer onChange;
    private float value;
    private float defaultValue;
    /** The un-snapped position while dragging, so fine adjustment accumulates below one step. */
    private double dragValue;
    private boolean dragging;
    private long lastClickTime;
    @Nullable
    private AATooltip tooltip;

    private final AATextBuf valueText = new AATextBuf(12);
    private boolean valueDirty = true;
    private String label = "";
    private int labelWidth;
    private boolean labelDirty = true;

    public AASlider(int x, int y, int width, Component label, float min, float max, float step, float value,
                    Formatter formatter, FloatConsumer onChange) {
        super(x, y, width, AATheme.CTRL_H, label);
        if (!(max > min) || !(step > 0f)) {
            throw new IllegalArgumentException("slider needs max > min and step > 0");
        }
        this.min = min;
        this.max = max;
        this.step = step;
        this.formatter = formatter;
        this.onChange = onChange;
        this.value = snap(value, min, max, step);
        this.defaultValue = this.value;
    }

    // ---- formatters -------------------------------------------------------------------------------------------

    /** Whole numbers with a suffix: {@code 350 ms}, {@code 64 blocks}. */
    public static Formatter integer(String suffix) {
        return (v, out) -> {
            int n = Math.round(v);
            if (n < 0) {
                out.append('-');
            }
            TimeFormat.digits(out, Math.abs(n)).append(suffix);
        };
    }

    /** Fixed decimals (0–3) with a suffix: {@code 1.25×}, {@code -3.5 dB}. */
    public static Formatter decimals(int places, String suffix) {
        int scale = places <= 0 ? 1 : places == 1 ? 10 : places == 2 ? 100 : 1000;
        return (v, out) -> {
            long scaled = Math.round((double) v * scale);
            if (scaled < 0) {
                out.append('-');
                scaled = -scaled;
            }
            TimeFormat.digits(out, scaled / scale);
            if (scale > 1) {
                out.append('.');
                for (int div = scale / 10; div > 0; div /= 10) {
                    out.append((char) ('0' + scaled / div % 10));
                }
            }
            out.append(suffix);
        };
    }

    /** A 0..1 (or 0..2) value shown as a percentage. */
    public static Formatter percent() {
        return (v, out) -> TimeFormat.digits(out, Math.round(v * 100f)).append('%');
    }

    // ---- value ------------------------------------------------------------------------------------------------

    /** {@code v} clamped to the range and rounded to the nearest step counted from {@code min}. */
    public static float snap(float v, float min, float max, float step) {
        float clamped = Math.max(min, Math.min(max, v));
        if (clamped >= max) {
            // The maximum is always reachable, even when the step does not divide the range.
            return max;
        }
        float snapped = min + Math.round((clamped - min) / step) * step;
        return Math.max(min, Math.min(max, snapped));
    }

    public float value() {
        return value;
    }

    /** Sets the value without calling the change listener. */
    public void setValue(float next) {
        float snapped = snap(next, min, max, step);
        if (snapped != value) {
            value = snapped;
            valueDirty = true;
        }
    }

    public AASlider defaultValue(float v) {
        defaultValue = snap(v, min, max, step);
        return this;
    }

    public AASlider tooltip(@Nullable Component text) {
        tooltip = text == null ? null : AATooltip.of(text);
        return this;
    }

    private void change(float next) {
        float snapped = snap(next, min, max, step);
        if (snapped != value) {
            value = snapped;
            valueDirty = true;
            onChange.accept(snapped);
        }
    }

    private float coarseStep() {
        float coarse = (max - min) / 50f;
        return Math.max(step, Math.round(coarse / step) * step);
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
        boolean hot = (isHovered || dragging) && active;
        Font font = Minecraft.getInstance().font;
        if (valueDirty) {
            formatter.format(value, valueText.clear().sb);
            valueText.width = font.width(valueText);
            valueDirty = false;
            labelDirty = true;
        }
        if (labelDirty) {
            label = AATheme.fit(font, getMessage().getString(), w - 14 - valueText.width);
            labelWidth = font.width(label);
            labelDirty = false;
        }
        AATheme.well(g, x, y, w, h, hot ? AATheme.BORDER_STRONG : AATheme.BORDER);
        float t = (value - min) / (max - min);
        int inner = w - 2;
        int fill = Math.round(inner * t);
        if (active) {
            AATheme.rect(g, x + 1, y + 1, x + 1 + fill, y + h - 1, dragging ? 0xFF4A3B78 : AATheme.ACCENT_DIM);
            // The bright edge of the fill is the thumb. Where it would run through the label or the value it
            // shrinks to a cap at the top and bottom, so the text stays readable at every value.
            int edge = Math.max(x + 1, Math.min(x + w - 3, x + 1 + fill - 1));
            int thumb = hot ? AATheme.ACCENT_HOVER : AATheme.ACCENT;
            boolean overText = edge + 2 > x + 4 && edge < x + 6 + labelWidth
                    || edge + 2 > x + w - 6 - valueText.width && edge < x + w - 4;
            if (overText) {
                AATheme.rect(g, edge, y + 1, edge + 2, y + 3, thumb);
                AATheme.rect(g, edge, y + h - 3, edge + 2, y + h - 1, thumb);
            } else {
                AATheme.rect(g, edge, y + 1, edge + 2, y + h - 1, thumb);
            }
        } else {
            AATheme.rect(g, x + 1, y + 1, x + 1 + fill, y + h - 1, AATheme.RAISED);
        }
        if (AATheme.focusVisible(this)) {
            AATheme.focusRing(g, x, y, w, h);
        }
        AATheme.text(g, font, label, x + 5, y + AATheme.TEXT_DY, active ? AATheme.TEXT_DIM : AATheme.TEXT_DISABLED);
        AATheme.text(g, font, valueText, x + w - 5 - valueText.width, y + AATheme.TEXT_DY,
                active ? AATheme.TEXT : AATheme.TEXT_DISABLED);
        if (tooltip != null) {
            tooltip.update(isHovered && !dragging);
        }
    }

    // ---- input ------------------------------------------------------------------------------------------------

    private double valueAt(double mouseX) {
        double t = (mouseX - (getX() + 1)) / Math.max(1, width - 2);
        return min + Math.max(0.0, Math.min(1.0, t)) * (max - min);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        long now = Util.getMillis();
        if (now - lastClickTime < 250L) {
            lastClickTime = 0L;
            dragging = false;
            change(defaultValue);
            return;
        }
        lastClickTime = now;
        dragging = true;
        if (Screen.hasShiftDown()) {
            dragValue = value;
        } else {
            dragValue = valueAt(mouseX);
            change((float) dragValue);
        }
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
        if (!dragging) {
            return;
        }
        if (Screen.hasShiftDown()) {
            dragValue += dragX / Math.max(1, width - 2) * (max - min) * 0.1;
            dragValue = Math.max(min, Math.min(max, dragValue));
        } else {
            dragValue = valueAt(mouseX);
        }
        change((float) dragValue);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        dragging = false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!active || !visible || delta == 0) {
            return false;
        }
        change(value + (float) Math.signum(delta) * (Screen.hasShiftDown() ? step : coarseStep()));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!active || !visible) {
            return false;
        }
        float amount = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? step : coarseStep();
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> change(value - amount);
            case GLFW.GLFW_KEY_RIGHT -> change(value + amount);
            case GLFW.GLFW_KEY_HOME -> change(min);
            case GLFW.GLFW_KEY_END -> change(max);
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) {
            dragging = false;
        }
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager handler) {
        // Silent: a click per drag start is noise in an audio tool.
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.translatable("gui.narrate.slider",
                Component.empty().append(getMessage()).append(": ").append(valueText.sb.toString())));
        if (active) {
            output.add(NarratedElementType.USAGE, Component.translatable(isFocused()
                    ? "narration.slider.usage.focused" : "narration.slider.usage.hovered"));
        }
    }
}
