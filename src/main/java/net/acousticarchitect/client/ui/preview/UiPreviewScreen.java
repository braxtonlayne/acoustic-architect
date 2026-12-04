package net.acousticarchitect.client.ui.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.acousticarchitect.client.ui.AAButton;
import net.acousticarchitect.client.ui.AADropdown;
import net.acousticarchitect.client.ui.AAIcon;
import net.acousticarchitect.client.ui.AALabel;
import net.acousticarchitect.client.ui.AANumberField;
import net.acousticarchitect.client.ui.AAScreen;
import net.acousticarchitect.client.ui.AAScrollList;
import net.acousticarchitect.client.ui.AAScrollPane;
import net.acousticarchitect.client.ui.AASlider;
import net.acousticarchitect.client.ui.AATabBar;
import net.acousticarchitect.client.ui.AATextField;
import net.acousticarchitect.client.ui.AATheme;
import net.acousticarchitect.client.ui.AAToast;
import net.acousticarchitect.client.ui.AAToggle;
import net.acousticarchitect.client.ui.AATooltip;
import net.acousticarchitect.client.ui.StudioLayout;
import net.acousticarchitect.client.ui.TransportBar;
import net.acousticarchitect.client.ui.WaveformView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Dev-only: the whole Studio composition built from the widget kit, with made-up data, so the design can be judged
 * (and screenshotted) before the real screen exists. Every control works; nothing it changes leaves this screen.
 * Reachable only when the game runs with {@code -Dacoustic_architect.uiPreview=true} (see {@link UiPreviewHooks}).
 */
public final class UiPreviewScreen extends AAScreen {
    // ---- made-up data -----------------------------------------------------------------------------------------

    private enum Category { ALL, MUSIC, RECORDS, BLOCKS, HOSTILE, AMBIENT, PLAYERS, WEATHER }

    private enum Channel { MUSIC, AMBIENT, SFX }

    private enum Shape { BOX, SPHERE, CYLINDER, FLOOD_ROOM }

    private enum ZoneTrigger { ON_ENTER, ON_EXIT, WHILE_INSIDE }

    private enum PlaybackMode { LOOP, ONE_SHOT, ONCE_PER_SESSION, SHUFFLE_PLAYLIST }

    private enum SpatialMode { UI_2D, POSITIONAL_3D }

    private enum TimeOfDay { ANY, DAY, NIGHT, DAWN_DUSK }

    private enum Weather { ANY, CLEAR, RAIN, THUNDER }

    private enum BindingTrigger {
        BLOCK_OPEN, BLOCK_CLOSE, BLOCK_INTERACT, BLOCK_STEP, REDSTONE_RISING, REDSTONE_FALLING, REDSTONE_ANALOG,
        ENTITY_AGGRO, ENTITY_HURT, ENTITY_DEATH, ENTITY_PROXIMITY
    }

    private enum AnalogMapping { NONE, PITCH, VOLUME }

    private static final class SoundEntry {
        final String name, meta;
        final Category category;
        String shown = "", shownMeta = "";
        int metaWidth;

        SoundEntry(String name, Category category, String meta) {
            this.name = name;
            this.category = category;
            this.meta = meta;
        }
    }

    private static final class Playing {
        final String zone, owner, detail;
        final int color;
        boolean zoneMuted, creatorMuted;
        String shownZone = "", shownDetail = "";

        Playing(String zone, String owner, int meters, int color) {
            this.zone = zone;
            this.owner = owner;
            this.detail = owner + "  " + meters + " m";
            this.color = color;
        }
    }

    private static final List<SoundEntry> VANILLA = List.of(
            new SoundEntry("music.dragon", Category.MUSIC, "8:02"),
            new SoundEntry("music.end", Category.MUSIC, "15:04"),
            new SoundEntry("music.nether.basalt_deltas", Category.MUSIC, "5:14"),
            new SoundEntry("music.overworld.deep_dark", Category.MUSIC, "5:06"),
            new SoundEntry("music.overworld.lush_caves", Category.MUSIC, "4:12"),
            new SoundEntry("music_disc.otherside", Category.RECORDS, "3:15"),
            new SoundEntry("music_disc.pigstep", Category.RECORDS, "2:28"),
            new SoundEntry("music_disc.relic", Category.RECORDS, "3:38"),
            new SoundEntry("music_disc.stal", Category.RECORDS, "2:30"),
            new SoundEntry("block.amethyst_block.chime", Category.BLOCKS, "0:02"),
            new SoundEntry("block.bell.resonate", Category.BLOCKS, "0:07"),
            new SoundEntry("block.iron_door.open", Category.BLOCKS, "0:01"),
            new SoundEntry("block.note_block.harp", Category.BLOCKS, "0:01"),
            new SoundEntry("block.portal.ambient", Category.BLOCKS, "0:05"),
            new SoundEntry("block.respawn_anchor.charge", Category.BLOCKS, "0:02"),
            new SoundEntry("block.sculk_shrieker.shriek", Category.BLOCKS, "0:04"),
            new SoundEntry("entity.ender_dragon.growl", Category.HOSTILE, "0:04"),
            new SoundEntry("entity.elder_guardian.curse", Category.HOSTILE, "0:06"),
            new SoundEntry("entity.warden.heartbeat", Category.HOSTILE, "0:01"),
            new SoundEntry("entity.warden.sonic_boom", Category.HOSTILE, "0:03"),
            new SoundEntry("entity.wither.spawn", Category.HOSTILE, "0:07"),
            new SoundEntry("ambient.cave", Category.AMBIENT, "0:09"),
            new SoundEntry("ambient.crimson_forest.loop", Category.AMBIENT, "0:42"),
            new SoundEntry("ambient.soul_sand_valley.mood", Category.AMBIENT, "0:11"),
            new SoundEntry("ambient.underwater.loop", Category.AMBIENT, "1:07"),
            new SoundEntry("entity.player.levelup", Category.PLAYERS, "0:01"),
            new SoundEntry("ui.toast.challenge_complete", Category.PLAYERS, "0:04"),
            new SoundEntry("weather.rain.above", Category.WEATHER, "0:04"),
            new SoundEntry("entity.lightning_bolt.thunder", Category.WEATHER, "0:06"));

