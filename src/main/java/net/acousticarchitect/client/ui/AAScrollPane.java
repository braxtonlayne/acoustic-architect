package net.acousticarchitect.client.ui;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * A scrolling box of widgets: the body of an inspector whose form is taller than its panel on a small window.
 *
 * <p>Add widgets with positions relative to the pane's content origin ({@link #add}), then say how tall the
 * content is ({@link #setContentHeight}). The pane moves its children as it scrolls, clips them to its box, and
 * passes input through. The wheel scrolls the pane unless the control under the cursor has keyboard focus (so a
 * slider is not changed by accident while scrolling past it). Tabbing to a child scrolls it into view.
 */
public class AAScrollPane extends AbstractWidget implements ContainerEventHandler, AATickable {
    private final List<AbstractWidget> children = new ArrayList<>();
    private final IntArrayList baseX = new IntArrayList();
    private final IntArrayList baseY = new IntArrayList();
    @Nullable
    private GuiEventListener focusedChild;
    private boolean dragging;
    private int contentHeight;
    private double scroll;
    private double scrollTarget;
    private int appliedOffset = Integer.MIN_VALUE;
    private long lastFrame;
    private boolean draggingThumb;
    private int thumbGrabOffset;

    public AAScrollPane(int x, int y, int width, int height, Component narration) {
        super(x, y, width, height, narration);
    }

    /** Adds a widget whose current x/y are offsets from the pane's top-left corner. */
    public <W extends AbstractWidget> W add(W widget) {
        children.add(widget);
        baseX.add(widget.getX());
        baseY.add(widget.getY());
        appliedOffset = Integer.MIN_VALUE;
        return widget;
    }

    public void clear() {
        children.clear();
        baseX.clear();
        baseY.clear();
        focusedChild = null;
        contentHeight = 0;
        scroll = scrollTarget = 0;
        appliedOffset = Integer.MIN_VALUE;
    }

    public void setContentHeight(int h) {
        contentHeight = Math.max(0, h);
        scrollTarget = ScrollMath.clamp(scrollTarget, contentHeight, height);
        scroll = ScrollMath.clamp(scroll, contentHeight, height);
    }

    /** How far the content is scrolled, to carry over when the pane is rebuilt. */
    public double scrollOffset() {
        return scrollTarget;
    }

    /** Jumps to a scroll position (clamped); call after {@link #setContentHeight}. */
    public void setScrollOffset(double offset) {
        scrollTarget = ScrollMath.clamp(offset, contentHeight, height);
        scroll = scrollTarget;
        appliedOffset = Integer.MIN_VALUE;
    }

    /** Width available to content: the pane's width less the scrollbar gutter when the content overflows. */
    public int contentWidth() {
        return width - (scrollable() ? AATheme.SCROLLBAR_W + 3 : 0);
    }

    /** Whether content of this height would need the scrollbar gutter: ask before laying the form out. */
    public boolean wouldScroll(int h) {
        return h > height;
    }

    private boolean scrollable() {
        return contentHeight > height;
    }

    private void place() {
        int offset = (int) Math.round(scroll);
        if (offset == appliedOffset) {
            return;
        }
        appliedOffset = offset;
        for (int i = 0; i < children.size(); i++) {
            AbstractWidget child = children.get(i);
            child.setX(getX() + baseX.getInt(i));
            child.setY(getY() + baseY.getInt(i) - offset);
        }
    }

    private boolean inView(double mouseX, double mouseY) {
        return mouseX >= getX() && mouseX < getX() + width && mouseY >= getY() && mouseY < getY() + height;
    }

    private boolean overScrollbar(double mouseX) {
        return scrollable() && mouseX >= getX() + width - AATheme.SCROLLBAR_W - 2;
    }

    private int thumbLength() {
        return ScrollMath.thumbLength(contentHeight, height, height, 12);
    }

    // ---- render -----------------------------------------------------------------------------------------------

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        double dt = lastFrame == 0 ? 0.016 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        scrollTarget = ScrollMath.clamp(scrollTarget, contentHeight, height);
        scroll = draggingThumb ? scrollTarget : ScrollMath.ease(scroll, scrollTarget, dt);
        place();

        int x = getX(), y = getY();
        boolean inside = inView(mouseX, mouseY) && !draggingThumb;
        int mx = inside ? mouseX : -10000, my = inside ? mouseY : -10000;
        AATheme.clip(g, x, y, x + width, y + height);
        for (int i = 0; i < children.size(); i++) {
            AbstractWidget child = children.get(i);
            if (child.getY() + child.getHeight() > y && child.getY() < y + height) {
                child.render(g, mx, my, partialTick);
            }
        }
        AATheme.endClip(g);

        if (scrollable()) {
            int tx = x + width - AATheme.SCROLLBAR_W;
            int thumb = thumbLength();
            int ty = y + ScrollMath.thumbOffset(scroll, contentHeight, height, height, thumb);
            boolean hot = draggingThumb || (isHovered && overScrollbar(mouseX));
            AATheme.rect(g, tx, y, tx + AATheme.SCROLLBAR_W, y + height, 0x14FFFFFF);
            AATheme.rect(g, tx, ty, tx + AATheme.SCROLLBAR_W, ty + thumb, draggingThumb ? AATheme.ACCENT
                    : hot ? AATheme.TEXT_MUTED : AATheme.BORDER_STRONG);
            // Fades hint that there is more above or below.
            if (scroll > 0.5) {
                AATheme.gradientV(g, x, y, tx - 2, y + 6, AATheme.PANEL, AATheme.withAlpha(AATheme.PANEL, 0));
            }
            if (scroll < contentHeight - height - 0.5) {
                AATheme.gradientV(g, x, y + height - 6, tx - 2, y + height, AATheme.withAlpha(AATheme.PANEL, 0),
                        AATheme.PANEL);
            }
        }
    }

    // ---- container ----------------------------------------------------------------------------------------------

    @Override
    public List<? extends GuiEventListener> children() {
        return children;
    }

    @Override
    public boolean isDragging() {
        return dragging;
    }

    @Override
    public void setDragging(boolean isDragging) {
        dragging = isDragging;
    }

    @Nullable
    @Override
    public GuiEventListener getFocused() {
        return focusedChild;
    }

    @Override
    public void setFocused(@Nullable GuiEventListener next) {
        if (focusedChild != null && focusedChild != next) {
            focusedChild.setFocused(false);
        }
        if (next != null) {
            next.setFocused(true);
            if (next instanceof AbstractWidget w) {
                int index = children.indexOf(w);
                if (index >= 0) {
                    scrollTarget = ScrollMath.clamp(ScrollMath.scrollToReveal(scrollTarget, baseY.getInt(index) - 2,
                            w.getHeight() + 4, height), contentHeight, height);
                }
            }
        }
        focusedChild = next;
    }

    @Override
    public void setFocused(boolean focused) {
        if (!focused) {
            setFocused(null);
            draggingThumb = false;
            dragging = false;
        }
    }

    @Override
    public boolean isFocused() {
        return focusedChild != null;
    }

    @Nullable
    @Override
    public ComponentPath nextFocusPath(FocusNavigationEvent event) {
        if (!active || !visible) {
            return null;
        }
        return ContainerEventHandler.super.nextFocusPath(event);
    }

    @Nullable
    @Override
    public ComponentPath getCurrentFocusPath() {
        return ContainerEventHandler.super.getCurrentFocusPath();
    }

    // ---- input ------------------------------------------------------------------------------------------------

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return visible && inView(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!active || !visible || !inView(mouseX, mouseY)) {
            return false;
        }
        if (button == 0 && overScrollbar(mouseX)) {
            int thumb = thumbLength();
            int ty = getY() + ScrollMath.thumbOffset(scroll, contentHeight, height, height, thumb);
            thumbGrabOffset = mouseY >= ty && mouseY < ty + thumb ? (int) (mouseY - ty) : thumb / 2;
            draggingThumb = true;
            dragThumbTo(mouseY);
            return true;
        }
        place();
        for (int i = 0; i < children.size(); i++) {
            AbstractWidget child = children.get(i);
            if (child.mouseClicked(mouseX, mouseY, button)) {
                setFocused(child);
                if (button == 0) {
                    dragging = true;
                }
                return true;
            }
        }
        setFocused(null);
        return false;
    }

    private void dragThumbTo(double mouseY) {
        scrollTarget = ScrollMath.scrollForThumb((int) (mouseY - getY()) - thumbGrabOffset, contentHeight, height,
                height, thumbLength());
        scroll = scrollTarget;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingThumb && button == 0) {
            dragThumbTo(mouseY);
            return true;
        }
        return focusedChild != null && dragging && button == 0
                && focusedChild.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (draggingThumb) {
            draggingThumb = false;
            return true;
        }
        boolean was = dragging;
        dragging = false;
        return was && focusedChild != null && focusedChild.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible || !inView(mouseX, mouseY)) {
            return false;
        }
        for (int i = 0; i < children.size(); i++) {
            AbstractWidget child = children.get(i);
            // A child takes the wheel when it is focused, or when the pane has nowhere to scroll anyway.
            if (child.isMouseOver(mouseX, mouseY) && (child.isFocused() || !scrollable())
                    && child.mouseScrolled(mouseX, mouseY, delta)) {
                return true;
            }
        }
        if (!scrollable()) {
            return false;
        }
        scrollTarget = ScrollMath.clamp(scrollTarget - delta * 24, contentHeight, height);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return focusedChild != null && focusedChild.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return focusedChild != null && focusedChild.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return focusedChild != null && focusedChild.charTyped(codePoint, modifiers);
    }

    @Override
    public void aaTick() {
        for (int i = 0; i < children.size(); i++) {
            if (children.get(i) instanceof AATickable tickable) {
                tickable.aaTick();
            }
        }
    }

    @Override
    public NarratableEntry.NarrationPriority narrationPriority() {
        return focusedChild != null ? NarratableEntry.NarrationPriority.FOCUSED : super.narrationPriority();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        if (focusedChild instanceof AbstractWidget w) {
            w.updateNarration(output);
        }
    }
}
