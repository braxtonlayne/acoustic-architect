package net.acousticarchitect.client.ui;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * The waveform clipper: a time ruler, the waveform with its Start / Loop / End handles and playhead, an overview
 * strip showing which part of the file is in view, and a readout line.
 *
 * <h2>Mouse</h2>
 * <ul>
 *   <li>Wheel zooms around the cursor; Shift + wheel pans. Dragging the waveform pans; a plain click moves the
 *       playhead there.</li>
 *   <li>Click or drag on the ruler scrubs the playhead. Drag on the overview strip moves the view.</li>
 *   <li>Drag a handle (its line has a grab area 4 px either side, and its flag is part of it). Start pushes Loop
 *       ahead of it, Loop stays between Start and End, End stays after Loop. Handles snap to the very start and
 *       end of the file, and to the playhead while Shift is held. Dragging past the edge scrolls the view.</li>
 * </ul>
 * <h2>Keyboard (when focused)</h2>
 * Left/Right pan, {@code +}/{@code -} zoom, Home shows the whole file, {@code Z} zooms to the selection, and
 * {@code S}/{@code L}/{@code E} drop that handle on the playhead.
 *
 * <p>Peaks arrive asynchronously from the {@link WaveformModel}; until the first ones do, a quiet shimmer stands
 * in. Nothing here allocates per frame: every label lives in a reusable buffer that is rewritten only when its
 * value changes, and the columns go to the GUI buffer as one batch.
 */
public class WaveformView extends AbstractWidget {
    private static final int RULER_H = 13, OVERVIEW_H = 6, READOUT_H = 13;
    private static final int GRAB_PX = 4, FLAG_W = 7, FLAG_H = 9;
    private static final int MAX_TICK_LABELS = 40;
    private static final int LABEL_SPACING_PX = 68;
    private static final int RULER_BG = 0xFF151921;
    private static final String[] HANDLE_LETTER = {"", "S", "L", "E"};
    private static final String K = "screen.acoustic_architect.wave.";
    private final String[] handleName = {"", I18n.get(K + "start") + "  ", I18n.get(K + "loop") + "  ",
            I18n.get(K + "end") + "  "};
    private static final int[] HANDLE_COLOR = {0, AATheme.START, AATheme.LOOP, AATheme.END};
    private final String loadingText = I18n.get(K + "loading");
    private final String lenLabel = I18n.get(K + "length");
    private final String sampleLabel = I18n.get(K + "sample") + " ";
    private final String mono = "  " + I18n.get(K + "mono"), stereo = "  " + I18n.get(K + "stereo"),
            multi = "  " + I18n.get(K + "multi");
    /** Replaces the "reading" text while there is no waveform to draw (downloading, failed, nothing loaded). */
    @Nullable
    private String status;
    private int statusW = -1, statusColor = AATheme.TEXT_MUTED;
    private boolean statusBusy = true;

    private static final int DRAG_NONE = 0, DRAG_HANDLE = 1, DRAG_PAN = 2, DRAG_SCRUB = 3, DRAG_OVERVIEW = 4;

    private final WaveformModel model;
    private final WaveformViewport vp = new WaveformViewport();

    // Layout, recomputed when the widget's box changes.
    private int cx, cw, rulerY, waveY, waveH, overviewY, readoutY;
    private int boxX = Integer.MIN_VALUE, boxY, boxW, boxH;

    // Interaction.
    private int drag = DRAG_NONE;
    private int dragHandle;
    private double grabOffsetPx;
    private double panAnchorFrame;
    private double pressX;
    private boolean movedSincePress;
    private int hoverHandle;
    private long lastFrameTime;

    // Peaks requests.
    private long requestedFrom = -1, requestedTo = -1;
    private int requestedBuckets;
    private long lastViewChange;
    private long lastRequestTime;
    private double seenViewStart = Double.NaN, seenFpp;
    private final float[] column = new float[2];

    // Ruler label cache.
    private final AATextBuf[] tickText = new AATextBuf[MAX_TICK_LABELS];
    private final int[] tickPx = new int[MAX_TICK_LABELS];
    private int tickCount;
    private long tickStepMs = 1000;
    private double ticksForViewStart = Double.NaN, ticksForFpp;
    private int ticksForWidth, ticksForRate;

