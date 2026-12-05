package net.acousticarchitect.client.tutorial;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.acousticarchitect.client.screen.AcousticStudioScreen;
import net.acousticarchitect.client.screen.StudioKeys;
import net.acousticarchitect.client.ui.AAButton;
import net.acousticarchitect.client.ui.AAIcon;
import net.acousticarchitect.client.ui.AAScreen;
import net.acousticarchitect.client.ui.AAScrollList;
import net.acousticarchitect.client.ui.ScrollMath;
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
import net.minecraft.client.gui.screens.Screen;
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
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * The tutorial: chapters on the left, an animated 3D scene in the middle, the step's caption and Back / Replay /
 * Next below it. Opened by {@code /acousticarchitect tutorial}, the Studio's Tutorial button or the key mapping.
 *
 * <p>Keys: Right or Space next step, Left previous step, R replay, Up/Down previous/next chapter, Esc close. Drag
 * the scene to turn it, scroll over it to zoom, scroll over a caption that is longer than its lines to read on.
 *
 * <p>Opened from another screen (the Studio), closing goes back to that screen, and the header says so with a
 * "Back to Studio" button. On a small screen the layout is compact: the chapter list becomes a drawer under the
 * header's Chapters button ({@link TutorialLayout}).
 *
 * <p>All text, wrapping and scene lookups are prepared when the step or the layout changes
 * ({@link #enterStep}); a frame only draws from those caches. The clock is the screen's own tick, so nothing runs
 * once it is closed.
 */
public final class TutorialScreen extends AAScreen {
    private static final int ROW_H = 18;
    private static final int DOT = TutorialLayout.DOT, DOT_GAP = TutorialLayout.DOT_GAP,
            DOT_WIDE = TutorialLayout.DOT_WIDE;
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
    /** The screen the tutorial was opened from and goes back to; null when it was opened in the game. */
    @Nullable
    private final Screen parent;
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
    private final TutorialLayout layout = new TutorialLayout();
    private final TutorialLayout.Sizes sizes = new TutorialLayout.Sizes();
    /** The compact layout's chapter drawer. */
    private boolean drawerOpen;
    /**
     * A change to the drawer asked for from inside a widget's own click (the Chapters button, a row of the list):
     * 1 open, 0 close, -1 none. It happens on the next tick, because it rebuilds the widgets.
     */
    private int drawerRequest = -1;
    /** First caption line shown, when the caption has more lines than the bar. */
    private int captionScroll;

    // Texts, rebuilt in enterStep().
    private List<FormattedCharSequence> caption = List.of();
    private String chapterTitle = "", stepLabel = "", progressLabel = "", brand = "", word = "", hint = "";
    private String emptyText = "", chaptersLabel = "";
    private Component leaveLabel = Component.empty();
    private int stepLabelWidth, brandWidth, hintWidth;

    @Nullable
    private AAScrollList<Entry> list;
    @Nullable
    private AAButton back, next;

    public TutorialScreen(@Nullable String startChapter) {
        this(startChapter, null);
    }

    /** @param parent the screen to go back to when the tutorial closes, or null to close to the game */
    public TutorialScreen(@Nullable String startChapter, @Nullable Screen parent) {
        super(tr("tutorial.title"));
        this.startChapter = startChapter;
        this.parent = parent;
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
        MutableComponent soundsLabel = tr("tutorial.sounds");
        MutableComponent chaptersText = tr("tutorial.chapters");
        MutableComponent backLabel = tr("tutorial.back");
        // The last step's button leaves the tutorial: it says where that goes.
        boolean toStudio = parent instanceof AcousticStudioScreen;
        MutableComponent returnLabel = tr("tutorial.back_to_studio");
        leaveLabel = toStudio ? returnLabel : tr("close");

        brand = I18n.get(StudioKeys.SCREEN + "brand");
        brandWidth = f.width(brand);
        word = I18n.get(StudioKeys.SCREEN + "tutorial.title");
        hint = I18n.get(StudioKeys.SCREEN + "tutorial.drag_hint");
        hintWidth = f.width(hint);
        emptyText = I18n.get(StudioKeys.SCREEN + "tutorial.empty");
        chaptersLabel = I18n.get(StudioKeys.SCREEN + "tutorial.chapters");

        sizes.brand = brandWidth;
        sizes.word = f.width(word);
        sizes.sounds = f.width(soundsLabel) + 34;
        sizes.returnTo = toStudio ? AAButton.widthFor(f, returnLabel, true) : 0;
        sizes.chapters = AAButton.widthFor(f, chaptersText, true);
        sizes.back = AAButton.widthFor(f, backLabel, true);
        sizes.next = Math.max(AAButton.widthFor(f, tr("tutorial.next"), true),
                Math.max(AAButton.widthFor(f, tr("tutorial.next_chapter"), true),
                        AAButton.widthFor(f, leaveLabel, true)));
        TutorialLayout l = layout;
        l.compute(width, height, sizes);
        if (!l.compact) {
            drawerOpen = false;
        }
        drawerRequest = -1;

        int cy = l.controlY;
        addRenderableWidget(AAButton.icon(l.closeX, cy, AAIcon.CLOSE, toStudio ? returnLabel : tr("close"),
                this::onClose));
        addRenderableWidget(AAToggle.toggle(l.soundsX, cy, l.soundsW, soundsLabel, progress.sounds(),
                progress::setSounds).tooltip(tip("tutorial.sounds")));
        if (l.returnW > 0) {
            AAButton leave = AAButton.secondary(l.returnX, cy, l.returnW, returnLabel, AAIcon.CHEVRON_LEFT,
                    this::onClose).iconOnly(l.returnIconOnly);
            addRenderableWidget(l.returnIconOnly ? leave.tooltip(returnLabel) : leave);
        }
        if (l.chaptersW > 0) {
            addRenderableWidget(AAButton.secondary(l.chaptersX, cy, l.chaptersW, chaptersText,
                    drawerOpen ? AAIcon.CHEVRON_DOWN : AAIcon.CHEVRON_RIGHT, this::toggleDrawer)
                    .setLatched(drawerOpen));
        }

        list = null;
        if (!l.compact || drawerOpen) {
            int listTop = l.listY + AATheme.TAB_H + 1;
            int rowWidth = l.listW - 2 - AATheme.SCROLLBAR_W - 3;
            for (Entry e : entries) {
                e.fitted = AATheme.fit(f, e.title, e.heading ? rowWidth - 6 : rowWidth - 20 - 12);
            }
            AAScrollList<Entry> rows = new AAScrollList<>(l.listX + 1, listTop, l.listW - 2,
                    l.listH - AATheme.TAB_H - 2 - 14, tr("tutorial.chapters"), ROW_H, this::renderRow);
            rows.setItems(entries);
            rows.onSelect(this::onRowSelected);
            list = addRenderableWidget(rows);
        }

        back = addRenderableWidget(AAButton.secondary(l.backX, l.navY, l.backW, backLabel, AAIcon.CHEVRON_LEFT,
                this::previousStep));
        addRenderableWidget(AAButton.icon(l.replayX, l.navY, AAIcon.LOOP, tip("tutorial.replay"), this::replay));
        next = addRenderableWidget(AAButton.primary(l.nextX, l.navY, l.nextW, tr("tutorial.next"),
                AAIcon.CHEVRON_RIGHT, this::nextStep));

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
        TutorialLayout l = layout;
        timeline.enter(ch, step);
        scene.enterStep(timeline, font, l.sceneW);
        if (restart) {
            stepTicks = 0;
            soundsPlayed = 0L;
            captionScroll = 0;
        }
        TutorialChapter.Step s = ch.steps().get(step);
        caption = font.split(Component.translatable(s.textKey()), l.mainW - 2 * (AATheme.PAD + 3));
        captionScroll = TutorialLayout.clampCaptionScroll(captionScroll, caption.size(), l.textLines);
        chapterTitle = AATheme.fit(font, I18n.get(ch.titleKey()), l.mainW / 2);
        stepLabel = I18n.get(StudioKeys.SCREEN + "tutorial.step", step + 1, ch.steps().size());
        stepLabelWidth = font.width(stepLabel);
        boolean lastStep = step == ch.steps().size() - 1;
        if (lastStep) {
            // Reaching the last step counts as watched: the list shows the check from now on.
            progress.markDone(ch.id());
        }

        progressLabel = AATheme.fit(font, I18n.get(StudioKeys.SCREEN + "tutorial.progress", doneCount(),
                chapters.size()), l.listW - 2 * AATheme.PAD);
        if (back != null && next != null) {
            back.active = step > 0 || chapter > 0;
            boolean lastChapter = chapter == chapters.size() - 1;
            next.setMessage(!lastStep ? tr("tutorial.next") : lastChapter ? leaveLabel : tr("tutorial.next_chapter"));
            next.setIcon(lastStep && lastChapter ? AAIcon.CHECK : AAIcon.CHEVRON_RIGHT);
        }
        l.placeDots(ch.steps().size());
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

    /** The screen closing goes back to, or null when the tutorial closes to the game. */
    @Nullable
    public Screen parentScreen() {
        return parent;
    }

    /** The current layout (read by the dev end-to-end run). */
    public TutorialLayout layout() {
        return layout;
    }

    /** True while the compact layout's chapter drawer is open. */
    public boolean drawerOpen() {
        return layout.compact && drawerOpen;
    }

    /** Lines of the current caption once wrapped; the bar shows {@code layout().textLines} of them at a time. */
    public int captionLines() {
        return caption.size();
    }

    /**
     * The largest limb swing amount among the entities of the last frame: above 0 only while one of them walks.
     * For the dev end-to-end run.
     */
    public float limbSpeedNow() {
        float most = 0f;
        for (int i = 0; i < timeline.visualCount(); i++) {
            if (timeline.visual(i).type == TutorialAction.Type.ENTITY) {
                most = Math.max(most, scene.limbSpeed(i));
            }
        }
        return most;
    }

    /** The sum of the limb swing phases of the last frame's entities: it grows while any of them walks. */
    public float limbPositionNow() {
        float sum = 0f;
        for (int i = 0; i < timeline.visualCount(); i++) {
            if (timeline.visual(i).type == TutorialAction.Type.ENTITY) {
                sum += scene.limbPosition(i);
            }
        }
        return sum;
    }

    /**
     * The signal strength of the redstone dust last drawn at a scene position, or -1 when what was drawn there is
     * not dust. For the dev end-to-end run.
     */
    public int drawnDustPower(int x, int y, int z) {
        BlockState state = scene.drawnState(timeline, x, y, z);
        return state != null && state.getBlock() instanceof RedStoneWireBlock ? state.getValue(RedStoneWireBlock.POWER)
                : -1;
    }

    /** Closing goes back to the screen the tutorial was opened from (the Studio keeps its state), if there is one. */
    @Override
    public void onClose() {
        if (parent != null && minecraft != null) {
            minecraft.setScreen(parent);
        } else {
            super.onClose();
        }
    }

    private void toggleDrawer() {
        drawerRequest = drawerOpen ? 0 : 1;
    }

    private void setDrawer(boolean open) {
        if (drawerOpen != open) {
            drawerOpen = open;
            rebuildWidgets();
        }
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
        } else {
            if (e.chapter != chapter) {
                showChapter(e.chapter);
            }
            if (layout.compact && drawerOpen) {
                drawerRequest = 0; // the drawer has done its job
            }
        }
    }

    // ---- clock ------------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (drawerRequest >= 0) {
            boolean open = drawerRequest == 1;
            drawerRequest = -1;
            setDrawer(open);
        }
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
        TutorialLayout l = layout;
        int headerH = l.headerH, mainX = l.mainX, mainW = l.mainW, viewY = l.viewY, viewH = l.viewH;
        int sceneX = l.sceneX, sceneY = l.sceneY, sceneW = l.sceneW, sceneH = l.sceneH;
        // Header bar, the same as the Studio's.
        AATheme.rect(g, 0, 0, width, headerH - 1, AATheme.RAISED);
        AATheme.rect(g, 0, 0, width, 1, AATheme.HILITE);
        AATheme.rect(g, 0, headerH - 1, width, headerH, AATheme.BORDER_DARK);
        int ty = (headerH - 8) / 2;
        AAIcon.NOTE.draw(g, 7, ty, AATheme.ACCENT);
        if (l.brandVisible) {
            AATheme.text(g, f, brand, 20, ty, AATheme.TEXT);
        }
        if (l.wordVisible) {
            AATheme.text(g, f, word, 20 + brandWidth + 5, ty, AATheme.TEXT_MUTED);
        }

        if (!l.compact) {
            renderListPanel(g, f);
        }

        // Scene.
        AATheme.panel(g, mainX, viewY, mainW, viewH);
        AATheme.panelHeader(g, mainX, viewY, mainW, AATheme.TAB_H + 1);
        AATheme.gradientV(g, sceneX, sceneY, sceneX + sceneW, sceneY + sceneH, 0xFF151923, 0xFF0B0D12);
        // Caption bar.
        AATheme.panel(g, mainX, l.barY, mainW, l.barH);

        if (chapter < 0) {
            AATheme.text(g, f, emptyText, mainX + (mainW - f.width(emptyText)) / 2, viewY + viewH / 2,
                    AATheme.TEXT_MUTED);
            if (l.compact && drawerOpen) {
                renderDrawer(g, f);
            }
            return;
        }
        AATheme.text(g, f, chapterTitle, mainX + AATheme.PAD + 2, viewY + 5, AATheme.TEXT);
        AATheme.text(g, f, stepLabel, mainX + mainW - AATheme.PAD - 2 - stepLabelWidth, viewY + 5, AATheme.TEXT_MUTED);

        float time = stepTicks + partialTick;
        scene.render(g, f, timeline, time, partialTick, sceneX, sceneY, sceneW, sceneH, yawOffset, pitchOffset,
                zoomFactor);
        if (sceneW > 360 && time < 100f && !(l.compact && drawerOpen)) {
            AATheme.text(g, f, hint, sceneX + sceneW - hintWidth - 5, sceneY + sceneH - 12, AATheme.TEXT_DISABLED);
        }
        // How far through the step's animation we are: a hairline along the bottom of the scene.
        float played = Math.min(1f, time / Math.max(1, timeline.stepDuration()));
        AATheme.rect(g, sceneX, sceneY + sceneH - 1, sceneX + (int) (sceneW * played), sceneY + sceneH,
                played < 1f ? AATheme.ACCENT : AATheme.ACCENT_DIM);

        int cx = mainX + AATheme.PAD + 3, cy = l.barY + AATheme.PAD + 2;
        int lines = caption.size(), shown = l.textLines;
        for (int i = 0; i < shown && captionScroll + i < lines; i++) {
            AATheme.text(g, f, caption.get(captionScroll + i), cx, cy + i * TutorialLayout.LINE_H, AATheme.TEXT);
        }
        if (lines > shown) {
            // More caption than lines (a long translation, a small window): a thin bar shows there is more to scroll.
            int track = shown * TutorialLayout.LINE_H - 2, bx = mainX + mainW - 5;
            int thumb = ScrollMath.thumbLength(lines, shown, track, 6);
            int offset = ScrollMath.thumbOffset(captionScroll, lines, shown, track, thumb);
            AATheme.rect(g, bx, cy, bx + 2, cy + track, AATheme.WELL);
            AATheme.rect(g, bx, cy + offset, bx + 2, cy + offset + thumb, AATheme.BORDER_STRONG);
        }

        // Step dots: the current one is a wide accent pill, earlier ones are dim accent, later ones grey.
        if (l.dotsVisible) {
            int x = l.dotsX, dotsY = l.dotsY;
            int n = stepCount();
            for (int i = 0; i < n; i++) {
                int w = i == step ? DOT_WIDE : DOT;
                boolean hovered = mouseX >= x - 2 && mouseX < x + w + 2 && mouseY >= dotsY - 4
                        && mouseY < dotsY + DOT + 4;
                int colour = i == step ? AATheme.ACCENT : i < step ? AATheme.ACCENT_DIM : AATheme.BORDER_STRONG;
                AATheme.rect(g, x, dotsY, x + w, dotsY + DOT, hovered && i != step ? AATheme.ACCENT_PRESSED : colour);
                x += w + DOT_GAP;
            }
        }
        if (l.compact && drawerOpen) {
            renderDrawer(g, f);
        }
    }

    /** The chapter list's panel: its heading and the "n of m watched" line. The rows are the list widget's. */
    private void renderListPanel(GuiGraphics g, Font f) {
        TutorialLayout l = layout;
        AATheme.panel(g, l.listX, l.listY, l.listW, l.listH);
        AATheme.panelHeader(g, l.listX, l.listY, l.listW, AATheme.TAB_H + 1);
        AATheme.text(g, f, chaptersLabel, l.listX + AATheme.PAD + 2, l.listY + 5, AATheme.TEXT_DIM);
        AATheme.separatorH(g, l.listX + 1, l.listX + l.listW - 1, l.listY + l.listH - 15);
        AATheme.text(g, f, progressLabel, l.listX + AATheme.PAD + 2, l.listY + l.listH - 11, AATheme.TEXT_MUTED);
    }

    /** The compact layout's chapter drawer, laid over the left of the scene with a shadow along its open edge. */
    private void renderDrawer(GuiGraphics g, Font f) {
        TutorialLayout l = layout;
        AATheme.rect(g, l.listX + l.listW, l.listY, l.listX + l.listW + 3, l.listY + l.listH, 0x40000000);
        renderListPanel(g, f);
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
        TutorialLayout l = layout;
        return mouseX >= l.sceneX && mouseX < l.sceneX + l.sceneW && mouseY >= l.sceneY
                && mouseY < l.sceneY + l.sceneH && !overDrawer(mouseX, mouseY);
    }

    private boolean overDrawer(double mouseX, double mouseY) {
        return layout.compact && drawerOpen && layout.overList(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (layout.compact && drawerOpen && popup() == null && !layout.overList(mouseX, mouseY)
                && !layout.overChaptersButton(mouseX, mouseY)) {
            // A click anywhere else puts the drawer away, and does nothing more.
            setDrawer(false);
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (chapter >= 0 && button == 0) {
            int dotsY = layout.dotsY;
            if (layout.dotsVisible && mouseY >= dotsY - 4 && mouseY < dotsY + DOT + 4) {
                int x = layout.dotsX;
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
        if (chapter >= 0 && popup() == null && overScene(mouseX, mouseY)) {
            zoomFactor = CoreCodec.clamp(zoomFactor * (delta > 0 ? 1.1f : 1f / 1.1f), 0.6f, 2.2f);
            return true;
        }
        if (chapter >= 0 && popup() == null && caption.size() > layout.textLines
                && layout.overCaption(mouseX, mouseY)) {
            captionScroll = TutorialLayout.clampCaptionScroll(captionScroll + (delta > 0 ? -1 : 1), caption.size(),
                    layout.textLines);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && popup() == null && layout.compact && drawerOpen) {
            setDrawer(false);
            return true;
        }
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
