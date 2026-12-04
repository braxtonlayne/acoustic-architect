package net.acousticarchitect.client.ui;

import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/**
 * The clipper's transport row: Play Selection, Test Loop, Stop on the left; Normalize and Bake Slice on the
 * right. What the buttons do is injected by the screen as plain {@link Runnable}s, so this class knows nothing
 * about audio.
 *
 * <p>{@link #layout} fits the row to its width in three steps: every button labelled; then only Play Selection
 * and Bake Slice labelled; then icons only. Every button keeps a tooltip, so nothing is lost when labels go.
 */
public final class TransportBar {
    /** The five transport actions. */
    public record Actions(Runnable playSelection, Runnable testLoop, Runnable stop, Runnable normalize,
                          Runnable bakeSlice) {
    }

    public static final int HEIGHT = AATheme.CTRL_H;
    private static final int ICON_W = 20;

    public final AAButton play;
    public final AAButton testLoop;
    public final AAButton stop;
    public final AAButton normalize;
    public final AAButton bake;

    public TransportBar(Actions actions) {
        play = AAButton.secondary(0, 0, 0, Component.literal("Play Selection"), AAIcon.PLAY, actions.playSelection())
                .iconTint(AATheme.START).tooltip(Component.literal("Play from Start to End"));
        testLoop = AAButton.secondary(0, 0, 0, Component.literal("Test Loop"), AAIcon.LOOP, actions.testLoop())
                .iconTint(AATheme.LOOP)
                .tooltip(Component.literal("Play from 2 seconds before End, through the jump back to Loop"));
        stop = AAButton.secondary(0, 0, 0, Component.literal("Stop"), AAIcon.STOP, actions.stop())
                .tooltip(Component.literal("Stop playback"));
        normalize = AAButton.secondary(0, 0, 0, Component.literal("Normalize"), AAIcon.NORMALIZE,
                actions.normalize()).tooltip(Component.literal("Set the gain so the selection peaks at -1 dBFS"));
        bake = AAButton.primary(0, 0, 0, Component.literal("Bake Slice"), AAIcon.BAKE, actions.bakeSlice())
                .tooltip(Component.literal("Save only the selection as its own file, with 5 ms fades at the cuts"));
    }

    /** Positions the buttons in a row at {@code x, y} that is {@code width} wide. */
    public void layout(Font font, int x, int y, int width) {
        int gap = AATheme.GAP;
        int wPlay = AAButton.widthFor(font, play.getMessage(), true);
        int wLoop = AAButton.widthFor(font, testLoop.getMessage(), true);
        int wStop = AAButton.widthFor(font, stop.getMessage(), true);
        int wNorm = AAButton.widthFor(font, normalize.getMessage(), true);
        int wBake = AAButton.widthFor(font, bake.getMessage(), true);
        // The left and right groups are kept at least three gaps apart.
        int spare = gap * 3 + gap * 3;
        boolean full = wPlay + wLoop + wStop + wNorm + wBake + spare <= width;
        boolean keyLabels = full || wPlay + wBake + ICON_W * 3 + spare <= width;
        place(play, x, y, keyLabels ? wPlay : ICON_W, !keyLabels);
        int cursor = x + play.getWidth() + gap;
        place(testLoop, cursor, y, full ? wLoop : ICON_W, !full);
        cursor += testLoop.getWidth() + gap;
        place(stop, cursor, y, full ? wStop : ICON_W, !full);

        int right = x + width;
        place(bake, right - (keyLabels ? wBake : ICON_W), y, keyLabels ? wBake : ICON_W, !keyLabels);
        place(normalize, bake.getX() - gap - (full ? wNorm : ICON_W), y, full ? wNorm : ICON_W, !full);
    }

    private static void place(AAButton button, int x, int y, int width, boolean iconOnly) {
        button.setX(x);
        button.setY(y);
        button.setWidth(width);
        button.iconOnly(iconOnly);
    }

    /** Hands the buttons to a screen's {@code addRenderableWidget} in tab order. */
    public void forEach(Consumer<AbstractWidget> adder) {
        adder.accept(play);
        adder.accept(testLoop);
        adder.accept(stop);
        adder.accept(normalize);
        adder.accept(bake);
    }
}