    // Readout cache.
    private final AATextBuf startText = new AATextBuf(12), loopText = new AATextBuf(12), endText = new AATextBuf(12),
            lengthText = new AATextBuf(12), playText = new AATextBuf(12), sampleText = new AATextBuf(20),
            rateText = new AATextBuf(24);
    private long shownStart = -1, shownLoop = -1, shownEnd = -1, shownPlay = -1;
    private int shownRate = -1, shownChannels = -1;
    private int timeW, lenLabelW, loadingW, sampleW;
    private long measuredForTotal = -1;
    private int readoutForWidth = -1;
    private int playX, startX, loopX, endX, lenX, sampleX, rateX;
    private boolean showStart, showLoop, showEnd, showLen, showSample, showRate;

    // Handle value tooltip.
    private final AATextBuf tipTime = new AATextBuf(24), tipSample = new AATextBuf(28);
    private int tipHandle;
    private long tipValue = -1;

    public WaveformView(int x, int y, int width, int height, Component narration, WaveformModel model) {
        super(x, y, width, height, narration);
        this.model = model;
        for (int i = 0; i < tickText.length; i++) {
            tickText[i] = new AATextBuf(12);
        }
    }

    /**
     * What to say in place of the waveform while the model has none: {@code text} null restores the default
     * "reading" line; {@code busy} keeps the moving shimmer (still working) or stops it (failed, nothing loaded).
     */
    public void setStatus(@Nullable String text, boolean busy, int argb) {
        if (!java.util.Objects.equals(text, status)) {
            status = text;
            statusW = -1;
        }
        statusBusy = busy;
        statusColor = argb;
    }

    public WaveformViewport viewport() {
        return vp;
    }

    /** Zooms out to the whole file. */
    public void fit() {
        vp.fit();
    }

