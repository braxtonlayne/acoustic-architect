package net.acousticarchitect.client.ui;

import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.Util;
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
 * A virtualised list: only the rows that are on screen are drawn, so a list of every registered sound costs the
 * same per frame as a list of ten. Fixed row height, single selection, a draggable scrollbar, eased wheel
 * scrolling, and Up/Down/PageUp/PageDown/Home/End/Enter from the keyboard.
 *
 * <p>The list does not copy its items: hand it a {@link List} (ideally an {@code ArrayList}) with
 * {@link #setItems} and call that again after changing the list. Rows are drawn by a {@link RowRenderer};
 * a {@link RowClick} can claim clicks on parts of a row (a preview button, a mute icon).
 */
public class AAScrollList<T> extends AbstractWidget {
    /** Draws one row inside the box {@code x, y, w, h}. Must not allocate: it runs for every visible row, every frame. */
    @FunctionalInterface
    public interface RowRenderer<T> {
        void render(GuiGraphics g, Font font, T item, int index, int x, int y, int w, int h, boolean hovered,
                    boolean selected, int mouseX, int mouseY);
    }

    /** A click on a row at {@code relX, relY} from the row's corner. Return true if it hit a control in the row. */
    @FunctionalInterface
    public interface RowClick<T> {
        boolean click(T item, int index, int relX, int relY, int button);
    }

    private final int rowHeight;
    private final RowRenderer<T> renderer;
    private List<T> items = List.of();
    private int selected = -1;
    @Nullable
    private IntConsumer onSelect;
    @Nullable
    private IntConsumer onActivate;
    @Nullable
    private RowClick<T> rowClick;
    @Nullable
    private String emptyText;
    /** {@link #emptyText} wrapped to the list's width: at most two lines, the second null when one is enough. */
    private String emptyLine1, emptyLine2;
    private int emptyWidth1, emptyWidth2;
    private int emptyWrappedFor = -1;

    private double scroll;
    private double scrollTarget;
    private long lastFrame;
    private boolean draggingThumb;
    private int thumbGrabOffset;
    private long lastClickTime;
    private int lastClickRow = -1;

    public AAScrollList(int x, int y, int width, int height, Component narration, int rowHeight,
                        RowRenderer<T> renderer) {
        super(x, y, width, height, narration);
        this.rowHeight = Math.max(8, rowHeight);
        this.renderer = renderer;
    }

    // ---- configuration ----------------------------------------------------------------------------------------

    /** Points the list at its items (not copied). Keeps the selection index if it is still in range. */
    public AAScrollList<T> setItems(List<T> next) {
        items = next;
        if (selected >= next.size()) {
            selected = -1;
        }
        scrollTarget = ScrollMath.clamp(scrollTarget, contentHeight(), viewHeight());
        scroll = ScrollMath.clamp(scroll, contentHeight(), viewHeight());
        return this;
    }

    /** Called with the row index when the selection changes by click or keyboard. */
    public AAScrollList<T> onSelect(IntConsumer listener) {
        onSelect = listener;
        return this;
    }

    /** Called with the row index on double-click or Enter. */
    public AAScrollList<T> onActivate(IntConsumer listener) {
        onActivate = listener;
        return this;
    }

    public AAScrollList<T> onRowClick(RowClick<T> handler) {
        rowClick = handler;
        return this;
    }

    /** Text shown centred when the list has no rows ("No sounds match"). */
    public AAScrollList<T> emptyText(@Nullable String text) {
        emptyText = text;
        emptyWrappedFor = -1;
        return this;
    }

    public int selectedIndex() {
        return selected;
    }

    @Nullable
    public T selectedItem() {
        return selected >= 0 && selected < items.size() ? items.get(selected) : null;
    }

    /** Selects a row (or -1 for none) without calling the listener, and scrolls it into view. */
    public void setSelected(int index) {
        selected = index >= 0 && index < items.size() ? index : -1;
        if (selected >= 0) {
            reveal(selected);
        }
    }

    public int rowCount() {
        return items.size();
    }

    /**
     * The width a row renderer is given by a list of this size, so callers can trim row text once when the items
     * change instead of every frame. Rows lose the scrollbar gutter only when the list has to scroll.
     */
    public static int rowWidth(int listWidth, int listHeight, int itemCount, int rowHeight) {
        boolean bar = (long) itemCount * rowHeight > listHeight - 2;
        return listWidth - 2 - (bar ? AATheme.SCROLLBAR_W + 2 : 0);
    }

    // ---- geometry ---------------------------------------------------------------------------------------------

    private int viewHeight() {
        return height - 2;
    }

    private int contentHeight() {
        return items.size() * rowHeight;
    }

    private boolean scrollable() {
        return contentHeight() > viewHeight();
    }

    private void reveal(int index) {
        scrollTarget = ScrollMath.clamp(ScrollMath.scrollToReveal(scrollTarget, index * rowHeight, rowHeight,
                viewHeight()), contentHeight(), viewHeight());
    }

    private int thumbLength() {
        return ScrollMath.thumbLength(contentHeight(), viewHeight(), viewHeight(), 12);
    }

    private boolean overScrollbar(double mouseX) {
        return scrollable() && mouseX >= getX() + width - 1 - AATheme.SCROLLBAR_W - 2;
    }

    /** Breaks the empty-list text at a space into two lines when it is wider than the list. Runs on a resize. */
    private void wrapEmptyText(Font font, int maxWidth) {
        String text = emptyText;
        emptyLine1 = text;
        emptyLine2 = null;
        if (font.width(text) > maxWidth) {
            int cut = -1;
            for (int i = text.indexOf(' '); i >= 0; i = text.indexOf(' ', i + 1)) {
                if (font.width(text.substring(0, i)) > maxWidth) {
                    break;
                }
                cut = i;
            }
            if (cut > 0) {
                emptyLine1 = text.substring(0, cut);
                emptyLine2 = AATheme.fit(font, text.substring(cut + 1), maxWidth);
            } else {
                emptyLine1 = AATheme.fit(font, text, maxWidth);
            }
        }
        emptyWidth1 = font.width(emptyLine1);
        emptyWidth2 = emptyLine2 == null ? 0 : font.width(emptyLine2);
    }

    // ---- render -----------------------------------------------------------------------------------------------

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        double dt = lastFrame == 0 ? 0.016 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        scrollTarget = ScrollMath.clamp(scrollTarget, contentHeight(), viewHeight());
        scroll = draggingThumb ? scrollTarget : ScrollMath.ease(scroll, scrollTarget, dt);

        int x = getX(), y = getY(), w = width, h = height;
        AATheme.well(g, x, y, w, h, AATheme.focusVisible(this) ? AATheme.ACCENT_HOVER : AATheme.BORDER);
        Font font = Minecraft.getInstance().font;
        int count = items.size();
        if (count == 0) {
            if (emptyText != null) {
                if (emptyWrappedFor != w) {
                    wrapEmptyText(font, w - 8);
                    emptyWrappedFor = w;
                }
                int ty = y + Math.min(h / 2 - 4, 20);
                AATheme.text(g, font, emptyLine1, x + (w - emptyWidth1) / 2, ty, AATheme.TEXT_MUTED);
                if (emptyLine2 != null) {
                    AATheme.text(g, font, emptyLine2, x + (w - emptyWidth2) / 2, ty + font.lineHeight + 1,
                            AATheme.TEXT_MUTED);
                }
            }
            return;
        }

        boolean bar = scrollable();
        int rowX = x + 1, rowW = w - 2 - (bar ? AATheme.SCROLLBAR_W + 2 : 0);
        int top = y + 1, viewH = viewHeight();
        int first = ScrollMath.firstVisibleRow(scroll, rowHeight);
        int end = ScrollMath.endVisibleRow(scroll, rowHeight, viewH, count);
        int hoverRow = isHovered && !draggingThumb && mouseX < rowX + rowW
                ? ScrollMath.rowAt(scroll, rowHeight, mouseY - top, count) : -1;
        int offset = (int) Math.round(scroll);

        AATheme.clip(g, rowX, top, rowX + rowW, top + viewH);
        for (int i = first; i < end; i++) {
            int ry = top + i * rowHeight - offset;
            boolean sel = i == selected, hov = i == hoverRow;
            if (sel) {
                AATheme.rect(g, rowX, ry, rowX + rowW, ry + rowHeight, AATheme.ACCENT_DIM);
                AATheme.rect(g, rowX, ry, rowX + 2, ry + rowHeight, AATheme.ACCENT);
            } else if (hov) {
                AATheme.rect(g, rowX, ry, rowX + rowW, ry + rowHeight, AATheme.HOVER_WASH);
            }
            renderer.render(g, font, items.get(i), i, rowX, ry, rowW, rowHeight, hov, sel, mouseX, mouseY);
        }
        AATheme.endClip(g);

        if (bar) {
            int trackX = x + w - 1 - AATheme.SCROLLBAR_W - 1;
            int thumb = thumbLength();
            int ty = top + ScrollMath.thumbOffset(scroll, contentHeight(), viewH, viewH, thumb);
            boolean hot = draggingThumb || (isHovered && overScrollbar(mouseX));
            AATheme.rect(g, trackX, top, trackX + AATheme.SCROLLBAR_W, top + viewH, 0x14FFFFFF);
            AATheme.rect(g, trackX, ty, trackX + AATheme.SCROLLBAR_W, ty + thumb, draggingThumb ? AATheme.ACCENT
                    : hot ? AATheme.TEXT_MUTED : AATheme.BORDER_STRONG);
        }
    }

    // ---- input ------------------------------------------------------------------------------------------------

    @Override
    protected boolean isValidClickButton(int button) {
        return button == 0 || button == 1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!active || !visible || !isValidClickButton(button) || !clicked(mouseX, mouseY)) {
            return false;
        }
        int top = getY() + 1;
        if (button == 0 && overScrollbar(mouseX)) {
            int thumb = thumbLength();
            int ty = top + ScrollMath.thumbOffset(scroll, contentHeight(), viewHeight(), viewHeight(), thumb);
            thumbGrabOffset = mouseY >= ty && mouseY < ty + thumb ? (int) (mouseY - ty) : thumb / 2;
            draggingThumb = true;
            dragThumbTo(mouseY);
            return true;
        }
        int row = ScrollMath.rowAt(scroll, rowHeight, mouseY - top, items.size());
        if (row < 0) {
            return true;
        }
        int relX = (int) (mouseX - (getX() + 1));
        int relY = (int) (mouseY - top + Math.round(scroll)) - row * rowHeight;
        if (rowClick != null && rowClick.click(items.get(row), row, relX, relY, button)) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            return true;
        }
        if (button != 0) {
            return true;
        }
        long now = Util.getMillis();
        boolean doubleClick = row == lastClickRow && now - lastClickTime < 300L;
        lastClickRow = row;
        lastClickTime = doubleClick ? 0L : now;
        select(row);
        if (doubleClick && onActivate != null) {
            onActivate.accept(row);
        }
        return true;
    }

    private void dragThumbTo(double mouseY) {
        int viewH = viewHeight();
        scrollTarget = ScrollMath.scrollForThumb((int) (mouseY - (getY() + 1)) - thumbGrabOffset, contentHeight(),
                viewH, viewH, thumbLength());
        scroll = scrollTarget;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingThumb && button == 0) {
            dragThumbTo(mouseY);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean was = draggingThumb;
        draggingThumb = false;
        return was;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible || !scrollable()) {
            return false;
        }
        scrollTarget = ScrollMath.clamp(scrollTarget - delta * rowHeight * 3, contentHeight(), viewHeight());
        return true;
    }

    private void select(int row) {
        if (row < 0 || row >= items.size()) {
            return;
        }
        reveal(row);
        if (row != selected) {
            selected = row;
            if (onSelect != null) {
                onSelect.accept(row);
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int count = items.size();
        if (!active || !visible || count == 0) {
            return false;
        }
        int page = Math.max(1, viewHeight() / rowHeight - 1);
        int base = selected < 0 ? -1 : selected;
        switch (keyCode) {
            case GLFW.GLFW_KEY_DOWN -> select(Math.min(count - 1, base + 1));
            case GLFW.GLFW_KEY_UP -> select(Math.max(0, base - 1));
            case GLFW.GLFW_KEY_PAGE_DOWN -> select(Math.min(count - 1, Math.max(0, base) + page));
            case GLFW.GLFW_KEY_PAGE_UP -> select(Math.max(0, base - page));
            case GLFW.GLFW_KEY_HOME -> select(0);
            case GLFW.GLFW_KEY_END -> select(count - 1);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (selected < 0 || onActivate == null) {
                    return false;
                }
                onActivate.accept(selected);
            }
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
            draggingThumb = false;
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
        if (selected >= 0) {
            output.add(NarratedElementType.POSITION, Component.translatable("narrator.position.list", selected + 1,
                    items.size()));
        }
    }
}
