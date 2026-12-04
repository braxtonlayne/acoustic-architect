package net.acousticarchitect.client.ui;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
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
 * A chooser for one of a fixed set of values (an enum, usually): {@code label  Value v}. Clicking it opens a
 * list below the control (above, when there is no room) through the host {@link AAScreen}'s popup layer.
 * Closed, Up/Down and the wheel step through the options; open, Up/Down move the highlight and Enter picks it.
 */
public class AADropdown<T> extends AbstractWidget {
    private static final int ROW_H = 14;
    private static final int MAX_ROWS = 8;

    private final List<T> options;
    private final String[] names;
    /** A short secondary note per option, drawn muted at the right of its row; null when the options have none. */
    @Nullable
    private String[] tags;
    private final Consumer<T> onSelect;
    private final boolean showLabel;
    private int selected;
    private boolean open;
    @Nullable
    private AATooltip tooltip;

    private String label = "";
    private String valueLabel = "";
    private String valueTag = "";
    private int valueWidth, valueTagWidth;
    private boolean textDirty = true;
    private final Popup popup = new Popup();

    /**
     * @param label     what is being chosen ("Channel"); drawn dimmed on the left when {@code showLabel}, and narrated
     * @param nameOf    display name of an option
     */
    public AADropdown(int x, int y, int width, Component label, boolean showLabel, List<T> options,
                      Function<T, Component> nameOf, T selected, Consumer<T> onSelect) {
        super(x, y, width, AATheme.CTRL_H, label);
        if (options.isEmpty()) {
            throw new IllegalArgumentException("a dropdown needs at least one option");
        }
        this.options = List.copyOf(options);
        this.names = new String[options.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = nameOf.apply(this.options.get(i)).getString();
        }
        this.showLabel = showLabel;
        this.selected = Math.max(0, this.options.indexOf(selected));
        this.onSelect = onSelect;
    }

    /** A dropdown over every constant of an enum. */
    public static <E extends Enum<E>> AADropdown<E> ofEnum(int x, int y, int width, Component label, Class<E> type,
                                                           Function<E, Component> nameOf, E selected,
                                                           Consumer<E> onSelect) {
        return new AADropdown<>(x, y, width, label, true, List.of(type.getEnumConstants()), nameOf, selected,
                onSelect);
    }

    /** Turns {@code BLOCK_INTERACT} into {@code Block Interact}: a readable default name for enum constants. */
    public static String prettyName(String constant) {
        StringBuilder sb = new StringBuilder(constant.length());
        boolean upper = true;
        for (int i = 0; i < constant.length(); i++) {
            char c = constant.charAt(i);
            if (c == '_') {
                sb.append(' ');
                upper = true;
            } else {
                sb.append(upper ? Character.toUpperCase(c) : Character.toLowerCase(c));
                upper = false;
            }
        }
        return sb.toString();
    }

    public AADropdown<T> tooltip(@Nullable Component text) {
        tooltip = text == null ? null : AATooltip.of(text);
        return this;
    }

    /**
     * Gives every option a short secondary tag (an empty component for none), drawn muted at the right edge of its
     * row in the list and, for a dropdown without a caption, beside the chosen value.
     */
    public AADropdown<T> tags(Function<T, Component> tagOf) {
        String[] made = new String[names.length];
        for (int i = 0; i < made.length; i++) {
            made[i] = tagOf.apply(options.get(i)).getString();
        }
        tags = made;
        textDirty = true;
        return this;
    }

    public T value() {
        return options.get(selected);
    }

    /** Selects an option without calling the listener. */
    public void setValue(T value) {
        int index = options.indexOf(value);
        if (index >= 0 && index != selected) {
            selected = index;
            textDirty = true;
        }
    }

    public boolean isOpen() {
        return open;
    }

    private void choose(int index) {
        if (index >= 0 && index < names.length && index != selected) {
            selected = index;
            textDirty = true;
            onSelect.accept(options.get(index));
        }
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        textDirty = true;
    }

