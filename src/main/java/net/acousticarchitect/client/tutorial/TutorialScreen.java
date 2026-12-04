package net.acousticarchitect.client.tutorial;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.acousticarchitect.client.screen.StudioKeys;
import net.acousticarchitect.client.ui.AAButton;
import net.acousticarchitect.client.ui.AAIcon;
import net.acousticarchitect.client.ui.AAScreen;
import net.acousticarchitect.client.ui.AAScrollList;
import net.acousticarchitect.client.ui.AATheme;
import net.acousticarchitect.client.ui.AAToggle;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.tutorial.SceneTimeline;
import net.acousticarchitect.tutorial.TutorialAction;
import net.acousticarchitect.tutorial.TutorialChapter;
import net.acousticarchitect.tutorial.TutorialIndex;
import net.acousticarchitect.tutorial.TutorialProgress;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * The tutorial: chapters on the left, an animated 3D scene in the middle, the step's caption and Back / Replay /
 * Next below it. Opened by {@code /acousticarchitect tutorial}, the Studio's Tutorial button or the key mapping.
 *
 * <p>Keys: Right or Space next step, Left previous step, R replay, Up/Down previous/next chapter, Esc close. Drag
 * the scene to turn it, scroll over it to zoom.
 *
 * <p>All text, wrapping and scene lookups are prepared when the step or the layout changes
 * ({@link #enterStep}); a frame only draws from those caches. The clock is the screen's own tick, so nothing runs
 * once it is closed.
 */
public final class TutorialScreen extends AAScreen {
    private static final int MARGIN = 4, GAP = 4;
    private static final int ROW_H = 18;
    private static final int DOT = 6, DOT_GAP = 4, DOT_WIDE = 14;
    /** Volume of a step's example sound. */
    private static final float SOUND_VOLUME = 0.3f;

    /** A row of the chapter list: a category heading or a chapter. */
    private static final class Entry {
        final boolean heading;
        /** Index into {@link #chapters}, -1 for a heading. */
        final int chapter;
        final String title;
        final ItemStack icon;
        String fitted = "";

        Entry(boolean heading, int chapter, String title, ItemStack icon) {
            this.heading = heading;
            this.chapter = chapter;
            this.title = title;
            this.icon = icon;
        }
    }

    private final TutorialProgress progress = TutorialOpener.progress();
    private final SceneTimeline timeline = new SceneTimeline();
    private final TutorialSceneRenderer scene = new TutorialSceneRenderer();
    private final List<TutorialChapter> chapters = new ArrayList<>();
    private final List<Entry> entries = new ArrayList<>();
    private final List<String> loadErrors = new ArrayList<>();
    @Nullable
    private final String startChapter;
    private boolean loaded;

    private int chapter = -1;
    private int step;
    /** Ticks since the step started (it keeps counting after the step's duration so rings and hints keep moving). */
    private int stepTicks;
    /** Bit i set: the example sound of visual i of this step has been played. */
    private long soundsPlayed;
    private float yawOffset, pitchOffset, zoomFactor = 1f;
    private boolean turning;

    // Layout, set in init().
    private int headerH, listX, listY, listW, listH, mainX, mainW, viewY, viewH, barY, barH, textLines;
    private int sceneX, sceneY, sceneW, sceneH;
    private int dotsX, dotsY;

    // Texts, rebuilt in enterStep().
    private List<FormattedCharSequence> caption = List.of();
    private String chapterTitle = "", stepLabel = "", progressLabel = "", brand = "", word = "", hint = "";
    private String emptyText = "", chaptersLabel = "";
    private int stepLabelWidth, brandWidth, hintWidth;

    @Nullable
    private AAScrollList<Entry> list;
    @Nullable
    private AAButton back, next;

    public TutorialScreen(@Nullable String startChapter) {
        super(tr("tutorial.title"));
        this.startChapter = startChapter;
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable(StudioKeys.SCREEN + key, args);
    }

    private static MutableComponent tip(String key) {
        return Component.translatable(StudioKeys.TOOLTIP + key);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- loading ----------------------------------------------------------------------------------------------------

    private void load() {
        loaded = true;
        TutorialLibrary library = TutorialLibrary.load(minecraft.getResourceManager());
        loadErrors.addAll(library.errors());
        for (TutorialIndex.Category category : library.index().categories()) {
            boolean headed = false;
            for (String id : category.chapters()) {
                TutorialChapter ch = library.chapters().get(id);
                if (ch == null) {
                    continue;
                }
                if (!headed) {
                    headed = true;
                    entries.add(new Entry(true, -1, I18n.get(category.titleKey()), ItemStack.EMPTY));
                }
                entries.add(new Entry(false, chapters.size(), I18n.get(ch.titleKey()), icon(ch.icon())));
                chapters.add(ch);
            }
        }
        int start = 0;
        boolean asked = false;
        for (int i = 0; i < chapters.size(); i++) {
            if (chapters.get(i).id().equals(startChapter)) {
                start = i;
                asked = true;
            }
        }
        if (!asked) {
            // Start at the first chapter not watched yet, so the tutorial picks up where the player left off.
            for (int i = 0; i < chapters.size(); i++) {
                if (!progress.isDone(chapters.get(i).id())) {
                    start = i;
                    break;
                }
            }
        }
        if (!chapters.isEmpty()) {
            chapter = start;
            step = 0;
            scene.setChapter(chapters.get(chapter));
        }
    }

    private static ItemStack icon(String id) {
        ResourceLocation key = CoreCodec.parseId(id);
        Item item = ForgeRegistries.ITEMS.getValue(key);
        return item == null || item == Items.AIR ? new ItemStack(Items.BOOK) : new ItemStack(item);
    }

    // ---- layout -----------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        if (!loaded) {
            load();
        }
        Font f = font;
        boolean compact = width < 600 || height < 320;
        headerH = compact ? 20 : AATheme.HEADER_H;
        listX = MARGIN;
        listY = headerH + GAP;
        listW = Math.max(104, Math.min(172, width / 4));
        listH = height - listY - MARGIN;
        mainX = listX + listW + GAP;
        mainW = width - mainX - MARGIN;
        textLines = mainW < 430 ? 4 : 3;
        barH = AATheme.PAD + 2 + textLines * 10 + AATheme.PAD + AATheme.CTRL_H + AATheme.PAD;
        viewY = listY;
        viewH = height - viewY - MARGIN - barH - GAP;
        barY = viewY + viewH + GAP;
        sceneX = mainX + 1;
        sceneY = viewY + AATheme.TAB_H + 1;
        sceneW = mainW - 2;
        sceneH = viewH - AATheme.TAB_H - 2;

        brand = I18n.get(StudioKeys.SCREEN + "brand");
        brandWidth = f.width(brand);
        word = I18n.get(StudioKeys.SCREEN + "tutorial.title");
        hint = I18n.get(StudioKeys.SCREEN + "tutorial.drag_hint");
        hintWidth = f.width(hint);
        emptyText = I18n.get(StudioKeys.SCREEN + "tutorial.empty");
        chaptersLabel = I18n.get(StudioKeys.SCREEN + "tutorial.chapters");

        int cy = (headerH - AATheme.CTRL_H) / 2;
        int closeX = width - MARGIN - AATheme.CTRL_H;
        addRenderableWidget(AAButton.icon(closeX, cy, AAIcon.CLOSE, tr("close"), this::onClose));
        MutableComponent soundsLabel = tr("tutorial.sounds");
        int soundsW = f.width(soundsLabel) + 34;
        addRenderableWidget(AAToggle.toggle(closeX - GAP - soundsW, cy, soundsW, soundsLabel, progress.sounds(),
                progress::setSounds).tooltip(tip("tutorial.sounds")));

        int listTop = listY + AATheme.TAB_H + 1;
        int rowWidth = listW - 2 - AATheme.SCROLLBAR_W - 3;
        for (Entry e : entries) {
            e.fitted = AATheme.fit(f, e.title, e.heading ? rowWidth - 6 : rowWidth - 20 - 12);
        }
        AAScrollList<Entry> rows = new AAScrollList<>(listX + 1, listTop, listW - 2, listH - AATheme.TAB_H - 2 - 14,
                tr("tutorial.chapters"), ROW_H, this::renderRow);
        rows.setItems(entries);
        rows.onSelect(this::onRowSelected);
        list = addRenderableWidget(rows);

        int by = barY + barH - AATheme.PAD - AATheme.CTRL_H;
        MutableComponent backLabel = tr("tutorial.back");
        int backW = AAButton.widthFor(f, backLabel, true);
        back = addRenderableWidget(AAButton.secondary(mainX + AATheme.PAD + 1, by, backW, backLabel,
                AAIcon.CHEVRON_LEFT, this::previousStep));
        addRenderableWidget(AAButton.icon(mainX + AATheme.PAD + 1 + backW + GAP, by, AAIcon.LOOP,
                tip("tutorial.replay"), this::replay));
        int nextW = Math.max(AAButton.widthFor(f, tr("tutorial.next"), true),
                Math.max(AAButton.widthFor(f, tr("tutorial.next_chapter"), true),
                        AAButton.widthFor(f, tr("close"), true)));
        next = addRenderableWidget(AAButton.primary(mainX + mainW - AATheme.PAD - 1 - nextW, by, nextW,
                tr("tutorial.next"), AAIcon.CHEVRON_RIGHT, this::nextStep));

        if (chapter >= 0) {
            enterStep(false);
        } else {
            back.active = false;
            next.active = false;
        }
    }

    /**
     * Prepares everything the frame draws for the current chapter and step. {@code restart} is false when only the
     * layout changed (a resize), so the animation carries on where it was.
     */
    private void enterStep(boolean restart) {
        TutorialChapter ch = chapters.get(chapter);
        timeline.enter(ch, step);
        scene.enterStep(timeline, font, sceneW);
        if (restart) {
            stepTicks = 0;
            soundsPlayed = 0L;
        }
        TutorialChapter.Step s = ch.steps().get(step);
        caption = font.split(Component.translatable(s.textKey()), mainW - 2 * (AATheme.PAD + 3));
        chapterTitle = AATheme.fit(font, I18n.get(ch.titleKey()), mainW / 2);
        stepLabel = I18n.get(StudioKeys.SCREEN + "tutorial.step", step + 1, ch.steps().size());
        stepLabelWidth = font.width(stepLabel);
        boolean lastStep = step == ch.steps().size() - 1;
        if (lastStep) {
            // Reaching the last step counts as watched: the list shows the check from now on.
            progress.markDone(ch.id());
        }

        progressLabel = AATheme.fit(font, I18n.get(StudioKeys.SCREEN + "tutorial.progress", doneCount(),
                chapters.size()), listW - 2 * AATheme.PAD);
        if (back != null && next != null) {
            back.active = step > 0 || chapter > 0;
            boolean lastChapter = chapter == chapters.size() - 1;
            next.setMessage(!lastStep ? tr("tutorial.next") : lastChapter ? tr("close") : tr("tutorial.next_chapter"));
            next.setIcon(lastStep && lastChapter ? AAIcon.CHECK : AAIcon.CHEVRON_RIGHT);
        }
        int n = ch.steps().size();
        int dotsW = (n - 1) * (DOT + DOT_GAP) + DOT_WIDE;
        dotsX = mainX + (mainW - dotsW) / 2;
        dotsY = barY + barH - AATheme.PAD - AATheme.CTRL_H + (AATheme.CTRL_H - DOT) / 2;
        if (list != null) {
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).chapter == chapter) {
                    list.setSelected(i);
                }
            }
        }
    }

    private int doneCount() {
        int done = 0;
        for (int i = 0; i < chapters.size(); i++) {
            if (progress.isDone(chapters.get(i).id())) {
                done++;
            }
        }
        return done;
    }

    // ---- navigation -------------------------------------------------------------------------------------------------

    /** Chapters that loaded, in reading order. */
    public int chapterCount() {
        return chapters.size();
    }

    public String chapterId() {
        return chapter < 0 ? "" : chapters.get(chapter).id();
    }

    public int stepIndex() {
        return step;
    }

    public int stepCount() {
        return chapter < 0 ? 0 : chapters.get(chapter).steps().size();
    }

    /** Length of the current step's animation in ticks. */
    public int stepDuration() {
        return chapter < 0 ? 0 : timeline.stepDuration();
    }

    /** Problems found while loading files or resolving ids; empty when the tutorial is healthy. */

    public List<String> problems() {
        List<String> all = new ArrayList<>(loadErrors);
        all.addAll(scene.problems());
        return all;
    }

    public void showChapter(int index) {
        if (index < 0 || index >= chapters.size()) {
            return;
        }
        chapter = index;
        step = 0;
        yawOffset = 0f;
        pitchOffset = 0f;
        zoomFactor = 1f;
        scene.setChapter(chapters.get(chapter));
        enterStep(true);
    }

    public void showStep(int index) {
        if (chapter >= 0 && index >= 0 && index < stepCount()) {
            step = index;
            enterStep(true);
        }
    }

    public void nextStep() {
        if (chapter < 0) {
            return;
        }
        if (step < stepCount() - 1) {
            showStep(step + 1);
        } else if (chapter < chapters.size() - 1) {
            showChapter(chapter + 1);
        } else {
            onClose();
        }
    }

    public void previousStep() {
        if (chapter < 0) {
            return;
        }
        if (step > 0) {
            showStep(step - 1);
        } else if (chapter > 0) {
            showChapter(chapter - 1);
            showStep(stepCount() - 1);
        }
    }

    public void replay() {
        if (chapter >= 0) {
            enterStep(true);
        }
    }

    private void onRowSelected(int index) {
        if (index < 0 || index >= entries.size()) {
            return;
        }
        Entry e = entries.get(index);
        if (e.heading) {
            // Headings are not chapters: put the selection back where it was.
            enterStep(false);
        } else if (e.chapter != chapter) {
            showChapter(e.chapter);
        }
    }

    // ---- clock ------------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (chapter < 0) {
            return;
        }
        stepTicks++;
        if (!progress.sounds()) {
            return;
        }
        for (int i = 0; i < timeline.visualCount() && i < 64; i++) {
            TutorialAction a = timeline.visual(i);
            if (a.type != TutorialAction.Type.SOUND || a.target == null || (soundsPlayed & (1L << i)) != 0) {
                continue;
            }
            float age = timeline.visualAge(i, stepTicks);
            if (age >= 0f && age < 100f) {
                soundsPlayed |= 1L << i;
                SoundEvent event = ForgeRegistries.SOUND_EVENTS.getValue(CoreCodec.parseId(a.target));
                if (event != null) {
                    minecraft.getSoundManager().play(SimpleSoundInstance.forUI(event, 1f, SOUND_VOLUME));
                }
            }
        }
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    @Override
    protected void renderChrome(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font f = font;
        // Header bar, the same as the Studio's.
        AATheme.rect(g, 0, 0, width, headerH - 1, AATheme.RAISED);
        AATheme.rect(g, 0, 0, width, 1, AATheme.HILITE);
        AATheme.rect(g, 0, headerH - 1, width, headerH, AATheme.BORDER_DARK);
        int ty = (headerH - 8) / 2;
        AAIcon.NOTE.draw(g, 7, ty, AATheme.ACCENT);
        AATheme.text(g, f, brand, 20, ty, AATheme.TEXT);
        AATheme.text(g, f, word, 20 + brandWidth + 5, ty, AATheme.TEXT_MUTED);

        // Chapter list.
        AATheme.panel(g, listX, listY, listW, listH);
        AATheme.panelHeader(g, listX, listY, listW, AATheme.TAB_H + 1);
        AATheme.text(g, f, chaptersLabel, listX + AATheme.PAD + 2, listY + 5, AATheme.TEXT_DIM);
        AATheme.separatorH(g, listX + 1, listX + listW - 1, listY + listH - 15);
        AATheme.text(g, f, progressLabel, listX + AATheme.PAD + 2, listY + listH - 11, AATheme.TEXT_MUTED);

        // Scene.
        AATheme.panel(g, mainX, viewY, mainW, viewH);
        AATheme.panelHeader(g, mainX, viewY, mainW, AATheme.TAB_H + 1);
        AATheme.gradientV(g, sceneX, sceneY, sceneX + sceneW, sceneY + sceneH, 0xFF151923, 0xFF0B0D12);
        // Caption bar.
        AATheme.panel(g, mainX, barY, mainW, barH);

        if (chapter < 0) {
            AATheme.text(g, f, emptyText, mainX + (mainW - f.width(emptyText)) / 2, viewY + viewH / 2,
                    AATheme.TEXT_MUTED);
            return;
        }
        AATheme.text(g, f, chapterTitle, mainX + AATheme.PAD + 2, viewY + 5, AATheme.TEXT);
        AATheme.text(g, f, stepLabel, mainX + mainW - AATheme.PAD - 2 - stepLabelWidth, viewY + 5, AATheme.TEXT_MUTED);

        float time = stepTicks + partialTick;
        scene.render(g, f, timeline, time, partialTick, sceneX, sceneY, sceneW, sceneH, yawOffset, pitchOffset,
                zoomFactor);
        if (sceneW > 360 && time < 100f) {
            AATheme.text(g, f, hint, sceneX + sceneW - hintWidth - 5, sceneY + sceneH - 12, AATheme.TEXT_DISABLED);
        }
        // How far through the step's animation we are: a hairline along the bottom of the scene.
        float played = Math.min(1f, time / Math.max(1, timeline.stepDuration()));
        AATheme.rect(g, sceneX, sceneY + sceneH - 1, sceneX + (int) (sceneW * played), sceneY + sceneH,
                played < 1f ? AATheme.ACCENT : AATheme.ACCENT_DIM);

        int cx = mainX + AATheme.PAD + 3, cy = barY + AATheme.PAD + 2;
        for (int i = 0; i < caption.size() && i < textLines; i++) {
            AATheme.text(g, f, caption.get(i), cx, cy + i * 10, AATheme.TEXT);
        }

        // Step dots: the current one is a wide accent pill, earlier ones are dim accent, later ones grey.
        int x = dotsX;
        int n = stepCount();
        for (int i = 0; i < n; i++) {
            int w = i == step ? DOT_WIDE : DOT;
            boolean hovered = mouseX >= x - 2 && mouseX < x + w + 2 && mouseY >= dotsY - 4 && mouseY < dotsY + DOT + 4;
            int colour = i == step ? AATheme.ACCENT : i < step ? AATheme.ACCENT_DIM : AATheme.BORDER_STRONG;
            AATheme.rect(g, x, dotsY, x + w, dotsY + DOT, hovered && i != step ? AATheme.ACCENT_PRESSED : colour);
            x += w + DOT_GAP;
        }
    }

    private void renderRow(GuiGraphics g, Font f, Entry e, int index, int x, int y, int w, int h, boolean hovered,
                           boolean selected, int mouseX, int mouseY) {
        if (e.heading) {
            AATheme.text(g, f, e.fitted, x + 4, y + 7, AATheme.TEXT_MUTED);
            AATheme.rect(g, x + 4, y + h - 1, x + w - 2, y + h, AATheme.BORDER);
            return;
        }
        g.renderItem(e.icon, x + 2, y + 1);
        AATheme.text(g, f, e.fitted, x + 21, y + 5, selected ? AATheme.TEXT : AATheme.TEXT_DIM);
        if (progress.isDone(chapters.get(e.chapter).id())) {
            AAIcon.CHECK.draw(g, x + w - 11, y + 5, AATheme.OK);
        }
    }

    // ---- input ------------------------------------------------------------------------------------------------------

    private boolean overScene(double mouseX, double mouseY) {
        return mouseX >= sceneX && mouseX < sceneX + sceneW && mouseY >= sceneY && mouseY < sceneY + sceneH;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (chapter >= 0 && button == 0) {
            if (mouseY >= dotsY - 4 && mouseY < dotsY + DOT + 4) {
                int x = dotsX;
                for (int i = 0; i < stepCount(); i++) {
                    int w = i == step ? DOT_WIDE : DOT;
                    if (mouseX >= x - 2 && mouseX < x + w + 2) {
                        showStep(i);
                        return true;
                    }
                    x += w + DOT_GAP;
                }
            }
            if (overScene(mouseX, mouseY)) {
                turning = true;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (turning) {
            yawOffset += (float) dragX * 0.6f;
            pitchOffset = CoreCodec.clamp(pitchOffset + (float) dragY * 0.4f, -40f, 50f);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (turning) {
            turning = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (chapter >= 0 && overScene(mouseX, mouseY)) {
            zoomFactor = CoreCodec.clamp(zoomFactor * (delta > 0 ? 1.1f : 1f / 1.1f), 0.6f, 2.2f);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_SPACE -> {
                nextStep();
                return true;
            }
            case GLFW.GLFW_KEY_LEFT -> {
                previousStep();
                return true;
            }
            case GLFW.GLFW_KEY_R -> {
                replay();
                return true;
            }
            case GLFW.GLFW_KEY_UP -> {
                showChapter(chapter - 1);
                return true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                showChapter(chapter + 1);
                return true;
            }
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
    }
}