    /** Zooms so the selection (Start to End) fills the view with a little margin either side. */
    public void zoomToSelection() {
        long s = model.startFrame(), e = model.endFrame();
        double margin = Math.max(1.0, (e - s) * 0.06);
        vp.showRange(s - margin, e + margin);
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    private void layout() {
        if (boxX == getX() && boxY == getY() && boxW == width && boxH == height) {
            return;
        }
        boxX = getX();
        boxY = getY();
        boxW = width;
        boxH = height;
        cx = boxX + 1;
        cw = Math.max(1, boxW - 2);
        rulerY = boxY + 1;
        readoutY = boxY + boxH - 1 - READOUT_H;
        overviewY = readoutY - OVERVIEW_H;
        waveY = rulerY + RULER_H;
        waveH = Math.max(8, overviewY - waveY);
        readoutForWidth = -1;
    }

    private boolean inWave(double mouseX, double mouseY) {
        return mouseX >= cx && mouseX < cx + cw && mouseY >= waveY && mouseY < waveY + waveH;
    }

    private boolean inRuler(double mouseX, double mouseY) {
        return mouseX >= cx && mouseX < cx + cw && mouseY >= rulerY && mouseY < waveY;
    }

    private boolean inOverview(double mouseX, double mouseY) {
        return mouseX >= cx && mouseX < cx + cw && mouseY >= overviewY && mouseY < readoutY;
    }

    private long handleFrame(int handle) {
        return handle == WaveformViewport.HANDLE_START ? model.startFrame()
                : handle == WaveformViewport.HANDLE_LOOP ? model.loopFrame() : model.endFrame();
    }

    /** Left edge of a handle's flag, relative to the waveform: flags sit right of Start/Loop and left of End. */
    private int flagLeft(int handle, int px) {
        if (handle == WaveformViewport.HANDLE_END) {
            return px - FLAG_W >= 0 ? px - FLAG_W : px + 1;
        }
        return px + 1 + FLAG_W <= cw ? px + 1 : px - FLAG_W;
    }

    private int flagTop(int handle) {
        return handle == WaveformViewport.HANDLE_LOOP ? waveY + waveH - FLAG_H : waveY;
    }

    private int handleAt(double mouseX, double mouseY) {
        if (!inWave(mouseX, mouseY)) {
            return WaveformViewport.HANDLE_NONE;
        }
        double px = mouseX - cx;
        double sPx = vp.frameToPx(model.startFrame()), lPx = vp.frameToPx(model.loopFrame()),
                ePx = vp.frameToPx(model.endFrame());
        for (int handle = WaveformViewport.HANDLE_END; handle >= WaveformViewport.HANDLE_START; handle--) {
            int hx = (int) Math.round(handle == WaveformViewport.HANDLE_START ? sPx
                    : handle == WaveformViewport.HANDLE_LOOP ? lPx : ePx);
            int fx = flagLeft(handle, hx), fy = flagTop(handle);
            if (px >= fx && px < fx + FLAG_W && mouseY >= fy && mouseY < fy + FLAG_H) {
                return handle;
            }
        }
        return WaveformViewport.hitHandle(px, (mouseY - waveY) / waveH, sPx, lPx, ePx, GRAB_PX);
    }

    // ---- render -----------------------------------------------------------------------------------------------

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        layout();
        Font font = Minecraft.getInstance().font;
        long now = Util.getMillis();
        double dt = lastFrameTime == 0 ? 0.016 : Math.min(0.1, (now - lastFrameTime) / 1000.0);
        lastFrameTime = now;

        long total = model.totalFrames();
        int rate = Math.max(1, model.sampleRate());
        vp.configure(total, rate, cw);
        measure(font, total);

        // Dragging a handle past either edge scrolls the view under it.
        if (drag == DRAG_HANDLE) {
            double over = mouseX < cx + 6 ? mouseX - (cx + 6) : mouseX > cx + cw - 6 ? mouseX - (cx + cw - 6) : 0;
            if (over != 0) {
                vp.panPixels(over * dt * 12.0);
                dragHandleTo(mouseX);
            }
        }
        long start = model.startFrame(), loop = model.loopFrame(), end = model.endFrame();
        long play = model.playheadFrame();
        if (model.isPlaying() && drag == DRAG_NONE) {
            double ppx = vp.frameToPx(play);
            if (ppx < 0 || ppx >= cw) {
                vp.panToAnchor(play, cw * 0.08);
            }
        }
        if (vp.viewStart() != seenViewStart || vp.framesPerPixel() != seenFpp) {
            seenViewStart = vp.viewStart();
            seenFpp = vp.framesPerPixel();
            lastViewChange = now;
        }
        requestPeaksIfNeeded(now);

        int x = getX(), y = getY();
        AATheme.well(g, x, y, width, height, AATheme.focusVisible(this) ? AATheme.ACCENT_HOVER : AATheme.BORDER);
        AATheme.rect(g, cx, rulerY, cx + cw, waveY - 1, RULER_BG);
        AATheme.rect(g, cx, waveY - 1, cx + cw, waveY, AATheme.BORDER);

        int sPx = clampPx(vp.frameToPx(start)), lPx = clampPx(vp.frameToPx(loop)), ePx = clampPx(vp.frameToPx(end));
        int waveBottom = waveY + waveH;
        // Region tints: the intro (start to loop) and the loop body (loop to end) read as two different areas.
        boolean hasClip = total > 0;
        if (hasClip) {
            AATheme.rect(g, cx + sPx, waveY, cx + lPx, waveBottom, AATheme.WAVE_INTRO_TINT);
            AATheme.rect(g, cx + lPx, waveY, cx + ePx, waveBottom, AATheme.WAVE_LOOP_TINT);
        }

        updateTicks(rate);
        drawGrid(g, rate);
        int mid = waveY + waveH / 2;
        AATheme.rect(g, cx, mid, cx + cw, mid + 1, AATheme.WAVE_CENTER);

        float[] peaks = model.peaks();
        if (peaks == null || total <= 0) {
            drawLoading(g, statusBusy || status == null ? now : -1L, mid);
        } else {
            drawColumns(g, peaks, start, loop, end, mid);
        }

        // With no clip there is nothing to trim: no handles, no playhead.
        hoverHandle = !hasClip ? WaveformViewport.HANDLE_NONE : drag == DRAG_HANDLE ? dragHandle
                : drag == DRAG_NONE && isHovered ? handleAt(mouseX, mouseY) : WaveformViewport.HANDLE_NONE;
        if (hasClip) {
            drawHandle(g, WaveformViewport.HANDLE_START, start);
            drawHandle(g, WaveformViewport.HANDLE_LOOP, loop);
            drawHandle(g, WaveformViewport.HANDLE_END, end);
            drawPlayhead(g, play);
        }
        drawOverview(g, total, start, loop, end, play);
        g.flush();

        // ---- text, after every quad of this widget ----
        for (int i = 0; i < tickCount; i++) {
            AATheme.text(g, font, tickText[i], cx + tickPx[i] + 3, rulerY + 2, AATheme.TEXT_MUTED);
        }
        if (hasClip) {
            drawFlagLetter(g, font, WaveformViewport.HANDLE_START, start);
            drawFlagLetter(g, font, WaveformViewport.HANDLE_LOOP, loop);
            drawFlagLetter(g, font, WaveformViewport.HANDLE_END, end);
        }
        if (peaks == null || total <= 0) {
            if (status == null) {
                AATheme.text(g, font, loadingText, cx + (cw - loadingW) / 2, mid - 14, AATheme.TEXT_MUTED);
            } else {
                if (statusW < 0) {
                    statusW = font.width(status);
                }
                AATheme.text(g, font, status, cx + (cw - statusW) / 2, mid - 14, statusColor);
            }
        }
        drawReadout(g, font, start, loop, end, play, rate);
        if (hoverHandle != WaveformViewport.HANDLE_NONE) {
            drawHandleTip(g, font, hoverHandle, handleFrame(hoverHandle), rate, mouseY);
        }
    }