    private static final List<SoundEntry> LIBRARY = List.of(
            new SoundEntry("Boss Phase 2 – Intro", Category.MUSIC, "braxt  1:32  ogg"),
            new SoundEntry("Boss Phase 2 – Loop", Category.MUSIC, "braxt  2:08  ogg"),
            new SoundEntry("Boss Defeated Sting", Category.MUSIC, "braxt  0:11  wav"),
            new SoundEntry("Throne Room Ambience", Category.AMBIENT, "Mossling  3:40  ogg"),
            new SoundEntry("Crypt Drip Loop", Category.AMBIENT, "Mossling  0:48  ogg"),
            new SoundEntry("Vault Door Slam", Category.BLOCKS, "braxt  0:03  wav"),
            new SoundEntry("Lever Clunk (heavy)", Category.BLOCKS, "Quillfeather  0:01  wav"),
            new SoundEntry("Market Square Chatter", Category.AMBIENT, "Quillfeather  1:15  ogg"));

    private final List<Playing> nowPlaying = new ArrayList<>(List.of(
            new Playing("Throne Room", "braxt", 6, AATheme.ZONE_MUSIC),
            new Playing("Crypt Drips", "Mossling", 19, AATheme.ZONE_AMBIENT),
            new Playing("Vault Door (night only)", "braxt", 23, AATheme.ZONE_CONDITIONAL),
            new Playing("Library Hush", "Quillfeather", 41, AATheme.ZONE_SILENCE)));

    // ---- state that survives a resize ---------------------------------------------------------------------------

    private final SyntheticWaveformModel model = new SyntheticWaveformModel();
    private final StudioLayout layout = new StudioLayout();
    private final List<SoundEntry> filtered = new ArrayList<>();
    @Nullable
    private Boolean drawerChoice;
    private int browserTab = 1;
    private int inspectorTab;
    private String search = "";
    private Category category = Category.ALL;
    private boolean uploadsAllowed = true;
    private boolean virtualCue = true;
    private float masterVolume = 0.8f;
    private int selectedSound = 0;

    private String zoneLabel = "Throne Room";
    private Shape shape = Shape.FLOOD_ROOM;
    private Channel channel = Channel.MUSIC;
    private ZoneTrigger zoneTrigger = ZoneTrigger.WHILE_INSIDE;
    private int priority = 80;
    private PlaybackMode playbackMode = PlaybackMode.LOOP;
    private float volume = 1.0f, pitch = 1.0f, pitchJitter = 0.0f, volumeJitter = 0.05f;
    private float fadeIn = 1500f, fadeOut = 3000f;
    private int cooldown = 0;
    private SpatialMode spatialMode = SpatialMode.POSITIONAL_3D;
    private float rolloff = 48f;
    private boolean occlusion = true;
    private TimeOfDay timeOfDay = TimeOfDay.ANY;
    private Weather weather = Weather.ANY;
    private int maxSkyLight = 15, maxBlockLight = 15;
    private boolean suppressMusic = true, muteVanilla;
    private BindingTrigger blockTrigger = BindingTrigger.BLOCK_OPEN;
    private BindingTrigger entityTrigger = BindingTrigger.ENTITY_AGGRO;
    private AnalogMapping analog = AnalogMapping.NONE;
    private float proximity = 16f;

    // ---- per-layout ---------------------------------------------------------------------------------------------

    @Nullable
    private WaveformView waveform;
    @Nullable
    private AADropdown<Channel> channelDropdown;
    @Nullable
    private AAScrollPane inspectorPane;
    private String cueTitle = "", cueBadges = "", zoneSummary = "", browserFooter = "", drawerFooter = "";
    private int cueBadgesWidth, cueTitleWidth, zoneSummaryWidth;
    private int demoMouseX = Integer.MIN_VALUE, demoMouseY;
    private boolean rebuildWanted;
    private int brandWidth, dropLine1Width, dropLine2Width;
    private final AATooltip muteCreatorTip = AATooltip.of("Mute everything by this creator (only for you)");
    private final AATooltip muteZoneTip = AATooltip.of("Mute this zone (only for you)");
    private final AATooltip previewTip = AATooltip.of("Preview");

