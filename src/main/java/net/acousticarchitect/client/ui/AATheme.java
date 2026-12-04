package net.acousticarchitect.client.ui;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/**
 * The look of every Acoustic Architect screen: palette, metrics and the drawing primitives the widgets share.
 *
 * <p>Everything is drawn with flat colour quads and the vanilla font, so the UI stays crisp at any GUI scale and
 * needs no texture files. Quads go through {@link #rect} which appends to the GUI buffer without flushing: a widget
 * costs a handful of draw calls instead of one per rectangle, and nothing here allocates.
 *
 * <p>Colours are ARGB. Metrics sit on a 4-px grid.
 */
public final class AATheme {
    private AATheme() {}

    // ---- surfaces -------------------------------------------------------------------------------------------
    /** Dim laid over the world behind the Studio. */
    public static final int SCRIM = 0xD9090B0F;
    /** Window background between panels. */
    public static final int BG = 0xFF111319;
    public static final int PANEL = 0xFF191D25;
    /** Panel title strips, buttons. */
    public static final int RAISED = 0xFF222733;
    public static final int RAISED_HOVER = 0xFF2B3141;
    public static final int RAISED_PRESSED = 0xFF161920;
    /** Insets: text fields, list bodies, the waveform. */
    public static final int WELL = 0xFF0C0E13;
    public static final int BORDER = 0xFF2D3341;
    public static final int BORDER_STRONG = 0xFF434C61;
    public static final int BORDER_DARK = 0xFF06070A;
    public static final int HILITE = 0x0DFFFFFF;
    public static final int SHADE = 0x38000000;
    public static final int HOVER_WASH = 0x0FFFFFFF;

    // ---- text -----------------------------------------------------------------------------------------------
    public static final int TEXT = 0xFFE7EAF1;
    public static final int TEXT_DIM = 0xFF9BA4B7;
    public static final int TEXT_MUTED = 0xFF737C90;
    public static final int TEXT_DISABLED = 0xFF4A5162;
    public static final int TEXT_ON_ACCENT = 0xFF15101F;

    // ---- the one accent: amethyst (the Tuning Baton is tipped with an amethyst shard) -------------------------
    public static final int ACCENT = 0xFFB38EF3;
    public static final int ACCENT_HOVER = 0xFFCBAEFA;
    public static final int ACCENT_PRESSED = 0xFF9570D8;
    /** Selected rows, slider fill. */
    public static final int ACCENT_DIM = 0xFF3A2E5E;
    public static final int ACCENT_WASH = 0x33B38EF3;

    // ---- semantic colours fixed by the spec -------------------------------------------------------------------
    public static final int START = 0xFF4ADE80;
    public static final int LOOP = 0xFFFACC15;
    public static final int END = 0xFFF2545B;
    public static final int OK = START;
    public static final int WARN = 0xFFF5A623;
    public static final int DANGER = 0xFFE5484D;
    public static final int DANGER_HOVER = 0xFFF26A6E;
    public static final int DANGER_DIM = 0xFF3A1C21;
    public static final int DANGER_BORDER = 0xFF7A2D34;
    public static final int DANGER_TEXT = 0xFFFF9499;

    public static final int ZONE_MUSIC = 0xFF22D3EE;
    public static final int ZONE_AMBIENT = 0xFF4C8DFF;
    public static final int ZONE_CONDITIONAL = WARN;
    public static final int ZONE_SILENCE = 0xFFDC143C;
    public static final int ZONE_SELECTION = 0xFF5CFF8A;

    // ---- waveform ---------------------------------------------------------------------------------------------
    public static final int WAVE_OUTSIDE = 0xFF394154;
    public static final int WAVE_INTRO = 0xFF9FE8BD;
    public static final int WAVE_LOOP = 0xFFF0DC8A;
    public static final int WAVE_INTRO_TINT = 0x164ADE80;
    public static final int WAVE_LOOP_TINT = 0x12FACC15;
    public static final int WAVE_OUTSIDE_DIM = 0x73000000;
    public static final int WAVE_GRID = 0x0AFFFFFF;
    public static final int WAVE_CENTER = 0x1CFFFFFF;
    public static final int PLAYHEAD = 0xFFF4F6FA;

    // ---- metrics ----------------------------------------------------------------------------------------------
    public static final int GRID = 4;
    public static final int PAD = 4;
    public static final int GAP = 4;
    /** Height of buttons, fields, sliders, dropdowns. */
    public static final int CTRL_H = 16;
    public static final int ROW_H = 16;
    public static final int TAB_H = 16;
    public static final int HEADER_H = 24;
    public static final int ICON = 8;
    /** Offset from the top of a 16-px control to the top of the vanilla font's glyphs. */
    public static final int TEXT_DY = 4;
    public static final int SCROLLBAR_W = 4;

    // ---- colour maths -----------------------------------------------------------------------------------------