    private int clampPx(double px) {
        return (int) Math.max(0, Math.min(cw, Math.round(px)));
    }

    private void measure(Font font, long total) {
        if (timeW == 0) {
            timeW = font.width("00:00.000");
            lenLabelW = font.width(lenLabel);
            loadingW = font.width(loadingText);
        }
        if (total != measuredForTotal) {
            measuredForTotal = total;
            TimeFormat.grouped(sampleText.clear().sb.append('#'), total);
            sampleW = font.width(sampleText);
            shownPlay = -1;
            readoutForWidth = -1;
        }
    }

    private void requestPeaksIfNeeded(long now) {
        if (model.totalFrames() <= 0) {
            return;
        }
        float[] peaks = model.peaks();
        boolean have = peaks != null;
        if (!vp.needsPeaks(have, model.peaksFrom(), model.peaksTo(), have ? peaks.length >> 1 : 0)) {
            return;
        }
        // Wait for the view to settle (a wheel zoom is many small steps), but never leave the view empty for long.
        boolean settled = now - lastViewChange >= 120L;
        boolean starving = !have && now - lastRequestTime >= 250L;
        if (!settled && !starving) {
            return;
        }
        long from = vp.requestFrom(), to = vp.requestTo();
        int buckets = WaveformViewport.bucketsFor(cw);
        if (from == requestedFrom && to == requestedTo && buckets == requestedBuckets) {
            return;
        }
        requestedFrom = from;
        requestedTo = to;
        requestedBuckets = buckets;
        lastRequestTime = now;
        model.requestPeaks(from, to, buckets);
    }

    private void updateTicks(int rate) {
        if (vp.viewStart() == ticksForViewStart && vp.framesPerPixel() == ticksForFpp && cw == ticksForWidth
                && rate == ticksForRate) {
            return;
        }
        ticksForViewStart = vp.viewStart();
        ticksForFpp = vp.framesPerPixel();
        ticksForWidth = cw;
        ticksForRate = rate;
        tickStepMs = WaveformViewport.tickStepMillis(vp.framesPerPixel(), rate, LABEL_SPACING_PX);
        double viewStartMs = vp.viewStart() * 1000.0 / rate;
        long k = (long) Math.ceil(viewStartMs / tickStepMs - 1e-9);
        tickCount = 0;
        while (tickCount < MAX_TICK_LABELS) {
            long ms = k * tickStepMs;
            int px = (int) Math.round(vp.frameToPx(WaveformViewport.millisToFrame(ms, rate)));
            if (px >= cw) {
                break;
            }
            // A label that would run off the right edge is left out; its tick is still drawn.
            if (px >= 0 && px + 3 + timeW <= cw) {
                StringBuilder label = TimeFormat.mmssmmmFromMillis(tickText[tickCount].clear().sb, ms);
                if (tickStepMs % 1000L == 0L) {
                    // Whole-second ticks read better without ".000".
                    label.setLength(label.length() - 4);
                }
                tickPx[tickCount] = px;
                tickCount++;
            }
            k++;
        }
    }

    private void drawGrid(GuiGraphics g, int rate) {
        int div = WaveformViewport.minorDivisions(tickStepMs);
        double minorMs = tickStepMs / (double) div;
        double viewStartMs = vp.viewStart() * 1000.0 / rate;
        long k = (long) Math.ceil(viewStartMs / minorMs - 1e-9);
        int waveBottom = waveY + waveH;
        for (int guard = 0; guard < 2048; guard++, k++) {
            double frame = k * minorMs * rate / 1000.0;
            int px = (int) Math.round(vp.frameToPx(frame));
            if (px >= cw) {
                break;
            }
            if (px < 0) {
                continue;
            }
            boolean major = k % div == 0;
            AATheme.rect(g, cx + px, major ? rulerY + 1 : waveY - 4, cx + px + 1, waveY - 1,
                    major ? AATheme.TEXT_MUTED : AATheme.BORDER_STRONG);
            if (major) {
                AATheme.rect(g, cx + px, waveY, cx + px + 1, waveBottom, AATheme.WAVE_GRID);
            }
        }
    }

