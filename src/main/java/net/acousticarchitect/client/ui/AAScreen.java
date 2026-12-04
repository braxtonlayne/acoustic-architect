package net.acousticarchitect.client.ui;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Base for Acoustic Architect screens. It adds what the widget kit needs from its host and vanilla's
 * {@link Screen} does not do:
 * <ul>
 *   <li>one floating {@link AAPopup} (dropdown lists) that draws above the widgets and takes input first;</li>
 *   <li>mouse release goes to the widget being dragged even when the cursor has left it, so sliders, scrollbars
 *       and waveform handles always see the end of a drag;</li>
 *   <li>a click on empty space drops keyboard focus (so a text field stops taking keys);</li>
 *   <li>themed tooltips drawn last, and ticks for {@link AATickable} widgets.</li>
 * </ul>
 * Subclasses draw their chrome in {@link #renderChrome} and add widgets in {@code init()} as usual.
 */
public abstract class AAScreen extends Screen {
    @Nullable
    private AAPopup popup;

    protected AAScreen(Component title) {
        super(title);
    }

    /** Panels, titles and anything else that sits under the widgets. */
    protected abstract void renderChrome(GuiGraphics g, int mouseX, int mouseY, float partialTick);

    /** Anything that sits over the widgets but under popups and tooltips. */
    protected void renderOverlay(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (minecraft != null && minecraft.level != null) {
            AATheme.rect(g, 0, 0, width, height, AATheme.SCRIM);
        } else {
            AATheme.rect(g, 0, 0, width, height, AATheme.BG);
        }
        renderChrome(g, mouseX, mouseY, partialTick);
        // While a popup is under the cursor the widgets below must not light up as hovered.
        boolean covered = popup != null && popup.contains(mouseX, mouseY);
        int mx = covered ? -10000 : mouseX, my = covered ? -10000 : mouseY;
        super.render(g, mx, my, partialTick);
        renderOverlay(g, mx, my, partialTick);
        if (popup != null) {
            if (covered) {
                AATooltip.clearPending();
            }
            g.pose().pushPose();
            g.pose().translate(0f, 0f, 300f);
            popup.render(g, mouseX, mouseY, partialTick);
            g.pose().popPose();
        }
        AATooltip.renderPending(g, font, mouseX, mouseY, width, height);
        g.flush();
    }

    // ---- popup ------------------------------------------------------------------------------------------------

    public void openPopup(AAPopup next) {
        closePopup();
        popup = next;
    }

    public void closePopup() {
        AAPopup old = popup;
        if (old != null) {
            popup = null;
            old.onClosed();
        }
    }

    @Nullable
    public AAPopup popup() {
        return popup;
    }

    // ---- input ------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        AAPopup open = popup;
        if (open != null) {
            if (open.contains(mouseX, mouseY)) {
                return open.mouseClicked(mouseX, mouseY, button);
            }
            closePopup();
            if (open.owner().isMouseOver(mouseX, mouseY)) {
                return true;
            }
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        setFocused(null);
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        GuiEventListener target = getFocused();
        boolean wasDragging = isDragging();
        setDragging(false);
        if (button == 0 && wasDragging && target != null) {
            return target.mouseReleased(mouseX, mouseY, button);
        }
        List<? extends GuiEventListener> all = children();
        for (int i = 0; i < all.size(); i++) {
            GuiEventListener child = all.get(i);
            if (child.isMouseOver(mouseX, mouseY) && child.mouseReleased(mouseX, mouseY, button)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (popup != null) {
            if (popup.contains(mouseX, mouseY)) {
                return popup.mouseScrolled(mouseX, mouseY, delta);
            }
            closePopup();
        }
        List<? extends GuiEventListener> all = children();
        for (int i = 0; i < all.size(); i++) {
            GuiEventListener child = all.get(i);
            if (child.isMouseOver(mouseX, mouseY) && child.mouseScrolled(mouseX, mouseY, delta)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (popup != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closePopup();
                return true;
            }
            if (popup.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
        }
        // A focused editor gets Escape first: it cancels the edit instead of closing the whole screen.
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && getFocused() != null
                && getFocused().keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void tick() {
        List<? extends GuiEventListener> all = children();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i) instanceof AATickable tickable) {
                tickable.aaTick();
            }
        }
    }

    @Override
    protected void rebuildWidgets() {
        closePopup();
        super.rebuildWidgets();
    }

    @Override
    public void removed() {
        closePopup();
        AATooltip.clearPending();
        super.removed();
    }
}
