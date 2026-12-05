package net.acousticarchitect.client.ui;

import it.unimi.dsi.fastutil.floats.FloatConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * A sound cone seen from above, north at the top: the bright wedge is the inner angle (full volume), the dim wedge
 * around it the outer angle (fading), and the disc behind them is as bright as the volume left outside the cone.
 * Click or drag in the diagram to aim the cone (yaw, in steps of 5 degrees) unless aiming is {@link #setAimable off}
 * because the cone follows its block.
 *
 * <p>The wedges' rim points are worked out when a value changes ({@link ConeMath#wedge}); drawing only reads them.
 */
public class AAConeDiagram extends AbstractWidget {
    public static final int HEIGHT = 3 * AATheme.CTRL_H + 2 * AATheme.GAP;
    private static final float YAW_STEP = 5f;

    private final String north;
    private final FloatConsumer onYaw;
    private float yaw, inner, outer, outerGain;
    private boolean aimable = true;
    private boolean dragging;
    @Nullable
    private AATooltip tooltip;

    private final float[] discPoints = new float[ConeMath.MAX_POINTS * 2];
    private final float[] outerPoints = new float[ConeMath.MAX_POINTS * 2];
    private final float[] innerPoints = new float[ConeMath.MAX_POINTS * 2];
    private int discCount, outerCount, innerCount;
    private float axisX, axisY;
    private boolean dirty = true;
    private int northWidth = -1;

    /**
     * @param north the one-letter mark for north
     * @param onYaw called with the new yaw while the cone is dragged around
     */
    public AAConeDiagram(int x, int y, int width, Component label, String north, float yaw, float inner, float outer,
                         float outerGain, FloatConsumer onYaw) {
        super(x, y, width, HEIGHT, label);
        this.north = north;
        this.yaw = yaw;
        this.inner = inner;
        this.outer = outer;
        this.outerGain = outerGain;
        this.onYaw = onYaw;
    }

    public AAConeDiagram tooltip(@Nullable Component text) {
        tooltip = text == null ? null : AATooltip.of(text);
        return this;
    }

    /** Shows other values without calling the listener (the sliders beside the diagram changed). */
    public void setCone(float yaw, float inner, float outer, float outerGain) {
        if (yaw != this.yaw || inner != this.inner || outer != this.outer || outerGain != this.outerGain) {
            this.yaw = yaw;
            this.inner = inner;
            this.outer = outer;
            this.outerGain = outerGain;
            dirty = true;
        }
    }

    /** Whether clicking in the diagram aims the cone. */
    public void setAimable(boolean next) {
        aimable = next;
        if (!next) {
            dragging = false;
        }
    }

    public float yaw() {
        return yaw;
    }

    private float centerX() {
        return getX() + width * 0.5f;
    }

    private float centerY() {
        return getY() + height * 0.5f + 3f;
    }

    private float radius() {
        return Math.max(4f, Math.min(width - 8, height - 16) * 0.5f);
    }

    @Override
    public void setX(int x) {
        if (x != getX()) {
            dirty = true;
        }
        super.setX(x);
    }

    @Override
    public void setY(int y) {
        if (y != getY()) {
            dirty = true;
        }
        super.setY(y);
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        dirty = true;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = width, h = height;
        float cx = centerX(), cy = centerY(), radius = radius();
        Font font = Minecraft.getInstance().font;
        if (northWidth < 0) {
            northWidth = font.width(north);
        }
        if (dirty) {
            discCount = ConeMath.wedge(0f, 360f, radius, cx, cy, discPoints);
            outerCount = ConeMath.wedge(yaw, outer, radius, cx, cy, outerPoints);
            innerCount = ConeMath.wedge(yaw, Math.min(inner, outer), radius, cx, cy, innerPoints);
            axisX = ConeMath.rimX(yaw, radius + 2f, cx);
            axisY = ConeMath.rimY(yaw, radius + 2f, cy);
            dirty = false;
        }
        boolean hot = (isHovered || dragging) && active && aimable;
        AATheme.well(g, x, y, w, h, dragging ? AATheme.ACCENT : hot ? AATheme.BORDER_STRONG : AATheme.BORDER);
        int behind = active ? AATheme.mix(AATheme.RAISED, AATheme.ACCENT_DIM, outerGain) : AATheme.RAISED;
        fan(g, cx, cy, discPoints, discCount, behind);
        fan(g, cx, cy, outerPoints, outerCount, active ? AATheme.ACCENT_DIM : AATheme.RAISED_HOVER);
        fan(g, cx, cy, innerPoints, innerCount, !active ? AATheme.BORDER_STRONG : hot ? AATheme.ACCENT
                : AATheme.ACCENT_PRESSED);
        AATheme.line(g, cx, cy, axisX, axisY, 1f, active ? AATheme.TEXT : AATheme.TEXT_DISABLED);
        int ix = Math.round(cx), iy = Math.round(cy);
        AATheme.rect(g, ix - 1, iy - 1, ix + 2, iy + 2, active ? AATheme.TEXT : AATheme.TEXT_DISABLED);
        if (AATheme.focusVisible(this)) {
            AATheme.focusRing(g, x, y, w, h);
        }
        AATheme.text(g, font, north, Math.round(cx - northWidth * 0.5f), y + 2, AATheme.TEXT_MUTED);
        if (tooltip != null) {
            tooltip.update(isHovered && !dragging);
        }
    }

    /** A filled wedge: one thin triangle per rim segment, all from the centre. */
    private static void fan(GuiGraphics g, float cx, float cy, float[] points, int count, int argb) {
        for (int i = 0; i + 1 < count; i++) {
            float ax = points[i * 2], ay = points[i * 2 + 1], bx = points[i * 2 + 2], by = points[i * 2 + 3];
            AATheme.quad2d(g, cx, cy, ax, ay, bx, by, bx, by, argb);
        }
    }

    private void aim(double mouseX, double mouseY) {
        float next = ConeMath.snapYaw(ConeMath.yawAt(mouseX - centerX(), mouseY - centerY()), YAW_STEP);
        if (next != yaw) {
            yaw = next;
            dirty = true;
            onYaw.accept(next);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (aimable) {
            dragging = true;
            aim(mouseX, mouseY);
        }
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
        if (dragging) {
            aim(mouseX, mouseY);
        }
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        dragging = false;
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
        // Silent, like the sliders.
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
