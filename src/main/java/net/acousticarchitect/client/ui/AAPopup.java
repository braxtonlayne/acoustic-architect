package net.acousticarchitect.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;

/**
 * Something that floats above a screen's widgets and takes input first while open (a dropdown's list). An
 * {@link AAScreen} holds at most one.
 */
public interface AAPopup {
    /** The widget that opened it; a click on the owner while open closes the popup instead of reopening it. */
    AbstractWidget owner();

    void render(GuiGraphics g, int mouseX, int mouseY, float partialTick);

    boolean contains(double mouseX, double mouseY);

    boolean mouseClicked(double mouseX, double mouseY, int button);

    boolean mouseScrolled(double mouseX, double mouseY, double delta);

    /** Return true if the key was used. Escape is handled by the screen (it closes the popup). */
    boolean keyPressed(int keyCode, int scanCode, int modifiers);

    /** Called once when the popup stops being shown, however that happened. */
    void onClosed();
}