    private void drawColumns(GuiGraphics g, float[] peaks, long start, long loop, long end, int mid) {
        long from = model.peaksFrom(), to = model.peaksTo();
        double fpp = vp.framesPerPixel(), f = vp.viewStart();
        float amp = waveH / 2f - 3f;
        for (int px = 0; px < cw; px++, f += fpp) {
            if (!WaveformViewport.columnMinMax(peaks, from, to, f, f + fpp, column)) {
                continue;
            }
            float lo = Math.max(-1f, column[0]), hi = Math.min(1f, column[1]);
            int top = mid - Math.round(hi * amp), bottom = mid - Math.round(lo * amp) + 1;
            double center = f + fpp * 0.5;
            int color = center < start || center >= end ? AATheme.WAVE_OUTSIDE
                    : center < loop ? AATheme.WAVE_INTRO : AATheme.WAVE_LOOP;
            AATheme.rect(g, cx + px, top, cx + px + 1, bottom, color);
        }
    }

    /** Placeholder while the first peaks are on their way: faint bars with a slow band of light crossing them. */
    private void drawLoading(GuiGraphics g, long now, int mid) {
        float amp = waveH / 2f - 6f;
        for (int px = 2; px < cw - 2; px += 3) {
            double t = px * 0.071;
            double shape = 0.35 + 0.3 * Math.sin(t) * Math.sin(t * 0.37 + 1.3) + 0.25 * Math.sin(t * 2.9);
            int h = Math.max(1, (int) (Math.abs(shape) * amp));
            AATheme.rect(g, cx + px, mid - h, cx + px + 2, mid + h + 1, 0xFF1A1F29);
        }
        if (now < 0L) {
            return;
        }
        int band = 90;
        int bx = cx + (int) (now % 1800L * (cw + band * 2) / 1800L) - band * 2;
        AATheme.clip(g, cx, waveY, cx + cw, waveY + waveH);
        AATheme.gradientH(g, bx, waveY, bx + band, waveY + waveH, 0x00FFFFFF, 0x14FFFFFF);
        AATheme.gradientH(g, bx + band, waveY, bx + band * 2, waveY + waveH, 0x14FFFFFF, 0x00FFFFFF);
        AATheme.endClip(g);
    }

    private void drawHandle(GuiGraphics g, int handle, long frame) {
        double exact = vp.frameToPx(frame);
        if (exact < -0.5 || exact > cw + 0.5) {
            return;
        }
        int px = (int) Math.max(0, Math.min(cw - 1, Math.round(exact)));
        int color = HANDLE_COLOR[handle];
        boolean hot = handle == hoverHandle;
        int lx = cx + px, bottom = waveY + waveH;
        if (hot) {
            AATheme.rect(g, lx - 2, waveY, lx + 3, bottom, AATheme.withAlpha(color, 0x38));
        }
        AATheme.rect(g, lx, waveY, lx + 1, bottom, color);
        int fx = cx + flagLeft(handle, px), fy = flagTop(handle);
        AATheme.rect(g, fx, fy, fx + FLAG_W, fy + FLAG_H, hot ? AATheme.mix(color, 0xFFFFFFFF, 0.35f) : color);
    }

    private void drawFlagLetter(GuiGraphics g, Font font, int handle, long frame) {
        double exact = vp.frameToPx(frame);
        if (exact < -0.5 || exact > cw + 0.5) {
            return;
        }
        int px = (int) Math.max(0, Math.min(cw - 1, Math.round(exact)));
        AATheme.text(g, font, HANDLE_LETTER[handle], cx + flagLeft(handle, px) + 1, flagTop(handle) + 1,
                AATheme.BORDER_DARK);
    }

