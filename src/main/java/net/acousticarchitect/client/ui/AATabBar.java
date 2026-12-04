package net.acousticarchitect.client.ui;

import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * A row of text tabs over a hairline. The selected tab has bright text and a 2-px accent underline; a tab can be
 * disabled with a tooltip that says why (e.g. Import File when the server has uploads off). Tabs take their
 * natural width, or share the bar equally (with trimmed labels) when they would not fit.
 */
public class AATabBar extends AbstractWidget {
    private final Component[] titles;
    private final String[] labels;
    private final int[] tabX;
    private final int[] tabW;
    private final int[] textW;
    private final boolean[] enabled;
    private final AATooltip[] disabledWhy;
    private final IntConsumer onSelect;
    private int selected;
    private boolean laidOut;

    public AATabBar(int x, int y, int width, Component narration, int selected, IntConsumer onSelect,
                    Component... titles) {
        super(x, y, width, AATheme.TAB_H, narration);
        if (titles.length == 0) {
            throw new IllegalArgumentException("a tab bar needs at least one tab");
        }
        this.titles = titles.clone();
        int n = titles.length;
        labels = new String[n];
        tabX = new int[n];
        tabW = new int[n];
        textW = new int[n];
        enabled = new boolean[n];
        java.util.Arrays.fill(enabled, true);
        disabledWhy = new AATooltip[n];
        this.selected = Math.max(0, Math.min(n - 1, selected));
        this.onSelect = onSelect;
    }

    public int selected() {
        return selected;
    }

    /** Selects a tab without calling the listener. */
    public void setSelected(int index) {
        if (index >= 0 && index < titles.length) {
            selected = index;
        }
    }

    /** Greys a tab out; {@code why} is shown when the player hovers it. */
    public AATabBar setTabEnabled(int index, boolean on, @Nullable Component why) {
        enabled[index] = on;
        disabledWhy[index] = on || why == null ? null : AATooltip.of(why);
        return this;
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        laidOut = false;
    }

    private void layout(Font font) {
        int n = titles.length;
        int natural = 0;
        for (int i = 0; i < n; i++) {
            natural += font.width(titles[i]) + 12;
        }
        // Tight bars first give up padding (down to 2 px a side); only below that do tabs share the width
        // equally and trim their titles.
        int pad = 12;
        if (natural > width) {
            pad = (width - (natural - 12 * n)) / n;
        }
        int cursor = 0;
        for (int i = 0; i < n; i++) {
            int w = pad >= 4 ? font.width(titles[i]) + pad : (width * (i + 1) / n) - (width * i / n);
            tabX[i] = cursor;
            tabW[i] = w;
            labels[i] = AATheme.fit(font, titles[i].getString(), w - Math.min(6, Math.max(2, pad)));
            textW[i] = font.width(labels[i]);
            cursor += w;
        }
        laidOut = true;
    }

    private int tabAt(double mouseX, double mouseY) {
        if (mouseY < getY() || mouseY >= getY() + height) {
            return -1;
        }
        double rel = mouseX - getX();
        for (int i = 0; i < titles.length; i++) {
            if (rel >= tabX[i] && rel < tabX[i] + tabW[i]) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        if (!laidOut) {
            layout(font);
        }
        int x = getX(), y = getY();
        AATheme.rect(g, x, y + height - 1, x + width, y + height, AATheme.BORDER);
        int hover = isHovered ? tabAt(mouseX, mouseY) : -1;
        boolean ring = AATheme.focusVisible(this);
        for (int i = 0; i < titles.length; i++) {
            int tx = x + tabX[i], tw = tabW[i];
            boolean sel = i == selected, on = enabled[i] && active;
            if (sel) {
                AATheme.rect(g, tx, y, tx + tw, y + height - 1, AATheme.HILITE);
                AATheme.rect(g, tx + 2, y + height - 2, tx + tw - 2, y + height, ring ? AATheme.ACCENT_HOVER
                        : AATheme.ACCENT);
            } else if (i == hover && on) {
                AATheme.rect(g, tx, y, tx + tw, y + height - 1, AATheme.HOVER_WASH);
            }
            int color = !on ? AATheme.TEXT_DISABLED : sel ? AATheme.TEXT : i == hover ? AATheme.TEXT
                    : AATheme.TEXT_DIM;
            AATheme.text(g, font, labels[i], tx + (tw - textW[i]) / 2, y + AATheme.TEXT_DY - 1, color);
            if (disabledWhy[i] != null) {
                disabledWhy[i].update(i == hover);
            }
        }
    }

    private void select(int index) {
        if (index >= 0 && index < titles.length && enabled[index] && index != selected) {
            selected = index;
            onSelect.accept(index);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        select(tabAt(mouseX, mouseY));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!active || !visible) {
            return false;
        }
        int dir = keyCode == GLFW.GLFW_KEY_LEFT ? -1 : keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : 0;
        if (dir == 0) {
            return false;
        }
        for (int i = selected + dir; i >= 0 && i < titles.length; i += dir) {
            if (enabled[i]) {
                select(i);
                break;
            }
        }
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.translatable("gui.narrate.tab", titles[selected]));
        output.add(NarratedElementType.POSITION, Component.translatable("narrator.position.tab", selected + 1,
                titles.length));
    }
}
