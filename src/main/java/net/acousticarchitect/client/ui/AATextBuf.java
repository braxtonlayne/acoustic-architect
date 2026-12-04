package net.acousticarchitect.client.ui;

import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.FormattedCharSequence;

/**
 * A reusable line of text that the font can draw without a {@code String} being built: numbers that change every
 * frame (the playhead time, a value under a dragged handle) are written into the same buffer again and again.
 *
 * <p>Fill it through {@link #sb} (after {@link #clear()}); draw it with
 * {@link AATheme#text(net.minecraft.client.gui.GuiGraphics, net.minecraft.client.gui.Font, FormattedCharSequence, int, int, int)}.
 * Plain BMP characters only, which is all the UI's readouts use.
 */
public final class AATextBuf implements FormattedCharSequence {
    /** The characters. Append to it; it never shrinks, so it stops allocating once it has reached its working size. */
    public final StringBuilder sb;
    /** Width in GUI pixels, kept by whoever fills the buffer (measure once per change, not per frame). */
    public int width;

    public AATextBuf(int capacity) {
        sb = new StringBuilder(capacity);
    }

    public AATextBuf clear() {
        sb.setLength(0);
        return this;
    }

    public boolean isEmpty() {
        return sb.length() == 0;
    }

    @Override
    public boolean accept(FormattedCharSink sink) {
        for (int i = 0, n = sb.length(); i < n; i++) {
            if (!sink.accept(i, Style.EMPTY, sb.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