    private void drawPlayhead(GuiGraphics g, long play) {
        double exact = vp.frameToPx(play);
        if (exact < -0.5 || exact > cw + 0.5) {
            return;
        }
        int lx = cx + (int) Math.max(0, Math.min(cw - 1, Math.round(exact)));
        AATheme.rect(g, lx - 1, rulerY, lx + 2, waveY + waveH, 0x30000000);
        AATheme.rect(g, lx, rulerY + 4, lx + 1, waveY + waveH, AATheme.PLAYHEAD);
        // The cap: a small downward wedge in the ruler.
        AATheme.rect(g, lx - 3, rulerY, lx + 4, rulerY + 2, AATheme.PLAYHEAD);
        AATheme.rect(g, lx - 2, rulerY + 2, lx + 3, rulerY + 3, AATheme.PLAYHEAD);
        AATheme.rect(g, lx - 1, rulerY + 3, lx + 2, rulerY + 4, AATheme.PLAYHEAD);
    }

    private void drawOverview(GuiGraphics g, long total, long start, long loop, long end, long play) {
        int y1 = overviewY + 1, y2 = readoutY - 1;
        AATheme.rect(g, cx, overviewY, cx + cw, overviewY + 1, AATheme.BORDER);
        AATheme.rect(g, cx, readoutY - 1, cx + cw, readoutY, AATheme.BORDER);
        AATheme.rect(g, cx, y1, cx + cw, y2, RULER_BG);
        if (total <= 0) {
            return;
        }
        double scale = cw / (double) total;
        int s = cx + (int) (start * scale), l = cx + (int) (loop * scale), e = cx + (int) Math.ceil(end * scale);
        AATheme.rect(g, s, y1 + 1, Math.max(s, l), y2 - 1, AATheme.withAlpha(AATheme.START, 0x90));
        AATheme.rect(g, l, y1 + 1, Math.max(l + 1, e), y2 - 1, AATheme.withAlpha(AATheme.LOOP, 0x90));
        if (!vp.isFit()) {
            int v1 = cx + (int) (vp.viewStart() * scale), v2 = cx + (int) Math.ceil(vp.viewEnd() * scale);
            v2 = Math.max(v1 + 3, Math.min(cx + cw, v2));
            AATheme.rect(g, v1, y1, v2, y2, 0x30FFFFFF);
            AATheme.rect(g, v1, y1, v1 + 1, y2, AATheme.TEXT_DIM);
            AATheme.rect(g, v2 - 1, y1, v2, y2, AATheme.TEXT_DIM);
        }
        int p = cx + (int) Math.min(cw - 1, play * scale);
        AATheme.rect(g, p, y1, p + 1, y2, AATheme.PLAYHEAD);
    }

    private void layoutReadout() {
        if (readoutForWidth == cw) {
            return;
        }
        readoutForWidth = cw;
        int limit = cx + cw - 5;
        int x = cx + 5;
        playX = x + AAIcon.SIZE + 3;
        x = playX + timeW + 10;
        showStart = x + 5 + timeW <= limit;
        startX = x + 5;
        x = showStart ? startX + timeW + 8 : x;
        showLoop = showStart && x + 5 + timeW <= limit;
        loopX = x + 5;
        x = showLoop ? loopX + timeW + 8 : x;
        showEnd = showLoop && x + 5 + timeW <= limit;
        endX = x + 5;
        x = showEnd ? endX + timeW + 10 : x;
        showLen = showEnd && x + lenLabelW + 4 + timeW <= limit;
        lenX = x;
        x = showLen ? lenX + lenLabelW + 4 + timeW + 10 : x;
        showSample = showLen && x + sampleW <= limit;
        sampleX = x;
        x = showSample ? sampleX + sampleW + 10 : x;
        showRate = showLen && x + rateText.width <= limit;
        rateX = limit - rateText.width;
    }

