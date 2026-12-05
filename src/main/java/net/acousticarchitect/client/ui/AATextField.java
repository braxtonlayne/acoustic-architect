package net.acousticarchitect.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Vanilla's {@link EditBox} (so selection, clipboard, word movement and narration are all vanilla's) inside the
 * theme's inset frame, with an optional leading icon (a magnifier for search boxes) and a dimmed hint.
 *
 * <p>The box runs un-bordered and is drawn shifted by the padding; {@link #getInnerWidth} and
 * {@link #onClick} are adjusted to match so the caret still lands under the cursor.
 */
public class AATextField extends EditBox implements AATickable {
    private static final int PAD = 5;

    @Nullable
    private final AAIcon icon;
    private final int padLeft;
    @Nullable
    private AATooltip tooltip;
    private boolean invalid;

    public AATextField(Font font, int x, int y, int width, Component narration, @Nullable Component hint,
                       @Nullable AAIcon icon) {
        super(font, x, y, width, AATheme.CTRL_H, narration);
        this.icon = icon;
        this.padLeft = icon == null ? PAD : PAD + AAIcon.SIZE + 4;
        setBordered(false);
        setTextColor(AATheme.TEXT);
        setTextColorUneditable(AATheme.TEXT_DISABLED);
        if (hint != null) {
            setHint(hint.copy().withStyle(style -> style.withColor(AATheme.TEXT_MUTED & 0xFFFFFF)));
        }
    }

    public AATextField(Font font, int x, int y, int width, Component narration) {
        this(font, x, y, width, narration, null, null);
    }

    public AATextField tooltip(@Nullable Component text) {
        tooltip = text == null ? null : AATooltip.of(text);
        return this;
    }

    /** Marks what is typed as not usable: the text and the frame turn red until it is fixed. */
    public void setInvalid(boolean next) {
        if (next != invalid) {
            invalid = next;
            setTextColor(next ? AATheme.DANGER_TEXT : AATheme.TEXT);
        }
    }

    public boolean isInvalid() {
        return invalid;
    }

    @Override
    public int getInnerWidth() {
        return width - padLeft - PAD;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        super.onClick(mouseX - padLeft, mouseY);
    }

    @Override
    public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!isVisible()) {
            return;
        }
        int x = getX(), y = getY();
        boolean focused = isFocused();
        AATheme.well(g, x, y, width, height, invalid ? AATheme.DANGER_BORDER : focused ? AATheme.ACCENT
                : isHovered ? AATheme.BORDER_STRONG : AATheme.BORDER);
        if (icon != null) {
            icon.draw(g, x + PAD, y + (height - AAIcon.SIZE) / 2, focused ? AATheme.TEXT_DIM : AATheme.TEXT_MUTED);
        }
        g.pose().pushPose();
        g.pose().translate(padLeft, (height - 8) / 2f, 0f);
        super.renderWidget(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
        if (tooltip != null) {
            tooltip.update(isHovered);
        }
    }

    @Override
    public void aaTick() {
        tick();
    }
}
