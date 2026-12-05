package net.acousticarchitect.client.ui;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.acousticarchitect.core.zone.Falloff;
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
 * The falloff curve editor: a small graph of gain (up) against distance (right) that draws the chosen
 * {@link Falloff} out to the attenuation distance.
 *
 * <ul>
 *   <li>Drag the end point (the square where the curve reaches silence) to set the attenuation distance; the axis
 *       rescales when the drag ends, so there is always room to drag further.</li>
 *   <li>Click anywhere else on the graph to step to the next curve.</li>
 *   <li>With keyboard focus: Left/Right change the distance by 1 (Shift: 8), Up/Down or Enter step the curve. The
 *       wheel changes the distance.</li>
 * </ul>
 * The curve is turned into one pixel row per column when the curve, the distance or the size changes
 * ({@link FalloffGraphMath#curve}); drawing only reads that array.
 */
public class AAFalloffGraph extends AbstractWidget {
    /** The height the editor is designed for: three control rows and the gaps between them. */
    public static final int HEIGHT = 3 * AATheme.CTRL_H + 2 * AATheme.GAP;
    private static final int INSET = 6, TOP = 15, BOTTOM = 6;

    private final String[] names;
    private final String unit;
    private final FloatConsumer onDistance;
    private final Consumer<Falloff> onFalloff;
    private Falloff falloff;
    private float distance;
    private float axisMax;
    private boolean dragging;
    @Nullable
    private AATooltip tooltip;

    private int[] rows = new int[0];
    private int endColumn;
    private boolean curveDirty = true;
    private final AATextBuf readout = new AATextBuf(16);
    private final AATextBuf axisText = new AATextBuf(8);
    private boolean textDirty = true;
    private String title = "";
    private boolean titleDirty = true;

    /**
     * @param nameOf     display name of a curve
     * @param unit       what follows the distance in the readout, e.g. {@code " blocks"}
     * @param onDistance called with the new attenuation distance while the end point is dragged
     * @param onFalloff  called when another curve is chosen
     */
    public AAFalloffGraph(int x, int y, int width, Component label, Function<Falloff, Component> nameOf, String unit,
                          Falloff falloff, float distance, FloatConsumer onDistance, Consumer<Falloff> onFalloff) {
        super(x, y, width, HEIGHT, label);
        Falloff[] all = Falloff.values();
        names = new String[all.length];
        for (int i = 0; i < all.length; i++) {
            names[i] = nameOf.apply(all[i]).getString();
        }
        this.unit = unit;
        this.falloff = falloff;
        this.distance = clampDistance(distance);
        this.axisMax = FalloffGraphMath.axisMax(this.distance);
        this.onDistance = onDistance;
        this.onFalloff = onFalloff;
    }

    private static float clampDistance(float d) {
        return Math.max(FalloffGraphMath.MIN_DISTANCE, Math.min(FalloffGraphMath.MAX_DISTANCE, d));
    }

    public AAFalloffGraph tooltip(@Nullable Component text) {
        tooltip = text == null ? null : AATooltip.of(text);
        return this;
    }

    public Falloff falloff() {
        return falloff;
    }

    public float distance() {
        return distance;
    }

    /** Shows another curve without calling the listener (the dropdown beside the graph changed). */
    public void setFalloff(Falloff next) {
        if (next != falloff) {
            falloff = next;
            curveDirty = true;
            titleDirty = true;
        }
    }

    /** Shows another distance without calling the listener (the distance slider changed). */
    public void setDistance(float next) {
        float d = clampDistance(next);
        if (d != distance) {
            distance = d;
            if (!dragging) {
                axisMax = FalloffGraphMath.axisMax(d);
            }
            curveDirty = true;
            textDirty = true;
        }
    }

    private void changeDistance(float next) {
        float d = clampDistance(next);
        if (d != distance) {
            distance = d;
            curveDirty = true;
            textDirty = true;
            onDistance.accept(d);
        }
    }

    private void cycle(int steps) {
        falloff = FalloffGraphMath.cycle(falloff, steps);
        curveDirty = true;
        titleDirty = true;
        onFalloff.accept(falloff);
    }

    // ---- geometry ---------------------------------------------------------------------------------------------

    private int plotX() {
        return getX() + INSET;
    }

    private int plotY() {
        return getY() + TOP;
    }

    private int plotW() {
        return Math.max(2, width - INSET * 2);
    }

    private int plotH() {
        return Math.max(2, height - TOP - BOTTOM);
    }

    private int handleX() {
        return plotX() + FalloffGraphMath.columnOf(distance, axisMax, plotW());
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        curveDirty = true;
        titleDirty = true;
    }

    // ---- render -----------------------------------------------------------------------------------------------

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = width, h = height;
        int px = plotX(), py = plotY(), pw = plotW(), ph = plotH();
        Font font = Minecraft.getInstance().font;
        if (curveDirty) {
            if (rows.length < pw) {
                rows = new int[pw];
            }
            endColumn = FalloffGraphMath.curve(falloff, distance, axisMax, pw, ph, rows);
            curveDirty = false;
        }
        if (textDirty) {
            TimeFormat.digits(readout.clear().sb, Math.round(distance)).append(unit);
            readout.width = font.width(readout);
            TimeFormat.digits(axisText.clear().sb, Math.round(axisMax));
            axisText.width = font.width(axisText);
            textDirty = false;
            titleDirty = true;
        }
        if (titleDirty) {
            title = AATheme.fit(font, names[falloff.ordinal()], w - 14 - readout.width);
            titleDirty = false;
        }
        boolean hot = (isHovered || dragging) && active;
        boolean overHandle = active && (dragging || (isHovered && FalloffGraphMath.grabsHandle(mouseX, handleX())));
        AATheme.well(g, x, y, w, h, dragging ? AATheme.ACCENT : hot ? AATheme.BORDER_STRONG : AATheme.BORDER);

        // Grid: full and half gain, the quarters of the axis, and the baseline.
        int bottom = py + ph - 1;
        AATheme.rect(g, px, py, px + pw, py + 1, AATheme.WAVE_GRID);
        AATheme.rect(g, px, py + ph / 2, px + pw, py + ph / 2 + 1, AATheme.WAVE_GRID);
        for (int q = 1; q < 4; q++) {
            int gx = px + (pw - 1) * q / 4;
            AATheme.rect(g, gx, py, gx + 1, bottom, AATheme.WAVE_GRID);
        }
        AATheme.rect(g, px, bottom, px + pw, bottom + 1, AATheme.BORDER_STRONG);

        // The curve: a wash under it, then the line, one column at a time from the rows worked out above.
        int line = !active ? AATheme.TEXT_DISABLED : hot ? AATheme.ACCENT_HOVER : AATheme.ACCENT;
        int wash = active ? AATheme.ACCENT_WASH : 0;
        int[] r = rows;
        for (int c = 0; c <= endColumn; c++) {
            int top = py + r[c];
            if (top < bottom) {
                AATheme.rect(g, px + c, top, px + c + 1, bottom, wash);
            }
            int next = c < endColumn ? py + r[c + 1] : top;
            int from = Math.min(top, next), to = Math.max(top, next);
            AATheme.rect(g, px + c, from, px + c + 1, to + 1, line);
        }

        // The end point: where the sound is gone. This is what gets dragged.
        int hx = px + endColumn;
        AATheme.rect(g, hx, py, hx + 1, bottom, overHandle ? AATheme.WAVE_CENTER : AATheme.WAVE_GRID);
        int knob = !active ? AATheme.TEXT_DISABLED : overHandle ? AATheme.TEXT : AATheme.ACCENT_HOVER;
        AATheme.rect(g, hx - 2, bottom - 2, hx + 3, bottom + 3, AATheme.BORDER_DARK);
        AATheme.rect(g, hx - 1, bottom - 1, hx + 2, bottom + 2, knob);

        if (AATheme.focusVisible(this)) {
            AATheme.focusRing(g, x, y, w, h);
        }
        AATheme.text(g, font, title, x + 5, y + AATheme.TEXT_DY, active ? AATheme.TEXT_DIM : AATheme.TEXT_DISABLED);
        AATheme.text(g, font, readout, x + w - 5 - readout.width, y + AATheme.TEXT_DY,
                active ? AATheme.TEXT : AATheme.TEXT_DISABLED);
        // The axis maximum, tucked under the top grid line at the right edge, when the end point is not there.
        if (endColumn < pw - axisText.width - 8) {
            AATheme.text(g, font, axisText, px + pw - axisText.width, py + 3, AATheme.TEXT_DISABLED);
        }
        if (tooltip != null) {
            tooltip.update(isHovered && !dragging);
        }
    }

    // ---- input ------------------------------------------------------------------------------------------------

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (FalloffGraphMath.grabsHandle(mouseX, handleX())) {
            dragging = true;
        } else {
            cycle(1);
        }
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
        if (dragging) {
            changeDistance(FalloffGraphMath.distanceAt(mouseX, plotX(), axisMax, plotW()));
        }
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        endDrag();
    }

    private void endDrag() {
        if (dragging) {
            dragging = false;
            float axis = FalloffGraphMath.axisMax(distance);
            if (axis != axisMax) {
                axisMax = axis;
                curveDirty = true;
                textDirty = true;
            }
        }
    }

    private void nudge(float by) {
        changeDistance(distance + by);
        if (!dragging) {
            float axis = FalloffGraphMath.axisMax(distance);
            if (axis != axisMax) {
                axisMax = axis;
                curveDirty = true;
                textDirty = true;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!active || !visible || delta == 0) {
            return false;
        }
        nudge((float) Math.signum(delta) * (Screen.hasShiftDown() ? 8f : 1f));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!active || !visible) {
            return false;
        }
        float amount = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? 8f : 1f;
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> nudge(-amount);
            case GLFW.GLFW_KEY_RIGHT -> nudge(amount);
            case GLFW.GLFW_KEY_UP -> cycle(-1);
            case GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> cycle(1);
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
            endDrag();
        }
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager handler) {
        // Silent, like the sliders: a click per drag is noise in an audio tool.
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.empty().append(getMessage()).append(": ")
                .append(names[falloff.ordinal()]).append(", ").append(readout.sb.toString()));
    }
}