    private void drawReadout(GuiGraphics g, Font font, long start, long loop, long end, long play, int rate) {
        if (rate != shownRate || model.channels() != shownChannels) {
            shownRate = rate;
            shownChannels = model.channels();
            StringBuilder sb = TimeFormat.kiloHertz(rateText.clear().sb, rate);
            sb.append(shownChannels == 1 ? mono : shownChannels == 2 ? stereo : multi);
            rateText.width = font.width(rateText);
            readoutForWidth = -1;
        }
        layoutReadout();
        if (start != shownStart || end != shownEnd) {
            TimeFormat.mmssmmm(lengthText.clear().sb, end - start, rate);
        }
        if (start != shownStart) {
            shownStart = start;
            TimeFormat.mmssmmm(startText.clear().sb, start, rate);
        }
        if (loop != shownLoop) {
            shownLoop = loop;
            TimeFormat.mmssmmm(loopText.clear().sb, loop, rate);
        }
        if (end != shownEnd) {
            shownEnd = end;
            TimeFormat.mmssmmm(endText.clear().sb, end, rate);
        }
        if (play != shownPlay) {
            shownPlay = play;
            TimeFormat.mmssmmm(playText.clear().sb, play, rate);
            TimeFormat.grouped(sampleText.clear().sb.append('#'), play);
        }
        int ty = readoutY + 3;
        boolean playing = model.isPlaying();
        (playing ? AAIcon.PLAY : AAIcon.STOP).draw(g, cx + 5, ty, playing ? AATheme.START : AATheme.TEXT_MUTED);
        if (showStart) {
            AATheme.rect(g, startX - 5, ty, startX - 3, ty + 8, AATheme.START);
        }
        if (showLoop) {
            AATheme.rect(g, loopX - 5, ty, loopX - 3, ty + 8, AATheme.LOOP);
        }
        if (showEnd) {
            AATheme.rect(g, endX - 5, ty, endX - 3, ty + 8, AATheme.END);
        }
        AATheme.text(g, font, playText, playX, ty, AATheme.TEXT);
        if (showStart) {
            AATheme.text(g, font, startText, startX, ty, AATheme.TEXT_DIM);
        }
        if (showLoop) {
            AATheme.text(g, font, loopText, loopX, ty, AATheme.TEXT_DIM);
        }
        if (showEnd) {
            AATheme.text(g, font, endText, endX, ty, AATheme.TEXT_DIM);
        }
        if (showLen) {
            AATheme.text(g, font, lenLabel, lenX, ty, AATheme.TEXT_MUTED);
            AATheme.text(g, font, lengthText, lenX + lenLabelW + 4, ty, AATheme.TEXT);
        }
        if (showSample) {
            AATheme.text(g, font, sampleText, sampleX, ty, AATheme.TEXT_MUTED);
        }
        if (showRate) {
            AATheme.text(g, font, rateText, rateX, ty, AATheme.TEXT_MUTED);
        }
    }