    // ---- render -----------------------------------------------------------------------------------------------

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = width, h = height;
        boolean hot = isHovered && active;
        int body = !active ? AATheme.PANEL : open ? AATheme.RAISED_PRESSED : hot ? AATheme.RAISED_HOVER
                : AATheme.RAISED;
        AATheme.rect(g, x + 1, y + 1, x + w - 1, y + h - 1, body);
        AATheme.outline(g, x, y, w, h, !active ? AATheme.BORDER : open ? AATheme.ACCENT
                : hot ? AATheme.BORDER_STRONG : AATheme.BORDER);
        if (active && !open) {
            AATheme.rect(g, x + 1, y + 1, x + w - 1, y + 2, AATheme.HILITE);
        }
        if (AATheme.focusVisible(this) && !open) {
            AATheme.focusRing(g, x, y, w, h);
        }
        Font font = Minecraft.getInstance().font;
        if (textDirty) {
            int room = w - 10 - AAIcon.SIZE - 4;
            String name = names[selected];
            if (showLabel) {
                // The value matters more than the caption: it keeps up to 60% of the room before the caption.
                valueLabel = AATheme.fit(font, name, Math.max(room * 3 / 5, room - font.width(getMessage()) - 6));
                valueWidth = font.width(valueLabel);
                label = AATheme.fit(font, getMessage().getString(), room - valueWidth - 6);
            } else {
                // The tag is dropped before the name is squeezed to less than half of the room.
                String tag = tags == null ? "" : tags[selected];
                int tagWidth = font.width(tag);
                boolean tagFits = tagWidth > 0 && tagWidth + 6 <= room / 2;
                valueTag = tagFits ? tag : "";
                valueTagWidth = tagFits ? tagWidth : 0;
                valueLabel = AATheme.fit(font, name, room - (tagFits ? tagWidth + 6 : 0));
                valueWidth = font.width(valueLabel);
                label = "";
            }
            textDirty = false;
        }
        int chevronX = x + w - 5 - AAIcon.SIZE;
        if (showLabel) {
            AATheme.text(g, font, label, x + 5, y + AATheme.TEXT_DY, active ? AATheme.TEXT_DIM
                    : AATheme.TEXT_DISABLED);
            AATheme.text(g, font, valueLabel, chevronX - 4 - valueWidth, y + AATheme.TEXT_DY,
                    active ? AATheme.TEXT : AATheme.TEXT_DISABLED);
        } else {
            AATheme.text(g, font, valueLabel, x + 5, y + AATheme.TEXT_DY, active ? AATheme.TEXT
                    : AATheme.TEXT_DISABLED);
            if (valueTagWidth > 0) {
                AATheme.text(g, font, valueTag, chevronX - 4 - valueTagWidth, y + AATheme.TEXT_DY,
                        active ? AATheme.TEXT_MUTED : AATheme.TEXT_DISABLED);
            }
        }
        AAIcon.CHEVRON_DOWN.draw(g, chevronX, y + (h - AAIcon.SIZE) / 2, !active ? AATheme.TEXT_DISABLED
                : open ? AATheme.ACCENT_HOVER : hot ? AATheme.TEXT : AATheme.TEXT_DIM);
        if (tooltip != null) {
            tooltip.update(isHovered && !open);
        }
    }

    // ---- input ------------------------------------------------------------------------------------------------

    private void openList() {
        if (Minecraft.getInstance().screen instanceof AAScreen host) {
            popup.prepare(host);
            open = true;
            host.openPopup(popup);
        }
    }

    private void closeList() {
        if (open && Minecraft.getInstance().screen instanceof AAScreen host && host.popup() == popup) {
            host.closePopup();
        }
        open = false;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (open) {
            closeList();
        } else {
            openList();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!active || !visible || open || delta == 0) {
            return false;
        }
        choose(Math.max(0, Math.min(names.length - 1, selected + (delta > 0 ? -1 : 1))));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!active || !visible) {
            return false;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                playDownSound(Minecraft.getInstance().getSoundManager());
                openList();
            }
            case GLFW.GLFW_KEY_UP -> choose(Math.max(0, selected - 1));
            case GLFW.GLFW_KEY_DOWN -> choose(Math.min(names.length - 1, selected + 1));
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.empty().append(getMessage()).append(": ")
                .append(names[selected]));
        if (active) {
            output.add(NarratedElementType.USAGE, Component.translatable(isFocused()
                    ? "narration.cycle_button.usage.focused" : "narration.cycle_button.usage.hovered"));
        }
    }

    // ---- the list ---------------------------------------------------------------------------------------------

    private final class Popup implements AAPopup {
        private int px, py, pw, ph;
        private int rows;
        private int first;
        private int highlight;

        void prepare(Screen host) {
            Font font = Minecraft.getInstance().font;
            int widest = 0;
            for (int i = 0; i < names.length; i++) {
                int tagWidth = tags == null ? 0 : font.width(tags[i]);
                widest = Math.max(widest, font.width(names[i]) + (tagWidth > 0 ? tagWidth + 8 : 0));
            }
            rows = Math.min(MAX_ROWS, names.length);
            pw = Math.max(width, widest + 10 + AAIcon.SIZE + 6 + (names.length > rows ? AATheme.SCROLLBAR_W + 2 : 0));
            ph = rows * ROW_H + 2;
            px = Math.max(2, Math.min(getX(), host.width - 2 - pw));
            int below = getY() + height + 1;
            py = below + ph <= host.height - 2 ? below : Math.max(2, getY() - 1 - ph);
            highlight = selected;
            first = Math.max(0, Math.min(names.length - rows, selected - rows / 2));
        }

        @Override
        public AbstractWidget owner() {
            return AADropdown.this;
        }

        @Override
        public boolean contains(double mouseX, double mouseY) {
            return mouseX >= px && mouseX < px + pw && mouseY >= py && mouseY < py + ph;
        }

        private int rowAt(double mouseX, double mouseY) {
            if (!contains(mouseX, mouseY) || mouseY < py + 1 || mouseY >= py + ph - 1) {
                return -1;
            }
            int row = first + (int) ((mouseY - py - 1) / ROW_H);
            return row < names.length ? row : -1;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            Font font = Minecraft.getInstance().font;
            // A soft drop shadow lifts the list off the panel under it.
            AATheme.rect(g, px + 2, py + ph, px + pw + 2, py + ph + 2, 0x50000000);
            AATheme.rect(g, px + pw, py + 2, px + pw + 2, py + ph, 0x50000000);
            AATheme.rect(g, px + 1, py + 1, px + pw - 1, py + ph - 1, AATheme.RAISED);
            AATheme.outline(g, px, py, pw, ph, AATheme.BORDER_STRONG);
            int hover = rowAt(mouseX, mouseY);
            if (hover >= 0) {
                highlight = hover;
            }
            boolean bar = names.length > rows;
            int rowW = pw - 2 - (bar ? AATheme.SCROLLBAR_W + 2 : 0);
            for (int i = 0; i < rows; i++) {
                int index = first + i;
                int ry = py + 1 + i * ROW_H;
                if (index == highlight) {
                    AATheme.rect(g, px + 1, ry, px + 1 + rowW, ry + ROW_H, AATheme.ACCENT_DIM);
                }
                boolean current = index == selected;
                if (current) {
                    AAIcon.CHECK.draw(g, px + 4, ry + (ROW_H - AAIcon.SIZE) / 2, AATheme.ACCENT_HOVER);
                }
                AATheme.text(g, font, names[index], px + 4 + AAIcon.SIZE + 4, ry + 3,
                        current || index == highlight ? AATheme.TEXT : AATheme.TEXT_DIM);
                if (tags != null && !tags[index].isEmpty()) {
                    AATheme.text(g, font, tags[index], px + 1 + rowW - 5 - font.width(tags[index]), ry + 3,
                            AATheme.TEXT_MUTED);
                }
            }
            if (bar) {
                int track = ph - 2;
                int thumb = ScrollMath.thumbLength(names.length * ROW_H, rows * ROW_H, track, 10);
                int ty = py + 1 + ScrollMath.thumbOffset(first * ROW_H, names.length * ROW_H, rows * ROW_H, track,
                        thumb);
                int tx = px + pw - 1 - AATheme.SCROLLBAR_W - 1;
                AATheme.rect(g, tx, py + 1, tx + AATheme.SCROLLBAR_W, py + 1 + track, 0x14FFFFFF);
                AATheme.rect(g, tx, ty, tx + AATheme.SCROLLBAR_W, ty + thumb, AATheme.BORDER_STRONG);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int row = rowAt(mouseX, mouseY);
            if (row >= 0 && button == 0) {
                playDownSound(Minecraft.getInstance().getSoundManager());
                choose(row);
                closeList();
            }
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            first = Math.max(0, Math.min(names.length - rows, first + (delta > 0 ? -1 : 1)));
            return true;
        }

        private void moveHighlight(int to) {
            highlight = Math.max(0, Math.min(names.length - 1, to));
            if (highlight < first) {
                first = highlight;
            } else if (highlight >= first + rows) {
                first = highlight - rows + 1;
            }
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_UP -> moveHighlight(highlight - 1);
                case GLFW.GLFW_KEY_DOWN -> moveHighlight(highlight + 1);
                case GLFW.GLFW_KEY_HOME -> moveHighlight(0);
                case GLFW.GLFW_KEY_END -> moveHighlight(names.length - 1);
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                    choose(highlight);
                    closeList();
                }
                case GLFW.GLFW_KEY_TAB -> closeList();
                default -> {
                    return false;
                }
            }
            return true;
        }

        @Override
        public void onClosed() {
            open = false;
        }
    }
}