    /** {@code argb} with its alpha replaced. */
    public static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | (alpha << 24);
    }

    /** Linear blend of two ARGB colours, {@code t} in 0..1. */
    public static int mix(int a, int b, float t) {
        if (t <= 0f) {
            return a;
        }
        if (t >= 1f) {
            return b;
        }
        int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    // ---- quads ------------------------------------------------------------------------------------------------

    /**
     * A solid rectangle, batched. Unlike {@link GuiGraphics#fill} this does not flush, so runs of rectangles become
     * one draw call; the batch is drawn when text (or anything else) is drawn next, which keeps paint order.
     */
    public static void rect(GuiGraphics g, int x1, int y1, int x2, int y2, int argb) {
        if (x2 <= x1 || y2 <= y1 || (argb >>> 24) == 0) {
            return;
        }
        quad(g, x1, y1, x2, y2, argb, argb, argb, argb);
    }

    /** A rectangle shaded left to right. */
    public static void gradientH(GuiGraphics g, int x1, int y1, int x2, int y2, int left, int right) {
        if (x2 > x1 && y2 > y1) {
            quad(g, x1, y1, x2, y2, left, left, right, right);
        }
    }

    /** A rectangle shaded top to bottom. */
    public static void gradientV(GuiGraphics g, int x1, int y1, int x2, int y2, int top, int bottom) {
        if (x2 > x1 && y2 > y1) {
            quad(g, x1, y1, x2, y2, top, bottom, bottom, top);
        }
    }

    /** Vertex colours in the order top-left, bottom-left, bottom-right, top-right. */
    private static void quad(GuiGraphics g, float x1, float y1, float x2, float y2, int c1, int c2, int c3, int c4) {
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        vertex(vc, m, x1, y1, c1);
        vertex(vc, m, x1, y2, c2);
        vertex(vc, m, x2, y2, c3);
        vertex(vc, m, x2, y1, c4);
    }

    /** Transforms by hand: {@code VertexConsumer#vertex(Matrix4f, ...)} makes a Vector4f for every vertex. */
    private static void vertex(VertexConsumer vc, Matrix4f m, float x, float y, int argb) {
        vc.vertex(m.m00() * x + m.m10() * y + m.m30(), m.m01() * x + m.m11() * y + m.m31(),
                m.m02() * x + m.m12() * y + m.m32()).color(argb).endVertex();
    }

    /** A 1-px frame just inside the given box. */
    public static void outline(GuiGraphics g, int x, int y, int w, int h, int argb) {
        rect(g, x, y, x + w, y + 1, argb);
        rect(g, x, y + h - 1, x + w, y + h, argb);
        rect(g, x, y + 1, x + 1, y + h - 1, argb);
        rect(g, x + w - 1, y + 1, x + w, y + h - 1, argb);
    }

    /**
     * A straight line of any slope, {@code width} pixels thick, batched like {@link #rect}. For drawing over 3D
     * previews (outlines, leader lines); UI chrome should stay on the pixel grid with {@link #rect}.
     */
    public static void line(GuiGraphics g, float x1, float y1, float x2, float y2, float width, int argb) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1.0e-3f || (argb >>> 24) == 0) {
            return;
        }
        float nx = -dy / len * width * 0.5f, ny = dx / len * width * 0.5f;
        quad2d(g, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x2 - nx, y2 - ny, x2 + nx, y2 + ny, argb);
    }

    /** A flat-coloured quadrilateral through four points given in either winding, batched like {@link #rect}. */
    public static void quad2d(GuiGraphics g, float ax, float ay, float bx, float by, float cx, float cy, float dx,
                              float dy, int argb) {
        if ((argb >>> 24) == 0) {
            return;
        }
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        // The GUI render type culls back faces: emit counter-clockwise on screen (y down), as rect() does.
        float area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax) + (cx - ax) * (dy - ay) - (cy - ay) * (dx - ax);
        if (area < 0f) {
            vertex(vc, m, ax, ay, argb);
            vertex(vc, m, bx, by, argb);
            vertex(vc, m, cx, cy, argb);
            vertex(vc, m, dx, dy, argb);
        } else {
            vertex(vc, m, dx, dy, argb);
            vertex(vc, m, cx, cy, argb);
            vertex(vc, m, bx, by, argb);
            vertex(vc, m, ax, ay, argb);
        }
    }

    // ---- surfaces ---------------------------------------------------------------------------------------------

    /** A panel: flat body, 1-px border, a hairline of light under the top edge and of shade above the bottom. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        rect(g, x + 1, y + 1, x + w - 1, y + h - 1, PANEL);
        outline(g, x, y, w, h, BORDER);
        rect(g, x + 1, y + 1, x + w - 1, y + 2, HILITE);
        rect(g, x + 1, y + h - 2, x + w - 1, y + h - 1, SHADE);
    }

    /** The title strip across the top of a panel, {@code h} tall including its lower separator. */
    public static void panelHeader(GuiGraphics g, int x, int y, int w, int h) {
        rect(g, x + 1, y + 1, x + w - 1, y + h - 1, RAISED);
        rect(g, x + 1, y + 1, x + w - 1, y + 2, HILITE);
        rect(g, x + 1, y + h - 1, x + w - 1, y + h, BORDER);
    }

    /** An inset: dark body, border, a soft shadow under the top edge. */
    public static void well(GuiGraphics g, int x, int y, int w, int h) {
        well(g, x, y, w, h, BORDER);
    }

    public static void well(GuiGraphics g, int x, int y, int w, int h, int border) {
        rect(g, x + 1, y + 1, x + w - 1, y + h - 1, WELL);
        outline(g, x, y, w, h, border);
        rect(g, x + 1, y + 1, x + w - 1, y + 2, SHADE);
    }

    public static void separatorH(GuiGraphics g, int x1, int x2, int y) {
        rect(g, x1, y, x2, y + 1, BORDER);
    }

    public static void separatorV(GuiGraphics g, int x, int y1, int y2) {
        rect(g, x, y1, x + 1, y2, BORDER);
    }

    /** The keyboard-focus ring: an accent frame on the widget's own edge. */
    public static void focusRing(GuiGraphics g, int x, int y, int w, int h) {
        outline(g, x, y, w, h, ACCENT_HOVER);
    }

    /**
     * True when a focus ring should show: the widget has focus and the player last used the keyboard. Clicking a
     * widget also focuses it, and a ring that lingers after a mouse click reads as a stuck highlight.
     */
    public static boolean focusVisible(AbstractWidget widget) {
        return widget.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
    }

    /** A small filled square with a dark rim, used as a colour chip (zone colours, toast strips). */
    public static void chip(GuiGraphics g, int x, int y, int size, int argb) {
        rect(g, x, y, x + size, y + size, BORDER_DARK);
        rect(g, x + 1, y + 1, x + size - 1, y + size - 1, argb);
    }

    // ---- text -------------------------------------------------------------------------------------------------

    /** Flat text (no drop shadow: on dark slate the shadow only muddies the glyphs). */
    public static void text(GuiGraphics g, Font font, String s, int x, int y, int argb) {
        g.drawString(font, s, x, y, argb, false);
    }

    public static void text(GuiGraphics g, Font font, FormattedCharSequence s, int x, int y, int argb) {
        g.drawString(font, s, x, y, argb, false);
    }

    /**
     * {@code s} cut to fit {@code maxWidth} with a trailing ellipsis. Allocates: call it when a layout or a value
     * changes and keep the result, never per frame.
     */
    public static String fit(Font font, String s, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (font.width(s) <= maxWidth) {
            return s;
        }
        int dots = font.width("...");
        if (maxWidth <= dots) {
            return font.plainSubstrByWidth(s, maxWidth);
        }
        return font.plainSubstrByWidth(s, maxWidth - dots).stripTrailing() + "...";
    }

    // ---- scissor ----------------------------------------------------------------------------------------------

    private static final int[] CLIP = new int[4 * 8];
    private static int clipDepth;

    /**
     * Clips drawing to a box in GUI pixels until {@link #endClip}. Nests (the boxes intersect). This is
     * {@link GuiGraphics#enableScissor} without the rectangle object it allocates on every call.
     */
    public static void clip(GuiGraphics g, int x1, int y1, int x2, int y2) {
        g.flush();
        if (clipDepth > 0 && clipDepth < 8) {
            int p = (clipDepth - 1) * 4;
            x1 = Math.max(x1, CLIP[p]);
            y1 = Math.max(y1, CLIP[p + 1]);
            x2 = Math.min(x2, CLIP[p + 2]);
            y2 = Math.min(y2, CLIP[p + 3]);
        }
        if (clipDepth < 8) {
            int p = clipDepth * 4;
            CLIP[p] = x1;
            CLIP[p + 1] = y1;
            CLIP[p + 2] = x2;
            CLIP[p + 3] = y2;
        }
        clipDepth++;
        applyClip(x1, y1, x2, y2);
    }

    public static void endClip(GuiGraphics g) {
        g.flush();
        if (clipDepth > 0) {
            clipDepth--;
        }
        if (clipDepth == 0) {
            RenderSystem.disableScissor();
        } else if (clipDepth <= 8) {
            int p = (clipDepth - 1) * 4;
            applyClip(CLIP[p], CLIP[p + 1], CLIP[p + 2], CLIP[p + 3]);
        }
    }

    private static void applyClip(int x1, int y1, int x2, int y2) {
        Window window = Minecraft.getInstance().getWindow();
        double s = window.getGuiScale();
        RenderSystem.enableScissor((int) (x1 * s), (int) (window.getHeight() - y2 * s),
                Math.max(0, (int) ((x2 - x1) * s)), Math.max(0, (int) ((y2 - y1) * s)));
    }
}