    private void drawHandleTip(GuiGraphics g, Font font, int handle, long frame, int rate, int mouseY) {
        if (handle != tipHandle || frame != tipValue) {
            tipHandle = handle;
            tipValue = frame;
            TimeFormat.mmssmmm(tipTime.clear().sb.append(handleName[handle]), frame, rate);
            tipTime.width = font.width(tipTime);
            TimeFormat.grouped(tipSample.clear().sb.append(sampleLabel), frame);
            tipSample.width = font.width(tipSample);
        }
        Minecraft mc = Minecraft.getInstance();
        int w = Math.max(tipTime.width, tipSample.width) + 8, h = 26;
        int hx = cx + (int) Math.round(vp.frameToPx(frame));
        int tx = AATooltip.place(hx + 10, w, mc.getWindow().getGuiScaledWidth(), hx - 10 - w);
        int ty = AATooltip.place(Math.max(waveY + 12, Math.min(mouseY - h / 2, waveY + waveH - h - 12)), h,
                mc.getWindow().getGuiScaledHeight(), waveY);
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 350f);
        AATooltip.drawBox(g, tx, ty, w, h);
        AATheme.rect(g, tx + 1, ty + 1, tx + 3, ty + h - 1, HANDLE_COLOR[handle]);
        AATheme.text(g, font, tipTime, tx + 5, ty + 4, AATheme.TEXT);
        AATheme.text(g, font, tipSample, tx + 5, ty + 14, AATheme.TEXT_DIM);
        g.pose().popPose();
    }

    // ---- input ------------------------------------------------------------------------------------------------

    private void dragHandleTo(double mouseX) {
        long wanted = vp.pxToFrameClamped(mouseX - cx - grabOffsetPx);
        long total = model.totalFrames();
        wanted = WaveformViewport.snap(wanted, vp.framesPerPixel(), total, model.playheadFrame(),
                Screen.hasShiftDown(), 5.0);
        switch (dragHandle) {
            case WaveformViewport.HANDLE_START -> {
                long s = WaveformViewport.constrainStart(wanted, model.endFrame());
                if (s != model.startFrame()) {
                    model.setStartFrame(s);
                }
                if (model.loopFrame() < s) {
                    model.setLoopFrame(s);
                }
            }
            case WaveformViewport.HANDLE_LOOP -> {
                long l = WaveformViewport.constrainLoop(wanted, model.startFrame(), model.endFrame());
                if (l != model.loopFrame()) {
                    model.setLoopFrame(l);
                }
            }
            case WaveformViewport.HANDLE_END -> {
                long e = WaveformViewport.constrainEnd(wanted, model.loopFrame(), total);
                if (e != model.endFrame()) {
                    model.setEndFrame(e);
                }
            }
            default -> {
            }
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        layout();
        pressX = mouseX;
        movedSincePress = false;
        if (inRuler(mouseX, mouseY)) {
            drag = DRAG_SCRUB;
            model.seek(vp.pxToFrameClamped(mouseX - cx));
        } else if (inOverview(mouseX, mouseY)) {
            drag = DRAG_OVERVIEW;
            vp.centerOn((mouseX - cx) / cw * vp.totalFrames());
        } else if (inWave(mouseX, mouseY)) {
            int handle = handleAt(mouseX, mouseY);
            if (handle != WaveformViewport.HANDLE_NONE) {
                drag = DRAG_HANDLE;
                dragHandle = handle;
                grabOffsetPx = mouseX - cx - vp.frameToPx(handleFrame(handle));
            } else {
                drag = DRAG_PAN;
                panAnchorFrame = vp.pxToFrame(mouseX - cx);
            }
        } else {
            drag = DRAG_NONE;
        }
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
        if (Math.abs(mouseX - pressX) > 2) {
            movedSincePress = true;
        }
        switch (drag) {
            case DRAG_HANDLE -> dragHandleTo(mouseX);
            case DRAG_PAN -> {
                if (movedSincePress) {
                    vp.panToAnchor(panAnchorFrame, mouseX - cx);
                }
            }
            case DRAG_SCRUB -> model.seek(vp.pxToFrameClamped(Math.max(0, Math.min(cw, mouseX - cx))));
            case DRAG_OVERVIEW -> vp.centerOn((mouseX - cx) / cw * vp.totalFrames());
            default -> {
            }
        }
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        if (drag == DRAG_PAN && !movedSincePress) {
            model.seek(vp.pxToFrameClamped(mouseX - cx));
        }
        drag = DRAG_NONE;
        dragHandle = WaveformViewport.HANDLE_NONE;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!active || !visible || delta == 0) {
            return false;
        }
        layout();
        if (Screen.hasShiftDown()) {
            vp.panPixels(-delta * cw * 0.1);
        } else {
            vp.zoomAt(Math.max(0, Math.min(cw, mouseX - cx)), Math.pow(0.8, delta));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!active || !visible) {
            return false;
        }
        long play = model.playheadFrame();
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> vp.panPixels(-cw * 0.1);
            case GLFW.GLFW_KEY_RIGHT -> vp.panPixels(cw * 0.1);
            case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> vp.zoomAt(cw * 0.5, 0.8);
            case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> vp.zoomAt(cw * 0.5, 1.25);
            case GLFW.GLFW_KEY_HOME -> vp.fit();
            case GLFW.GLFW_KEY_Z -> zoomToSelection();
            case GLFW.GLFW_KEY_S -> {
                dragHandle = WaveformViewport.HANDLE_START;
                setHandle(play);
            }
            case GLFW.GLFW_KEY_L -> {
                dragHandle = WaveformViewport.HANDLE_LOOP;
                setHandle(play);
            }
            case GLFW.GLFW_KEY_E -> {
                dragHandle = WaveformViewport.HANDLE_END;
                setHandle(play);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Moves the handle named by {@link #dragHandle} to a frame through the same constraints as a drag. */
    private void setHandle(long frame) {
        double savedOffset = grabOffsetPx;
        grabOffsetPx = 0;
        dragHandleTo(cx + vp.frameToPx(frame));
        grabOffsetPx = savedOffset;
        dragHandle = WaveformViewport.HANDLE_NONE;
    }

    @Override
    public void setFocused(boolean focused) {
        super.setFocused(focused);
        if (!focused) {
            drag = DRAG_NONE;
            dragHandle = WaveformViewport.HANDLE_NONE;
        }
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager handler) {
        // Silent: clicks here scrub and drag, they are not button presses.
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        int rate = Math.max(1, model.sampleRate());
        output.add(NarratedElementType.TITLE, Component.empty().append(getMessage())
                .append(". ").append(Component.translatable(K + "narration",
                        TimeFormat.mmssmmm(model.startFrame(), rate), TimeFormat.mmssmmm(model.loopFrame(), rate),
                        TimeFormat.mmssmmm(model.endFrame(), rate))));
    }
}