    public UiPreviewScreen() {
        super(Component.literal("Acoustic Architect Studio (UI preview)"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private boolean drawerOpen() {
        return drawerChoice != null ? drawerChoice : width >= StudioLayout.DOCK_MIN_W;
    }

    // ---- build ------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        layout.compute(width, height, drawerOpen());
        Font f = font;
        brandWidth = f.width(BRAND);
        dropLine1Width = f.width(DROP_LINE_1);
        dropLine2Width = f.width(DROP_LINE_2);

        // The drawer takes input before what it may be floating over, so its widgets join the listeners first.
        List<AbstractWidget> drawerWidgets = new ArrayList<>();
        buildDrawer(drawerWidgets);
        for (AbstractWidget w : drawerWidgets) {
            addWidget(w);
        }
        if (layout.drawerOverlay) {
            addWidget(new Blocker(layout.drawer));
        }

        // Header.
        StudioLayout.Rect mv = layout.masterVolume;
        addRenderableWidget(new AASlider(mv.x, mv.y, mv.w, Component.literal("Master"), 0f, 1f, 0.01f, masterVolume,
                AASlider.percent(), v -> masterVolume = v)
                .tooltip(Component.literal("Volume of everything Acoustic Architect plays")));
        addRenderableWidget(AAButton.icon(layout.close.x, layout.close.y, AAIcon.CLOSE, Component.literal("Close"),
                this::onClose));

        buildBrowser(f);
        buildClipper(f);
        buildInspector(f);

        if (layout.drawerOverlay) {
            addRenderableOnly((g, mx, my, pt) -> drawDrawerChrome(g));
        }
        for (AbstractWidget w : drawerWidgets) {
            addRenderableOnly(w);
        }
    }

    private void buildBrowser(Font f) {
        StudioLayout.Rect b = layout.browser;
        int x = b.x + AATheme.PAD, w = b.w - AATheme.PAD * 2;
        AATabBar tabs = new AATabBar(b.x + 1, b.y + 1, b.w - 2, Component.literal("Source"), browserTab, i -> {
            browserTab = i;
            selectedSound = -1;
            requestRebuild();
        }, Component.literal("Vanilla"), Component.literal("Library"), Component.literal("Import"));
        tabs.setTabEnabled(2, uploadsAllowed, Component.literal("Custom uploads are turned off on this server"));
        addRenderableWidget(tabs);
        int y = b.y + 1 + AATheme.TAB_H + AATheme.PAD;
        int bottom = b.bottom() - AATheme.PAD;

        if (browserTab == 2) {
            int zoneBottom = bottom - 64;
            int browseW = Math.min(w - 16, AAButton.widthFor(f, Component.literal("Browse files..."), true));
            addRenderableWidget(AAButton.secondary(b.x + (b.w - browseW) / 2, Math.min(zoneBottom - 24, y + 62),
                    browseW, Component.literal("Browse files..."), AAIcon.FOLDER,
                    () -> AAToast.info(Component.literal("File dialog"), Component.literal("Opens off the render thread"))));
            addRenderableWidget(AAToggle.checkbox(x, zoneBottom + 6, w, Component.literal("Keep whole file"),
                    virtualCue, v -> virtualCue = v).tooltip(Component.literal(
                    "On: upload the file once and keep trims as metadata. Off: bake and upload only the slice.")));
            browserFooter = "12.4 of 50 MB used";
            return;
        }

        AATextField searchBox = new AATextField(f, x, y, w, Component.literal("Search sounds"),
                Component.literal("Search"), AAIcon.SEARCH);
        searchBox.setValue(search);
        searchBox.setResponder(s -> {
            search = s;
            refilter(f, w);
        });
        addRenderableWidget(searchBox);
        y += AATheme.CTRL_H + AATheme.GAP;
        addRenderableWidget(AADropdown.ofEnum(x, y, w, Component.literal("Category"), Category.class,
                c -> Component.literal(AADropdown.prettyName(c.name())), category, c -> {
                    category = c;
                    refilter(f, w);
                }));
        y += AATheme.CTRL_H + AATheme.GAP;

        boolean library = browserTab == 1;
        AAScrollList<SoundEntry> list = new AAScrollList<>(x, y, w, bottom - 12 - y, Component.literal("Sounds"),
                library ? 24 : AATheme.ROW_H, library ? this::renderLibraryRow : this::renderSoundRow);
        list.emptyText("No sounds match");
        list.setItems(filtered);
        list.onSelect(i -> selectedSound = i);
        list.onActivate(i -> AAToast.success(Component.literal("Loaded into the clipper"),
                Component.literal(filtered.get(i).name)));
        list.onRowClick((entry, index, relX, relY, button) -> {
            if (relX < 16) {
                AAToast.info(Component.literal("Preview"), Component.literal(entry.name));
                return true;
            }
            return false;
        });
        refilter(f, w);
        list.setSelected(Math.min(selectedSound, filtered.size() - 1));
        addRenderableWidget(list);
    }

    private void refilter(Font f, int listWidth) {
        filtered.clear();
        String needle = search.toLowerCase(Locale.ROOT).trim();
        List<SoundEntry> source = browserTab == 1 ? LIBRARY : VANILLA;
        int rowH = browserTab == 1 ? 24 : AATheme.ROW_H;
        for (SoundEntry e : source) {
            if ((category == Category.ALL || e.category == category)
                    && (needle.isEmpty() || e.name.toLowerCase(Locale.ROOT).contains(needle))) {
                filtered.add(e);
            }
        }
        // Rows are narrower when the list needs its scrollbar; names are trimmed to what is left.
        int listH = layout.browser.bottom() - AATheme.PAD - 12
                - (layout.browser.y + 1 + AATheme.TAB_H + AATheme.PAD + (AATheme.CTRL_H + AATheme.GAP) * 2);
        int rowW = AAScrollList.rowWidth(listWidth, listH, filtered.size(), rowH);
        for (SoundEntry e : filtered) {
            e.shownMeta = browserTab == 1 ? AATheme.fit(f, e.meta, rowW - 20) : e.meta;
            e.metaWidth = f.width(e.shownMeta);
            e.shown = AATheme.fit(f, e.name, browserTab == 1 ? rowW - 20 : rowW - 24 - e.metaWidth);
        }
        browserFooter = filtered.size() + (browserTab == 1 ? " custom sounds" : " of " + source.size() + " sounds");
    }

    private void renderSoundRow(GuiGraphics g, Font f, SoundEntry e, int index, int x, int y, int w, int h,
                                boolean hovered, boolean selected, int mouseX, int mouseY) {
        boolean overPlay = hovered && mouseX < x + 16;
        AAIcon.PLAY.draw(g, x + 5, y + 4, overPlay ? AATheme.START : hovered || selected ? AATheme.TEXT_DIM
                : AATheme.TEXT_MUTED);
        AATheme.text(g, f, e.shown, x + 17, y + 4, selected || hovered ? AATheme.TEXT : AATheme.TEXT_DIM);
        AATheme.text(g, f, e.meta, x + w - 4 - e.metaWidth, y + 4, AATheme.TEXT_MUTED);
        if (overPlay) {
            previewTip.showNow();
        }
    }

    private void renderLibraryRow(GuiGraphics g, Font f, SoundEntry e, int index, int x, int y, int w, int h,
                                  boolean hovered, boolean selected, int mouseX, int mouseY) {
        boolean overPlay = hovered && mouseX < x + 16;
        AAIcon.PLAY.draw(g, x + 5, y + 8, overPlay ? AATheme.START : hovered || selected ? AATheme.TEXT_DIM
                : AATheme.TEXT_MUTED);
        AATheme.text(g, f, e.shown, x + 17, y + 3, selected || hovered ? AATheme.TEXT : AATheme.TEXT_DIM);
        AATheme.text(g, f, e.shownMeta, x + 17, y + 13, AATheme.TEXT_MUTED);
        if (overPlay) {
            previewTip.showNow();
        }
    }

    private void buildClipper(Font f) {
        StudioLayout.Rect p = layout.waveform;
        int x = p.x + AATheme.PAD, w = p.w - AATheme.PAD * 2;
        int headerH = AATheme.TAB_H;
        int fitW = AAButton.widthFor(f, Component.literal("Fit"), false);
        int selW = AAButton.widthFor(f, Component.literal("Selection"), false);
        int bx = p.right() - 3 - fitW;
        WaveformView view = new WaveformView(x, p.y + headerH + AATheme.PAD + 1, w,
                p.h - headerH - 1 - AATheme.PAD * 3 - TransportBar.HEIGHT, Component.literal("Waveform"), model);
        if (waveform != null) {
            // Keep the zoom across a rebuild.
            view.viewport().configure(model.totalFrames(), model.sampleRate(), Math.max(1, w - 2));
            if (!waveform.viewport().isFit()) {
                view.viewport().showRange(waveform.viewport().viewStart(), waveform.viewport().viewEnd());
            }
        }
        waveform = view;
        addRenderableWidget(new AAButton(bx - 2 - selW, p.y + 2, selW, 13, Component.literal("Selection"), null,
                AAButton.Style.GHOST, view::zoomToSelection).tooltip(Component.literal("Zoom to the selection (Z)")));
        addRenderableWidget(new AAButton(bx, p.y + 2, fitW, 13, Component.literal("Fit"), null, AAButton.Style.GHOST,
                view::fit).tooltip(Component.literal("Show the whole file (Home)")));
        addRenderableWidget(view);

        TransportBar transport = new TransportBar(new TransportBar.Actions(model::playSelection, model::testLoop,
                model::stop,
                () -> AAToast.success(Component.literal("Normalized"), Component.literal("Gain +3.2 dB, peak -1.0 dBFS")),
                () -> AAToast.success(Component.literal("Slice baked"),
                        Component.literal("Boss Phase 2 – Intro (1:12.4, 1.1 MB)"))));
        transport.layout(f, x, p.bottom() - AATheme.PAD - TransportBar.HEIGHT, w);
        transport.forEach(this::addRenderableWidget);

        int titleRoom = bx - 2 - selW - 8 - (p.x + 18);
        cueBadges = "OGG  44.1 kHz  Stereo";
        cueBadgesWidth = f.width(cueBadges);
        if (titleRoom < cueBadgesWidth + 110) {
            cueBadges = "";
            cueBadgesWidth = 0;
        }
        cueTitle = AATheme.fit(f, "Boss Phase 2 – Intro",
                titleRoom - (cueBadgesWidth > 0 ? cueBadgesWidth + 10 : 0));
        cueTitleWidth = f.width(cueTitle);
    }

    /** One cell of the inspector form: makes a control for the box it is given. */
    @FunctionalInterface
    private interface Cell {
        AbstractWidget make(int x, int y, int w);
    }

    /** Flows controls into as many equal columns as the pane has room for. */
    private static final class Form {
        final AAScrollPane pane;
        final int width, cols, colW;
        int y, col;

        Form(AAScrollPane pane, int width) {
            this.pane = pane;
            this.width = width;
            this.cols = width >= 440 ? 3 : width >= 250 ? 2 : 1;
            this.colW = (width - (cols - 1) * 8) / cols;
        }

        void section(String title) {
            newline();
            if (y > 0) {
                y += 4;
            }
            pane.add(AALabel.section(0, y, width, title));
            y += 14;
        }

        void add(Cell cell) {
            pane.add(cell.make(col * (colW + 8), y, colW));
            if (++col == cols) {
                newline();
            }
        }

        void newline() {
            if (col > 0) {
                col = 0;
                y += AATheme.CTRL_H + AATheme.GAP;
            }
        }

        int finish() {
            newline();
            return Math.max(0, y - AATheme.GAP);
        }
    }

    private <E extends Enum<E>> Cell choice(String label, Class<E> type, E value, Consumer<E> set) {
        return (x, y, w) -> AADropdown.ofEnum(x, y, w, Component.literal(label), type,
                e -> Component.literal(prettyEnum(e)), value, set);
    }

    private static String prettyEnum(Enum<?> e) {
        if (e == SpatialMode.UI_2D) {
            return "2D (UI)";
        }
        if (e == SpatialMode.POSITIONAL_3D) {
            return "3D Positional";
        }
        if (e == TimeOfDay.DAWN_DUSK) {
            return "Dawn & Dusk";
        }
        return AADropdown.prettyName(e.name());
    }

    private void buildInspector(Font f) {
        StudioLayout.Rect p = layout.inspector;
        int summaryRoom = Math.max(0, p.w - 230);
        zoneSummary = summaryRoom < 40 ? "" : AATheme.fit(f, zoneLabel, summaryRoom - 12);
        zoneSummaryWidth = f.width(zoneSummary);
        addRenderableWidget(new AATabBar(p.x + 1, p.y + 1, Math.min(p.w - 2, 214), Component.literal("Inspector"),
                inspectorTab, i -> {
                    inspectorTab = i;
                    requestRebuild();
                }, Component.literal("Zone"), Component.literal("Block Binding"), Component.literal("Entity Binding")));

        int footerY = p.bottom() - AATheme.PAD - AATheme.CTRL_H;
        int paneX = p.x + AATheme.PAD + 2, paneY = p.y + 1 + AATheme.TAB_H + AATheme.PAD;
        int paneW = p.w - AATheme.PAD * 2 - 4, paneH = footerY - AATheme.PAD - 1 - paneY;
        AAScrollPane pane = new AAScrollPane(paneX, paneY, paneW, paneH, Component.literal("Settings"));
        int needed = fillForm(new Form(pane, paneW), f);
        if (pane.wouldScroll(needed)) {
            pane.clear();
            needed = fillForm(new Form(pane, paneW - AATheme.SCROLLBAR_W - 4), f);
        }
        pane.setContentHeight(needed);
        inspectorPane = pane;
        addRenderableWidget(pane);

        String deleteLabel = inspectorTab == 0 ? "Delete Zone" : "Remove Binding";
        boolean tight = p.w < 300;
        int deleteW = tight ? 20 : AAButton.widthFor(f, Component.literal(deleteLabel), true);
        addRenderableWidget(AAButton.danger(p.x + AATheme.PAD, footerY, deleteW, Component.literal(deleteLabel),
                AAIcon.TRASH, () -> AAToast.error(Component.literal("Not deleted"),
                        Component.literal("Only the owner or an operator can delete this")))
                .iconOnly(tight).tooltip(Component.literal(deleteLabel)));
        int applyW = AAButton.widthFor(f, Component.literal("Apply"), true) + 8;
        int revertW = AAButton.widthFor(f, Component.literal("Revert"), false);
        int right = p.right() - AATheme.PAD;
        addRenderableWidget(AAButton.secondary(right - applyW - AATheme.GAP - revertW, footerY, revertW,
                Component.literal("Revert"), null, () -> AAToast.info(Component.literal("Reverted"), null)));
        addRenderableWidget(AAButton.primary(right - applyW, footerY, applyW, Component.literal("Apply"),
                AAIcon.CHECK, () -> AAToast.success(Component.literal("Zone saved"),
                        Component.literal(zoneLabel + " synced to 3 players"))));
    }

    private int fillForm(Form form, Font f) {
        if (inspectorTab == 0) {
            form.section("Zone");
            form.add((x, y, w) -> {
                AATextField field = new AATextField(f, x, y, w, Component.literal("Zone label"),
                        Component.literal("Label"), null);
                field.setValue(zoneLabel);
                field.setResponder(s -> zoneLabel = s);
                return field;
            });
            form.add(choice("Shape", Shape.class, shape, v -> shape = v));
            form.add((x, y, w) -> {
                AADropdown<Channel> d = AADropdown.ofEnum(x, y, w, Component.literal("Channel"), Channel.class,
                        e -> Component.literal(prettyEnum(e)), channel, v -> channel = v);
                channelDropdown = d;
                return d;
            });
            form.add(choice("Trigger", ZoneTrigger.class, zoneTrigger, v -> zoneTrigger = v));
            form.add((x, y, w) -> new AANumberField(x, y, w, Component.literal("Priority"), 0, 100, priority,
                    v -> priority = v));
        } else if (inspectorTab == 1) {
            form.section("Block binding");
            form.add((x, y, w) -> new AALabel(x, y, w, Component.literal("Iron Door at 128, 64, -340"),
                    AALabel.Kind.VALUE));
            form.add(choice("Trigger", BindingTrigger.class, blockTrigger, v -> blockTrigger = v));
            form.add(choice("Analog maps to", AnalogMapping.class, analog, v -> analog = v));
        } else {
            form.section("Entity binding");
            form.add((x, y, w) -> new AALabel(x, y, w, Component.literal("Warden \"The Archivist\""),
                    AALabel.Kind.VALUE));
            form.add(choice("Trigger", BindingTrigger.class, entityTrigger, v -> entityTrigger = v));
            form.add((x, y, w) -> new AASlider(x, y, w, Component.literal("Proximity"), 2f, 64f, 1f, proximity,
                    AASlider.integer(" blocks"), v -> proximity = v));
        }

        form.section("Playback");
        form.add(choice("Mode", PlaybackMode.class, playbackMode, v -> playbackMode = v));
        form.add((x, y, w) -> new AASlider(x, y, w, Component.literal("Volume"), 0f, 2f, 0.01f, volume,
                AASlider.percent(), v -> volume = v).defaultValue(1f));
        form.add((x, y, w) -> new AASlider(x, y, w, Component.literal("Pitch"), 0.5f, 2f, 0.01f, pitch,
                AASlider.decimals(2, "x"), v -> pitch = v).defaultValue(1f));
        form.add((x, y, w) -> new AASlider(x, y, w, Component.literal("Volume jitter"), 0f, 0.25f, 0.01f,
                volumeJitter, AASlider.percent(), v -> volumeJitter = v));
        form.add((x, y, w) -> new AASlider(x, y, w, Component.literal("Pitch jitter"), 0f, 0.25f, 0.01f,
                pitchJitter, AASlider.percent(), v -> pitchJitter = v));
        form.add((x, y, w) -> new AANumberField(x, y, w, Component.literal("Cooldown"), 0, 72000, cooldown, " t",
                v -> cooldown = v));
        form.add((x, y, w) -> new AASlider(x, y, w, Component.literal("Fade in"), 0f, 15000f, 50f, fadeIn,
                AASlider.integer(" ms"), v -> fadeIn = v));
        form.add((x, y, w) -> new AASlider(x, y, w, Component.literal("Fade out"), 0f, 15000f, 50f, fadeOut,
                AASlider.integer(" ms"), v -> fadeOut = v));

        form.section("Spatial");
        form.add(choice("Space", SpatialMode.class, spatialMode, v -> {
            spatialMode = v;
            requestRebuild();
        }));
        form.add((x, y, w) -> {
            AASlider s = new AASlider(x, y, w, Component.literal("Rolloff"), 4f, 128f, 1f, rolloff,
                    AASlider.integer(" blocks"), v -> rolloff = v);
            s.active = spatialMode == SpatialMode.POSITIONAL_3D;
            return s;
        });
        form.add((x, y, w) -> {
            AAToggle t = AAToggle.checkbox(x, y, w, Component.literal("Occlusion"), occlusion, v -> occlusion = v)
                    .tooltip(Component.literal("Muffle the sound when blocks are between you and its source"));
            t.active = spatialMode == SpatialMode.POSITIONAL_3D;
            return t;
        });

        form.section("Conditions");
        form.add(choice("Time", TimeOfDay.class, timeOfDay, v -> timeOfDay = v));
        form.add(choice("Weather", Weather.class, weather, v -> weather = v));
        form.add((x, y, w) -> new AANumberField(x, y, w, Component.literal("Max sky light"), 0, 15, maxSkyLight,
                v -> maxSkyLight = v));
        form.add((x, y, w) -> new AANumberField(x, y, w, Component.literal("Max block light"), 0, 15,
                maxBlockLight, v -> maxBlockLight = v));

        form.section("Vanilla audio");
        form.add((x, y, w) -> AAToggle.toggle(x, y, w, Component.literal("Suppress vanilla music"), suppressMusic,
                v -> suppressMusic = v));
        form.add((x, y, w) -> AAToggle.toggle(x, y, w, Component.literal("Mute vanilla sound"), muteVanilla,
                v -> muteVanilla = v).tooltip(Component.literal(
                "Silence vanilla sounds that come from inside this zone or from the bound block")));
        return form.finish();
    }

    private void buildDrawer(List<AbstractWidget> out) {
        StudioLayout.Rect d = layout.drawer;
        if (layout.drawerCollapsed) {
            out.add(AAButton.icon(d.x, d.y + 1, AAIcon.CHEVRON_LEFT, Component.literal("Show Now Playing"), () -> {
                drawerChoice = Boolean.TRUE;
                requestRebuild();
            }));
            return;
        }
        out.add(AAButton.icon(d.right() - 1 - AATheme.CTRL_H, d.y + 1, AAIcon.CHEVRON_RIGHT,
                Component.literal("Hide Now Playing"), () -> {
                    drawerChoice = Boolean.FALSE;
                    requestRebuild();
                }));
        int x = d.x + AATheme.PAD, w = d.w - AATheme.PAD * 2;
        int y = d.y + 1 + AATheme.TAB_H + AATheme.PAD;
        AAScrollList<Playing> list = new AAScrollList<>(x, y, w, d.bottom() - AATheme.PAD - 12 - y,
                Component.literal("Now playing custom audio"), 26, this::renderPlayingRow);
        list.emptyText("Nothing custom is playing");
        list.setItems(nowPlaying);
        list.onRowClick((row, index, relX, relY, button) -> {
            int rowW = w - 2;
            if (relX >= rowW - 14) {
                row.zoneMuted = !row.zoneMuted;
                AAToast.info(Component.literal(row.zoneMuted ? "Zone muted" : "Zone unmuted"),
                        Component.literal(row.zone));
            } else if (relX >= rowW - 28) {
                row.creatorMuted = !row.creatorMuted;
                AAToast.info(Component.literal(row.creatorMuted ? "Creator muted" : "Creator unmuted"),
                        Component.literal(row.owner));
            } else {
                return false;
            }
            updateDrawerFooter();
            return true;
        });
        Font f = font;
        for (Playing row : nowPlaying) {
            row.shownZone = AATheme.fit(f, row.zone, w - 2 - 14 - 32);
            row.shownDetail = AATheme.fit(f, row.detail, w - 2 - 14 - 32);
        }
        updateDrawerFooter();
        out.add(list);
    }

    private void updateDrawerFooter() {
        int zones = 0, creators = 0;
        for (Playing row : nowPlaying) {
            zones += row.zoneMuted ? 1 : 0;
            creators += row.creatorMuted ? 1 : 0;
        }
        drawerFooter = zones + creators == 0 ? "Nothing muted" : "Muted: " + zones + " zones, " + creators
                + " creators";
    }

    private void renderPlayingRow(GuiGraphics g, Font f, Playing row, int index, int x, int y, int w, int h,
                                  boolean hovered, boolean selected, int mouseX, int mouseY) {
        boolean muted = row.zoneMuted || row.creatorMuted;
        AATheme.chip(g, x + 5, y + 5, 6, muted ? AATheme.TEXT_DISABLED : row.color);
        boolean overZone = hovered && mouseX >= x + w - 14;
        boolean overCreator = hovered && !overZone && mouseX >= x + w - 28;
        AAIcon.PERSON.draw(g, x + w - 25, y + 9, row.creatorMuted ? AATheme.DANGER
                : overCreator ? AATheme.TEXT : AATheme.TEXT_MUTED);
        AAIcon.MUTE.draw(g, x + w - 11, y + 9, row.zoneMuted ? AATheme.DANGER
                : overZone ? AATheme.TEXT : AATheme.TEXT_MUTED);
        AATheme.text(g, f, row.shownZone, x + 16, y + 4, muted ? AATheme.TEXT_MUTED : AATheme.TEXT);
        AATheme.text(g, f, row.shownDetail, x + 16, y + 14, AATheme.TEXT_MUTED);
        if (overZone) {
            muteZoneTip.showNow();
        } else if (overCreator) {
            muteCreatorTip.showNow();
        }
    }

    /** Swallows clicks on the floating drawer's empty areas so they do not reach the panel under it. */
    private static final class Blocker extends AbstractWidget {
        Blocker(StudioLayout.Rect r) {
            super(r.x, r.y, r.w, r.h, Component.empty());
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            // Draws nothing: the drawer's chrome is painted by the screen.
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager handler) {
            // Silent.
        }

        @Override
        public net.minecraft.client.gui.ComponentPath nextFocusPath(
                net.minecraft.client.gui.navigation.FocusNavigationEvent event) {
            return null;
        }

        @Override
        protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
            // Nothing to narrate.
        }
    }

    // ---- paint ------------------------------------------------------------------------------------------------

    /** Rebuilds the widgets at the start of the next frame, never in the middle of dispatching a click. */
    private void requestRebuild() {
        rebuildWanted = true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (rebuildWanted) {
            rebuildWanted = false;
            rebuildWidgets();
        }
        model.update();
        if (demoMouseX != Integer.MIN_VALUE) {
            super.render(g, demoMouseX, demoMouseY, partialTick);
        } else {
            super.render(g, mouseX, mouseY, partialTick);
        }
    }

    @Override
    protected void renderChrome(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font f = font;
        AATheme.rect(g, 0, 0, width, height, AATheme.BG);

        // Header bar.
        StudioLayout.Rect h = layout.header;
        AATheme.rect(g, 0, 0, h.w, h.h - 1, AATheme.RAISED);
        AATheme.rect(g, 0, 0, h.w, 1, AATheme.HILITE);
        AATheme.rect(g, 0, h.h - 1, h.w, h.h, AATheme.BORDER_DARK);
        int ty = (h.h - 8) / 2;
        AAIcon.NOTE.draw(g, 7, ty, AATheme.ACCENT);
        AATheme.text(g, f, BRAND, 20, ty, AATheme.TEXT);
        if (layout.title.w > 190) {
            AATheme.text(g, f, "Studio", 20 + brandWidth + 5, ty, AATheme.TEXT_MUTED);
        }

        // Source browser.
        StudioLayout.Rect b = layout.browser;
        AATheme.panel(g, b.x, b.y, b.w, b.h);
        AATheme.panelHeader(g, b.x, b.y, b.w, AATheme.TAB_H + 1);
        if (browserTab == 2) {
            drawDropZone(g, f, b);
        }
        AATheme.text(g, f, browserFooter, b.x + AATheme.PAD + 1, b.bottom() - AATheme.PAD - 8, AATheme.TEXT_MUTED);

        // Waveform clipper.
        StudioLayout.Rect p = layout.waveform;
        AATheme.panel(g, p.x, p.y, p.w, p.h);
        AATheme.panelHeader(g, p.x, p.y, p.w, AATheme.TAB_H + 1);
        AAIcon.SCISSORS.draw(g, p.x + 6, p.y + 5, AATheme.TEXT_MUTED);
        int tx = p.x + 18;
        AATheme.text(g, f, cueTitle, tx, p.y + 5, AATheme.TEXT);
        if (cueBadgesWidth > 0) {
            AATheme.text(g, f, cueBadges, tx + cueTitleWidth + 10, p.y + 5, AATheme.TEXT_MUTED);
        }

        // Inspector.
        StudioLayout.Rect i = layout.inspector;
        AATheme.panel(g, i.x, i.y, i.w, i.h);
        AATheme.panelHeader(g, i.x, i.y, i.w, AATheme.TAB_H + 1);
        if (!zoneSummary.isEmpty()) {
            int sx = i.right() - 6 - zoneSummaryWidth;
            AATheme.chip(g, sx - 10, i.y + 6, 6, zoneColor());
            AATheme.text(g, f, zoneSummary, sx, i.y + 5, AATheme.TEXT_DIM);
        }
        AATheme.separatorH(g, i.x + 1, i.right() - 1, i.bottom() - AATheme.PAD * 2 - AATheme.CTRL_H - 1);

        if (!layout.drawerOverlay) {
            drawDrawerChrome(g);
        }
    }

    /** The overlay colour the world renderer would give this zone: the spec's cyan/blue, amber, crimson. */
    private int zoneColor() {
        if (muteVanilla) {
            return AATheme.ZONE_SILENCE;
        }
        if (timeOfDay != TimeOfDay.ANY || weather != Weather.ANY || maxSkyLight < 15 || maxBlockLight < 15
                || inspectorTab != 0) {
            return AATheme.ZONE_CONDITIONAL;
        }
        return channel == Channel.MUSIC ? AATheme.ZONE_MUSIC : AATheme.ZONE_AMBIENT;
    }

    private void drawDropZone(GuiGraphics g, Font f, StudioLayout.Rect b) {
        int x = b.x + AATheme.PAD, w = b.w - AATheme.PAD * 2;
        int y = b.y + 1 + AATheme.TAB_H + AATheme.PAD;
        int h = b.bottom() - AATheme.PAD - 64 - y;
        AATheme.rect(g, x, y, x + w, y + h, AATheme.WELL);
        // Dashed frame: "drop something here".
        for (int dx = 0; dx < w; dx += 8) {
            int seg = Math.min(4, w - dx);
            AATheme.rect(g, x + dx, y, x + dx + seg, y + 1, AATheme.BORDER_STRONG);
            AATheme.rect(g, x + dx, y + h - 1, x + dx + seg, y + h, AATheme.BORDER_STRONG);
        }
        for (int dy = 0; dy < h; dy += 8) {
            int seg = Math.min(4, h - dy);
            AATheme.rect(g, x, y + dy, x + 1, y + dy + seg, AATheme.BORDER_STRONG);
            AATheme.rect(g, x + w - 1, y + dy, x + w, y + dy + seg, AATheme.BORDER_STRONG);
        }
        AAIcon.BAKE.draw(g, x + (w - AAIcon.SIZE) / 2, y + 14, AATheme.ACCENT);
        AATheme.text(g, f, DROP_LINE_1, x + (w - dropLine1Width) / 2, y + 28, AATheme.TEXT);
        AATheme.text(g, f, DROP_LINE_2, x + (w - dropLine2Width) / 2, y + 39, AATheme.TEXT_MUTED);
        // Quota bar above the footer text.
        int qy = b.bottom() - AATheme.PAD - 14;
        AATheme.rect(g, x, qy, x + w, qy + 3, AATheme.WELL);
        AATheme.rect(g, x, qy, x + w * 124 / 500, qy + 3, AATheme.ACCENT);
    }

    private void drawDrawerChrome(GuiGraphics g) {
        Font f = font;
        StudioLayout.Rect d = layout.drawer;
        if (layout.drawerOverlay) {
            AATheme.rect(g, d.x - 3, d.y, d.x, d.bottom(), 0x40000000);
        }
        AATheme.panel(g, d.x, d.y, d.w, d.h);
        if (layout.drawerCollapsed) {
            AAIcon.SPEAKER.draw(g, d.x + 4, d.y + 24, AATheme.TEXT_MUTED);
            int live = nowPlaying.size();
            AATheme.rect(g, d.x + 3, d.y + 36, d.x + 13, d.y + 47, AATheme.ACCENT_DIM);
            AATheme.text(g, f, live < 10 ? DIGITS[live] : "9+", d.x + (live < 10 ? 6 : 3), d.y + 38,
                    AATheme.ACCENT_HOVER);
            return;
        }
        AATheme.panelHeader(g, d.x, d.y, d.w, AATheme.TAB_H + 1);
        AAIcon.SPEAKER.draw(g, d.x + 6, d.y + 5, AATheme.TEXT_MUTED);
        AATheme.text(g, f, "Now Playing", d.x + 18, d.y + 5, AATheme.TEXT);
        AATheme.text(g, f, drawerFooter, d.x + AATheme.PAD + 1, d.bottom() - AATheme.PAD - 8, AATheme.TEXT_MUTED);
    }

    private static final String BRAND = "Acoustic Architect";
    private static final String DROP_LINE_1 = "Drop .ogg or .wav here", DROP_LINE_2 = "up to 8 MB each";
    private static final String[] DIGITS = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9"};

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_F6) {
            // Preview only: flip the server's "uploads allowed" answer to see the Import tab greyed out.
            uploadsAllowed = !uploadsAllowed;
            if (!uploadsAllowed && browserTab == 2) {
                browserTab = 1;
            }
            requestRebuild();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ---- scripted states for screenshots ------------------------------------------------------------------------

    /** Puts the screen in one of the states the screenshot run captures. Called a few ticks after it opens. */
    void applyDemo(int demo) {
        switch (demo) {
            case 1 -> {
                // Open the Channel dropdown, hover the Loop handle, and show a toast.
                model.setPlaying(true);
                if (channelDropdown != null) {
                    mouseClicked(channelDropdown.getX() + 10, channelDropdown.getY() + 8, 0);
                    mouseReleased(channelDropdown.getX() + 10, channelDropdown.getY() + 8, 0);
                }
                if (waveform != null) {
                    demoMouseX = waveform.getX() + 1 + (int) Math.round(waveform.viewport().frameToPx(model.loopFrame()));
                    demoMouseY = waveform.getY() + waveform.getHeight() / 2 + 6;
                }
                AAToast.success(Component.literal("Slice baked"),
                        Component.literal("Boss Phase 2 – Intro (1:12.4, 1.1 MB)"));
            }
            case 2 -> {
                // Zoomed in on the loop point, Import tab, Block Binding inspector.
                browserTab = 2;
                inspectorTab = 1;
                analog = AnalogMapping.PITCH;
                rebuildWidgets();
                if (waveform != null) {
                    waveform.viewport().showRange(model.loopFrame() - 44100 * 3.0, model.loopFrame() + 44100 * 5.0);
                    model.seek(model.loopFrame() + 44100L * 2);
                }
            }
            case 3 -> {
                // Narrow screen with the drawer floated open; vanilla list with a search.
                drawerChoice = Boolean.TRUE;
                browserTab = 0;
                search = "block.";
                rebuildWidgets();
            }
            case 4 -> {
                // Scrolled inspector on a small screen.
                if (inspectorPane != null) {
                    inspectorPane.mouseScrolled(inspectorPane.getX() + 4, inspectorPane.getY() + 4, -6);
                }
            }
            default -> {
            }
        }
    }

    /** Holds the "reading waveform" state for a screenshot. */
    void holdLoading() {
        model.setDelayMillis(600_000L);
    }
}
