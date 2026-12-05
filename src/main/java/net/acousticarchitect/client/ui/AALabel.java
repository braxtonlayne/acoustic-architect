package net.acousticarchitect.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Static text as a widget, so it can live in an {@link AAScrollPane} and scroll with the controls it captions.
 * {@link Kind#SECTION} is a small muted heading followed by a hairline to the right edge; {@link Kind#BODY} is
 * plain dimmed text; {@link Kind#VALUE} is bright text for read-only values; {@link Kind#WARN} is a warning icon
 * followed by amber text, for a problem with the values around it. It takes no clicks and no focus.
 */
public class AALabel extends AbstractWidget {
    public enum Kind { SECTION, BODY, VALUE, WARN }

    private Kind kind;
    private String text = "";
    private int textWidth;
    private boolean dirty = true;

    public AALabel(int x, int y, int width, Component text, Kind kind) {
        super(x, y, width, kind == Kind.SECTION ? 12 : AATheme.CTRL_H, text);
        this.kind = kind;
    }

    public static AALabel section(int x, int y, int width, String text) {
        return new AALabel(x, y, width, Component.literal(text), Kind.SECTION);
    }

    @Override
    public void setMessage(Component message) {
        super.setMessage(message);
        dirty = true;
    }

    /**
     * Changes the text and how it is shown, for a status line that turns into a warning. A section heading has its
     * own height, so a label cannot become one (or stop being one) after it was made.
     */
    public void show(Component message, Kind next) {
        if ((kind == Kind.SECTION) != (next == Kind.SECTION)) {
            throw new IllegalArgumentException("a label cannot change to or from a section heading");
        }
        kind = next;
        setMessage(message);
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        dirty = true;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        if (dirty) {
            String raw = getMessage().getString();
            text = AATheme.fit(font, kind == Kind.SECTION ? raw.toUpperCase(java.util.Locale.ROOT) : raw,
                    kind == Kind.WARN ? width - AAIcon.SIZE - 4 : width);
            textWidth = font.width(text);
            dirty = false;
        }
        int x = getX(), y = getY();
        if (kind == Kind.SECTION) {
            AATheme.rect(g, x + textWidth + 5, y + 6, x + width, y + 7, AATheme.BORDER);
            AATheme.text(g, font, text, x, y + 3, AATheme.TEXT_MUTED);
        } else if (kind == Kind.WARN) {
            AAIcon.WARNING.draw(g, x, y + (height - AAIcon.SIZE) / 2, AATheme.WARN);
            AATheme.text(g, font, text, x + AAIcon.SIZE + 4, y + AATheme.TEXT_DY, AATheme.WARN);
        } else {
            AATheme.text(g, font, text, x, y + AATheme.TEXT_DY, kind == Kind.VALUE ? AATheme.TEXT : AATheme.TEXT_DIM);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return false;
    }

    @Nullable
    @Override
    public ComponentPath nextFocusPath(FocusNavigationEvent event) {
        return null;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        // Captions are read out by the controls they label.
    }
}
