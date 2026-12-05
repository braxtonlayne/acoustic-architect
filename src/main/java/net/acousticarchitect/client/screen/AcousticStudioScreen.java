package net.acousticarchitect.client.screen;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import it.unimi.dsi.fastutil.floats.FloatConsumer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.client.ClientSelection;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.audio.AcousticMixer;
import net.acousticarchitect.client.audio.AcousticSoundInstance;
import net.acousticarchitect.client.audio.CueSource;
import net.acousticarchitect.client.audio.NowPlaying;
import net.acousticarchitect.client.screen.InspectorState.EchoField;
import net.acousticarchitect.client.screen.InspectorState.EntityScope;
import net.acousticarchitect.client.screen.InspectorState.Kind;
import net.acousticarchitect.client.screen.StudioContext.Mode;
import net.acousticarchitect.client.studio.AudioImporter;
import net.acousticarchitect.client.studio.ClipEditor;
import net.acousticarchitect.client.studio.ClipEditors;
import net.acousticarchitect.client.studio.StudioException;
import net.acousticarchitect.client.tutorial.TutorialOpener;
import net.acousticarchitect.client.ui.AAButton;
import net.acousticarchitect.client.ui.AAConeDiagram;
import net.acousticarchitect.client.ui.AADropdown;
import net.acousticarchitect.client.ui.AAFalloffGraph;
import net.acousticarchitect.client.ui.FalloffGraphMath;
import net.acousticarchitect.client.ui.AAIcon;
import net.acousticarchitect.client.ui.AALabel;
import net.acousticarchitect.client.ui.AANumberField;
import net.acousticarchitect.client.ui.AAScreen;
import net.acousticarchitect.client.ui.AAScrollList;
import net.acousticarchitect.client.ui.AAScrollPane;
import net.acousticarchitect.client.ui.AASlider;
import net.acousticarchitect.client.ui.AATabBar;
import net.acousticarchitect.client.ui.AATextBuf;
import net.acousticarchitect.client.ui.AATextField;
import net.acousticarchitect.client.ui.AATheme;
import net.acousticarchitect.client.ui.AAToast;
import net.acousticarchitect.client.ui.AAToggle;
import net.acousticarchitect.client.ui.AATooltip;
import net.acousticarchitect.client.ui.StudioLayout;
import net.acousticarchitect.client.ui.TransportBar;
import net.acousticarchitect.client.ui.WaveformModel;
import net.acousticarchitect.client.ui.WaveformView;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.predicate.ScoreCondition;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.PathPoint;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.core.zone.ZoneTrigger;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.c2s.CreateFloodRoom;
import net.acousticarchitect.network.c2s.DeleteBinding;
import net.acousticarchitect.network.c2s.DeleteZone;
import net.acousticarchitect.network.c2s.RequestLibrary;
import net.acousticarchitect.network.c2s.UpsertBinding;
import net.acousticarchitect.network.c2s.UpsertZone;
import net.acousticarchitect.network.client.ClientNetState;
import net.acousticarchitect.network.client.DiscBurner;
import net.acousticarchitect.network.s2c.EditResult;
import net.acousticarchitect.network.s2c.LibraryList;
import net.acousticarchitect.network.s2c.ServerSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * The Acoustic Architect Studio: source browser, waveform clipper, zone/binding inspector and the "Now Playing"
 * drawer, on live data. Opened by the Tuning Baton through {@link StudioOpener}. Nothing here blocks the client
 * thread: audio work belongs to {@link ClipEditors}, edits go to the server as packets and come back as
 * {@link EditResult}s, and everything drawn per frame is text that was laid out when it last changed.
 *
 * <p>Undo (Ctrl+Z, or the header button) works on two levels. Changes that have not been applied yet are taken back
 * one at a time first ({@link DraftHistory}, fed by looking at the draft once a tick). When there are none left it
 * takes back the newest edit, creation or deletion the server accepted ({@link EditHistory} in {@link StudioSession},
 * which outlives the screen) by sending the earlier record through the normal edit packets, so the server checks an
 * undo like any other edit and the history only moves when it says yes. Redo (Ctrl+Y, Ctrl+Shift+Z) mirrors this.
 */
public final class AcousticStudioScreen extends AAScreen {
    private static final UUID PREVIEW_ID = UUID.fromString("5b3c0f3e-7f1a-4c53-9d57-acc0571c0001");
    private static final int SEARCH_DEBOUNCE_TICKS = 5, EDITOR_DEBOUNCE_TICKS = 3, NOW_PLAYING_TICKS = 10;
    private static final int DELETE_CONFIRM_TICKS = 60, APPLY_TIMEOUT_TICKS = 100;
    private static final int TAB_VANILLA = 0, TAB_LIBRARY = 1, TAB_IMPORT = 2;
    private static final String MINE = "mine", OTHERS = "others";
    /** Width of the unmute icon's click area at the right end of a Muted row. */
    private static final int UNMUTE_HIT_W = 14;
    private static final String[] DIGITS = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9"};
    /** Room for eight long biome ids or tags in the biome field. */
    private static final int BIOME_TEXT_MAX = 400;
    private static final String NOT_FOUND = "error.acoustic_architect.not_found";
    /** Room for the inspector's four tabs (Zone, Block Binding, Entity Binding, World Events) at their full size. */
    private static final int INSPECTOR_TABS_W = 290;
    private static final DraftHistory.Ops<InspectorState> DRAFT_OPS = new DraftHistory.Ops<>() {
        @Override
        public InspectorState copy(InspectorState source) {
            return source.copy();
        }

        @Override
        public void assign(InspectorState from, InspectorState into) {
            into.copyFrom(from);
        }

        @Override
        public boolean same(InspectorState a, InspectorState b) {
            return a.sameAs(b);
        }
    };

    /** Which library clips to list. */
    private enum LibraryFilter { ALL, MINE }

    // ---- rows ---------------------------------------------------------------------------------------------------

    /** One sound in the Vanilla or Library list. */
    private static final class SourceRow implements SoundCatalog.Entry {
        final AudioSourceRef ref;
        final String name, search, category, meta;
        final boolean own;
        String shown = "", shownMeta = "";

        SourceRow(AudioSourceRef ref, String name, String search, String category, String meta, boolean own) {
            this.ref = ref;
            this.name = name;
            this.search = search;
            this.category = category;
            this.meta = meta;
            this.own = own;
        }

        @Override
        public String searchText() {
            return search;
        }

        @Override
        public String category() {
            return category;
        }
    }

    /** One file being imported. */
    private static final class ImportRow {
        final String fileName;
        AudioImporter.Stage stage = AudioImporter.Stage.READING;
        float progress = -1f;
        String shownName = "", status = "";
        int statusColor = AATheme.TEXT_MUTED;

        ImportRow(String fileName) {
            this.fileName = fileName;
        }

        boolean finished() {
            return stage == AudioImporter.Stage.DONE || stage == AudioImporter.Stage.FAILED;
        }
    }

    /** One sound in the Now Playing drawer. */
    private static final class PlayingRow {
        final NowPlaying playing;
        final String shownLabel, shownDetail;
        final int color;

        PlayingRow(NowPlaying playing, String shownLabel, String shownDetail, int color) {
            this.playing = playing;
            this.shownLabel = shownLabel;
            this.shownDetail = shownDetail;
            this.color = color;
        }
    }

    /** One muted creator or zone/trigger in the drawer's Muted list, with its name already trimmed to the row. */
    private static final class MutedRow {
        final MutedEntries.Entry entry;
        /** The whole name, for the toast. */
        final String name;
        final String shownName;

        MutedRow(MutedEntries.Entry entry, String name, String shownName) {
            this.entry = entry;
            this.name = name;
            this.shownName = shownName;
        }
    }

    /** The waveform view's model: whatever clip editor is open right now, or an empty clip while there is none. */
    private static final class ModelProxy implements WaveformModel {
        @Nullable
        ClipEditor target;
        /** Set when a handle moved, so the screen stores the range into the cue on its next tick. */
        boolean rangeDirty;

        @Override
        public int sampleRate() {
            return target == null ? 44100 : Math.max(1, target.sampleRate());
        }

        @Override
        public long totalFrames() {
            return target == null ? 0L : target.totalFrames();
        }

        @Override
        public int channels() {
            return target == null ? 2 : target.channels();
        }

        @Override
        public void requestPeaks(long from, long to, int buckets) {
            if (target != null) {
                target.requestPeaks(from, to, buckets);
            }
        }

        @Nullable
        @Override
        public float[] peaks() {
            return target == null ? null : target.peaks();
        }

        @Override
        public long peaksFrom() {
            return target == null ? 0L : target.peaksFrom();
        }

        @Override
        public long peaksTo() {
            return target == null ? 0L : target.peaksTo();
        }

        @Override
        public int peaksVersion() {
            return target == null ? 0 : target.peaksVersion();
        }

        @Override
        public long startFrame() {
            return target == null ? 0L : target.startFrame();
        }

        @Override
        public long loopFrame() {
            return target == null ? 0L : target.loopFrame();
        }

        @Override
        public long endFrame() {
            return target == null ? 0L : target.endFrame();
        }

        @Override
        public void setStartFrame(long frame) {
            if (target != null) {
                target.setStartFrame(frame);
                rangeDirty = true;
            }
        }

        @Override
        public void setLoopFrame(long frame) {
            if (target != null) {
                target.setLoopFrame(frame);
                rangeDirty = true;
            }
        }

        @Override
        public void setEndFrame(long frame) {
            if (target != null) {
                target.setEndFrame(frame);
                rangeDirty = true;
            }
        }

        @Override
        public long playheadFrame() {
            return target == null ? 0L : target.playheadFrame();
        }

        @Override
        public void seek(long frame) {
            if (target != null) {
                target.seek(frame);
            }
        }

        @Override
        public boolean isPlaying() {
            return target != null && target.isPlaying();
        }
    }

    /**
     * The cue volume slider, 0..200 %. Above 100 % the limiter holds peaks at -0.5 dBFS, so the sound gets denser
     * rather than louder: the strip along the bottom marks that range and lights up while the value is in it.
     */
    private static final class VolumeSlider extends AASlider {
        VolumeSlider(int x, int y, int width, Component label, float value, FloatConsumer onChange) {
            super(x, y, width, label, 0f, 2f, 0.01f, value, AASlider.percent(), onChange);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(g, mouseX, mouseY, partialTick);
            int x0 = getX() + 1, x1 = getX() + width - 1;
            int mark = x0 + (x1 - x0) / 2;
            boolean limited = value() > 1f;
            int color = !active ? AATheme.TEXT_DISABLED : limited ? AATheme.WARN : AATheme.withAlpha(AATheme.WARN, 0x66);
            AATheme.rect(g, mark, getY() + height - 3, x1, getY() + height - 1, color);
            AATheme.rect(g, mark, getY() + height - 5, mark + 1, getY() + height - 1, color);
        }
    }

    /** One cell of the inspector form: makes a control for the box it is given. */
    @FunctionalInterface
    private interface Cell {
        AbstractWidget make(int x, int y, int w);
    }

    /**
     * Flows controls into as many equal columns as the pane has room for. A {@link #block} is a taller control (a
     * graph) at the left of its rows; the cells added after it fill the columns beside it, then carry on below.
     */
    private static final class Form {
        static final int ROW = AATheme.CTRL_H + AATheme.GAP;
        final AAScrollPane pane;
        final int width, cols, colW;
        final boolean editable;
        int y, col;
        /** The columns a tall block takes at the left, and the y below which rows are whole again. */
        int indent, indentBottom;

        Form(AAScrollPane pane, int width, boolean editable) {
            this.pane = pane;
            this.width = width;
            this.editable = editable;
            this.cols = width >= 440 ? 3 : width >= 250 ? 2 : 1;
            this.colW = (width - (cols - 1) * 8) / cols;
        }

        private int firstCol() {
            return y < indentBottom ? indent : 0;
        }

        private void nextRow() {
            y += ROW;
            col = firstCol();
        }

        void section(Component title) {
            endBlock();
            if (y > 0) {
                y += 4;
            }
            pane.add(new AALabel(0, y, width, title, AALabel.Kind.SECTION));
            y += 14;
        }

        void add(Cell cell) {
            place(cell.make(col * (colW + 8), y, colW));
            if (++col >= cols) {
                nextRow();
            }
        }

        /** A control that takes the whole width of the form. */
        void wide(Cell cell) {
            endBlock();
            place(cell.make(0, y, width));
            y += ROW;
        }

        /**
         * A control {@code height} tall across the first {@code span} columns. Where the form has more columns than
         * that, the following cells go beside it; otherwise it has its rows to itself.
         */
        void block(int span, int height, Cell cell) {
            endBlock();
            int s = Math.max(1, Math.min(span, cols));
            place(cell.make(0, y, s * colW + (s - 1) * 8));
            if (s >= cols) {
                y += height + AATheme.GAP;
            } else {
                indent = s;
                indentBottom = y + height + AATheme.GAP;
                col = s;
            }
        }

        /** Somebody else's zone or binding is shown with every control greyed out. */
        private void place(AbstractWidget widget) {
            if (!editable && !(widget instanceof AALabel)) {
                widget.active = false;
            }
            pane.add(widget);
        }

        void newline() {
            if (col > firstCol()) {
                nextRow();
            }
        }

        /** Ends the row and, after a tall block, moves below it. */
        void endBlock() {
            newline();
            if (y < indentBottom) {
                y = indentBottom;
            }
            indent = 0;
            indentBottom = 0;
            col = 0;
        }

        int finish() {
            endBlock();
            return Math.max(0, y - AATheme.GAP);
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

        @Nullable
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

    // ---- state that survives a resize ---------------------------------------------------------------------------

    private final StudioContext context;
    private final InspectorState state = new InspectorState();
    private final StudioLayout layout = new StudioLayout();
    private final ModelProxy model = new ModelProxy();
    private final UUID playerUuid;
    private final String playerName;
    private boolean isNew;
    @Nullable
    private AcousticZone baseZone;
    @Nullable
    private AcousticBinding baseBinding;
    private boolean started, closed;
    private int ticks;
    private boolean rebuildWanted;

    // Browser.
    private int browserTab = TAB_VANILLA;
    private final List<SourceRow> vanillaAll = new ArrayList<>();
    private final List<String> categoryOptions = new ArrayList<>();
    private final List<SourceRow> libraryAll = new ArrayList<>();
    private final List<SourceRow> shown = new ArrayList<>();
    private final List<ImportRow> importRows = new ArrayList<>();
    private String vanillaCategory = SoundCatalog.ALL;
    private String vanillaSearch = "", librarySearch = "";
    private LibraryFilter libraryFilter = LibraryFilter.ALL;
    private long seenLibraryRevision = -1L;
    private int searchDueTick = -1;
    @Nullable
    private AudioImporter importer;

    // Clipper.
    @Nullable
    private ClipEditor editor;
    private boolean hasClip;
    private boolean audioMissing;
    private int editorDueTick = -1;
    private float storedGain;
    @Nullable
    private ClipEditor.LoadState seenEditorState;
    @Nullable
    private String failedKey;
    private String failedText = "";
    @Nullable
    private AcousticSoundInstance previewSound;
    @Nullable
    private AudioSourceRef previewRef;

    // Inspector.
    private int deleteArmedUntil = -1;
    private int applySentAt = -1;
    private boolean unsaved;
    private double inspectorScroll;
    /** Field-by-field undo of what has not been applied yet. */
    private final DraftHistory<InspectorState> draft;
    private boolean mouseHeld;
    /** What is typed in the biome and advancement fields, kept as typed (the draft only holds the valid part). */
    private String biomeText = "", advancementText = "";
    @Nullable
    private final Predicate<String> biomeKnown;
    /** The route point the Motion section's coordinate fields edit. */
    private int selectedPoint;
    /** What is typed in the "add editor" and world-advancement fields. */
    private String editorNameText = "", worldAdvancementText = "";
    /** A disc burn was sent and its answer has not come yet. */
    private int burnSentAt = -1;
    /** Where the library hint stops, above the world trigger controls. */
    private int hintBottom;

    // Drawer.
    @Nullable
    private Boolean drawerChoice;
    private final List<PlayingRow> playingRows = new ArrayList<>();
    private final List<MutedRow> mutedRows = new ArrayList<>();
    private final List<MutedEntries.Entry> mutedScratch = new ArrayList<>();
    /** What {@link #mutedRows} was built from: the two config lists (by identity) and the zone cache's revision. */
    @Nullable
    private List<? extends String> mutedCreatorsSeen, mutedZonesSeen;
    private long mutedRevisionSeen = -1L;
    private final MutedEntries.Names mutedNames = new MutedEntries.Names() {
        @Nullable
        @Override
        public String creator(UUID id) {
            ClientZoneCache cache = ClientZoneCache.get();
            for (AcousticZone zone : cache.zones().values()) {
                if (zone.ownerUuid().equals(id)) {
                    return zone.ownerName();
                }
            }
            for (AcousticBinding binding : cache.bindings().values()) {
                if (binding.ownerUuid().equals(id)) {
                    return binding.ownerName();
                }
            }
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            PlayerInfo info = connection == null ? null : connection.getPlayerInfo(id);
            return info == null ? null : info.getProfile().getName();
        }

        @Nullable
        @Override
        public String zone(UUID id) {
            ClientZoneCache cache = ClientZoneCache.get();
            AcousticZone zone = cache.zone(id);
            if (zone != null) {
                return zone.label();
            }
            AcousticBinding binding = cache.bindings().get(id);
            return binding == null ? null : binding.label();
        }
    };

    // ---- per-layout ---------------------------------------------------------------------------------------------

    @Nullable
    private WaveformView waveform;
    @Nullable
    private TransportBar transport;
    @Nullable
    private AAScrollPane inspectorPane;
    @Nullable
    private AAScrollList<SourceRow> sourceList;
    @Nullable
    private AAScrollList<ImportRow> importList;
    @Nullable
    private AAScrollList<PlayingRow> playingList;
    @Nullable
    private AAScrollList<MutedRow> mutedList;
    private int mutedTextWidth, mutedHeaderY;
    @Nullable
    private AAButton deleteButton, applyButton, unmuteButton;
    @Nullable
    private AAToggle suppressMusicToggle;
    @Nullable
    private AASlider reverbMixSlider, rolloffSlider, yawSlider, coneInnerSlider, coneOuterSlider;
    @Nullable
    private AAButton undoButton, redoButton;
    @Nullable
    private AADropdown<Integer> clipPicker;
    @Nullable
    private AADropdown<Falloff> falloffDropdown;
    @Nullable
    private AAFalloffGraph falloffGraph;
    @Nullable
    private AAConeDiagram coneDiagram;
    /** The yaw of the block a cone follows, or NaN when it has no horizontal facing. */
    private float coneFacingYaw = Float.NaN;
    @Nullable
    private AATextField biomeField;
    @Nullable
    private AALabel biomeStatus;
    @Nullable
    private AALabel groupStatus;
    @Nullable
    private AASlider filterAmountSlider;
    @Nullable
    private AAButton burnButton;
    private final List<Runnable> refreshers = new ArrayList<>();
    private int browserListWidth, browserListHeight, playingTextWidth, importTextWidth, titleRoom;
    private int footerTextLeft, footerTextRight;
    private boolean canAppend, clipsFull, canEdit = true;

    // Text laid out when it last changed, so nothing is formatted or measured while drawing.
    private String brand = "", studioWord = "", subject = "", browserFooter = "", drawerFooter = "";
    private String cueTitle = "", cueBadges = "", zoneSummary = "", unsavedText = "", nowPlayingTitle = "";
    private String dropLine1 = "", dropLine2 = "", bakingLabel = "", readOnlyText = "";
    private int brandWidth, studioWidth, cueTitleWidth, cueBadgesWidth, zoneSummaryWidth, unsavedWidth;
    private int dropLine1Width, dropLine2Width, readOnlyWidth;
    private float quotaFraction;
    private List<FormattedCharSequence> hintLines = List.of();
    private final String[] stageText = new String[AudioImporter.Stage.values().length];
    private final AATextBuf bakeText = new AATextBuf(40);
    private int bakePercent = -1;
    private final AATooltip previewTip = AATooltip.of(tip("preview"));
    private final AATooltip addClipTip = AATooltip.of(tip("playlist.add_source"));
    private final AATooltip layersFullTip = AATooltip.of(tip("playlist.layers_full", SoundCueProfile.MAX_LAYERS));
    private final AATooltip clipsFullTip = AATooltip.of(tip("playlist.full", SoundCueProfile.MAX_CLIPS));
    private final AATooltip ownClipTip = AATooltip.of(tip("library.own"));
    private final AATooltip muteCreatorTip = AATooltip.of(tip("mute_creator"));
    private final AATooltip muteZoneTip = AATooltip.of(tip("mute_zone"));
    private final AATooltip unmuteCreatorTip = AATooltip.of(tip("drawer.unmute_creator"));
    private final AATooltip unmuteZoneTip = AATooltip.of(tip("drawer.unmute_zone"));
    private final AATooltip unsavedTip = AATooltip.of(tip("unsaved"));

    public AcousticStudioScreen(StudioContext context) {
        super(tr("title"));
        this.context = context;
        LocalPlayer player = Minecraft.getInstance().player;
        playerUuid = player != null ? player.getUUID() : new UUID(0L, 0L);
        playerName = player != null ? player.getGameProfile().getName() : "";
        isNew = context.isNew();
        baseZone = context.zone();
        baseBinding = context.binding();
        state.floodOrigin = context.floodOrigin();
        state.entityUuid = context.entityUuid();
        state.entityType = context.entityType();
        state.entityName = context.entityName();
        loadBase();
        syncTexts();
        draft = new DraftHistory<>(DRAFT_OPS, state);
        biomeKnown = biomeCheck();
        hasClip = context.mode() != Mode.LIBRARY;
        if (hasClip) {
            editorDueTick = 0;
        }
        buildVanillaCatalog();
    }

    // ---- small helpers ------------------------------------------------------------------------------------------

    /**
     * The header's Tutorial button. The tutorial is shown over the Studio and comes back to this same screen when it
     * closes, so nothing here is lost: unsaved edits are still unsaved edits afterwards.
     */
    private void openTutorial() {
        TutorialOpener.open(null, this);
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable(StudioKeys.SCREEN + key, args);
    }

    private static MutableComponent tip(String key, Object... args) {
        return Component.translatable(StudioKeys.TOOLTIP + key, args);
    }

    private static String str(String key, Object... args) {
        return I18n.get(StudioKeys.SCREEN + key, args);
    }

    private static Component enumName(Enum<?> value) {
        return Component.translatable(StudioKeys.enumKey(value));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private boolean drawerOpen() {
        return drawerChoice != null ? drawerChoice : width >= StudioLayout.DOCK_MIN_W;
    }

    /** Rebuilds the widgets at the start of the next frame, never in the middle of dispatching a click. */
    private void requestRebuild() {
        rebuildWanted = true;
    }

    private void loadBase() {
        BlockPos origin = state.floodOrigin;
        if (baseZone != null) {
            state.load(baseZone);
            if (!(baseZone.shape() instanceof ZoneShape.FloodRoom)) {
                state.floodOrigin = origin;
            }
        } else if (baseBinding != null) {
            state.load(baseBinding);
        }
    }

    /** Sends a packet if this client is connected to a server that has the mod. */
    private static void send(Object message) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null && AANetwork.CHANNEL.isRemotePresent(connection.getConnection())) {
            AANetwork.sendToServer(message);
        }
    }

    private static boolean connected() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && AANetwork.CHANNEL.isRemotePresent(connection.getConnection());
    }

    @Nullable
    private static AudioImporter resolveImporter() {
        return ClipEditors.isInstalled() ? ClipEditors.importer() : null;
    }

    private static String sourceName(AudioSourceRef source) {
        if (source instanceof AudioSourceRef.Custom custom) {
            return custom.displayName();
        }
        ResourceLocation id = ((AudioSourceRef.Vanilla) source).location();
        return SoundCatalog.displayName(id.getNamespace(), id.getPath());
    }

    private static String duration(long frames, int sampleRate) {
        long seconds = frames / Math.max(1, sampleRate);
        long s = seconds % 60L;
        return seconds / 60L + (s < 10L ? ":0" : ":") + s;
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1048576.0);
    }

    // ---- catalogs -----------------------------------------------------------------------------------------------

    private void buildVanillaCatalog() {
        List<String> paths = new ArrayList<>();
        for (ResourceLocation id : ForgeRegistries.SOUND_EVENTS.getKeys()) {
            if (AcousticArchitect.MOD_ID.equals(id.getNamespace())) {
                continue;
            }
            String name = SoundCatalog.displayName(id.getNamespace(), id.getPath());
            vanillaAll.add(new SourceRow(new AudioSourceRef.Vanilla(id), name, name.toLowerCase(Locale.ROOT),
                    SoundCatalog.categoryOf(id.getPath()), "", false));
            paths.add(id.getPath());
        }
        vanillaAll.sort((a, b) -> a.name.compareTo(b.name));
        categoryOptions.add(SoundCatalog.ALL);
        categoryOptions.addAll(SoundCatalog.categories(paths));
    }

    private void rebuildLibrary() {
        seenLibraryRevision = ClientNetState.libraryRevision();
        libraryAll.clear();
        for (LibraryList.Entry e : ClientNetState.library()) {
            AudioSourceRef.Custom ref;
            try {
                ref = new AudioSourceRef.Custom(e.sha256(), e.displayName(), e.format(), e.sampleRate(), e.channels(),
                        e.totalFrames());
            } catch (IllegalArgumentException bad) {
                continue;
            }
            String meta = e.ownerName() + "  " + duration(e.totalFrames(), e.sampleRate()) + "  "
                    + e.format().extension().toUpperCase(Locale.ROOT);
            libraryAll.add(new SourceRow(ref, e.displayName(),
                    (e.displayName() + " " + e.ownerName()).toLowerCase(Locale.ROOT), e.own() ? MINE : OTHERS, meta,
                    e.own()));
        }
    }

    private void requestLibrary() {
        send(new RequestLibrary());
    }

    // ---- build --------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        Font f = font;
        if (closed) {
            // Shown again after another screen took its place (the tutorial): removed() closed the clip editor, so
            // open it again on the clip that is still selected.
            closed = false;
            scheduleEditor();
        }
        layout.compute(width, height, drawerOpen());
        importer = resolveImporter();
        if (!started) {
            started = true;
            requestLibrary();
        }
        if (seenLibraryRevision != ClientNetState.libraryRevision()) {
            rebuildLibrary();
        }
        refreshers.clear();
        canEdit = isNew || context.mode() == Mode.LIBRARY || state.ownerUuid.equals(playerUuid)
                || Editor.contains(state.editors, playerUuid)
                || ClientNetState.settings().opBypass();
        canAppend = context.mode() != Mode.LIBRARY && canEdit && Playlist.multiClip(state.mode);
        clipsFull = !Playlist.canAdd(state.mode, state.clips.size());
        cacheTexts(f);

        // The drawer takes input before what it may be floating over, so its widgets join the listeners first.
        List<AbstractWidget> drawerWidgets = new ArrayList<>();
        buildDrawer(f, drawerWidgets);
        for (AbstractWidget w : drawerWidgets) {
            addWidget(w);
        }
        if (layout.drawerOverlay) {
            addWidget(new Blocker(layout.drawer));
        }

        StudioLayout.Rect mv = layout.masterVolume;
        addRenderableWidget(new AASlider(mv.x, mv.y, mv.w, tr("master_volume"), 0f, 1f, 0.01f, MasterVolume.get(),
                AASlider.percent(), MasterVolume::set) {
            @Override
            public void onRelease(double mouseX, double mouseY) {
                super.onRelease(mouseX, mouseY);
                MasterVolume.saveIfChanged();
            }
        }.tooltip(tip("master_volume")));
        addRenderableWidget(AAButton.icon(layout.close.x, layout.close.y, AAIcon.CLOSE, tr("close"), this::onClose));
        addRenderableWidget(AAButton.icon(layout.tutorial.x, layout.tutorial.y, AAIcon.INFO, tip("tutorial.open"),
                this::openTutorial));
        undoButton = addRenderableWidget(new AAButton(layout.undo.x, layout.undo.y, AATheme.CTRL_H, AATheme.CTRL_H,
                tr("undo"), AAIcon.UNDO, AAButton.Style.GHOST, this::undoPressed).iconOnly(true).tooltip(tip("undo")));
        redoButton = addRenderableWidget(new AAButton(layout.redo.x, layout.redo.y, AATheme.CTRL_H, AATheme.CTRL_H,
                tr("redo"), AAIcon.REDO, AAButton.Style.GHOST, this::redoPressed).iconOnly(true).tooltip(tip("redo")));

        buildBrowser(f);
        buildClipper(f);
        buildInspector(f);

        if (layout.drawerOverlay) {
            addRenderableOnly((g, mx, my, pt) -> drawDrawerChrome(g));
        }
        for (AbstractWidget w : drawerWidgets) {
            addRenderableOnly(w);
        }
        refreshNowPlaying();
        updateEditorStatus();
        refreshHistoryButtons();
    }

    private void cacheTexts(Font f) {
        brand = str("brand");
        brandWidth = f.width(brand);
        studioWord = str("studio");
        studioWidth = f.width(studioWord);
        String what = switch (context.mode()) {
            case LIBRARY -> str("subject.library");
            case ZONE -> isNew ? str("subject.new_zone") : str("subject.zone", state.label);
            case BLOCK, ENTITY, WORLD -> isNew ? str("subject.new_binding", context.subject())
                    : str("subject.binding", context.subject());
        };
        int subjectRoom = layout.title.w - 24 - brandWidth - 5 - studioWidth - 12;
        subject = subjectRoom < 40 ? "" : AATheme.fit(f, what, subjectRoom);
        nowPlayingTitle = str("drawer.title");
        bakingLabel = str("clipper.baking");
        bakePercent = -1;
        unsavedText = str("inspector.unsaved");
        unsavedWidth = f.width(unsavedText);
        AudioImporter.Stage[] stages = AudioImporter.Stage.values();
        for (int i = 0; i < stages.length; i++) {
            stageText[i] = I18n.get(StudioKeys.enumKey(stages[i]));
        }
        ServerSettings settings = ClientNetState.settings();
        dropLine1 = str("import.drop");
        dropLine1Width = f.width(dropLine1);
        dropLine2 = settings.maxSingleFileBytes() > 0
                ? str("import.limit", megabytes(settings.maxSingleFileBytes())) : "";
        dropLine2Width = f.width(dropLine2);
        quotaFraction = settings.quotaBytes() <= 0L ? 0f
                : Math.min(1f, settings.usedBytes() / (float) settings.quotaBytes());
        updateSummary(f);
    }

    private void updateSummary(Font f) {
        StudioLayout.Rect p = layout.inspector;
        int room = Math.max(0, p.w - INSPECTOR_TABS_W - 16);
        zoneSummary = room < 40 || context.mode() == Mode.LIBRARY ? "" : AATheme.fit(f, state.label, room - 12);
        zoneSummaryWidth = f.width(zoneSummary);
    }

    // ---- source browser -----------------------------------------------------------------------------------------

    private void buildBrowser(Font f) {
        StudioLayout.Rect b = layout.browser;
        int x = b.x + AATheme.PAD, w = b.w - AATheme.PAD * 2;
        AudioImporter imp = importer;
        boolean canImport = imp != null && imp.uploadsAllowed();
        if (browserTab == TAB_IMPORT && !canImport) {
            browserTab = TAB_LIBRARY;
        }
        AATabBar tabs = new AATabBar(b.x + 1, b.y + 1, b.w - 2, tr("browser.tabs"), browserTab, i -> {
            browserTab = i;
            searchDueTick = -1;
            requestRebuild();
        }, tr("browser.vanilla"), tr("browser.library"), tr("browser.import"));
        tabs.setTabEnabled(TAB_IMPORT, canImport, uploadsUnavailable());
        addRenderableWidget(tabs);
        int y = b.y + 1 + AATheme.TAB_H + AATheme.PAD;
        int bottom = b.bottom() - AATheme.PAD;
        sourceList = null;
        importList = null;

        if (browserTab == TAB_IMPORT) {
            buildImportTab(f, imp, x, y, w, bottom);
            return;
        }

        boolean library = browserTab == TAB_LIBRARY;
        AATextField searchBox = new AATextField(f, x, y, w, tr("browser.search"), tr("browser.search.hint"),
                AAIcon.SEARCH);
        searchBox.setMaxLength(64);
        searchBox.setValue(library ? librarySearch : vanillaSearch);
        searchBox.setResponder(s -> {
            if (library) {
                librarySearch = s;
            } else {
                vanillaSearch = s;
            }
            // Filter a moment after the last keystroke, not on every one.
            searchDueTick = ticks + SEARCH_DEBOUNCE_TICKS;
        });
        addRenderableWidget(searchBox);
        y += AATheme.CTRL_H + AATheme.GAP;
        if (library) {
            addRenderableWidget(AADropdown.ofEnum(x, y, w, tr("browser.show"), LibraryFilter.class,
                    AcousticStudioScreen::enumName, libraryFilter, v -> {
                        libraryFilter = v;
                        refilter();
                    }));
        } else {
            addRenderableWidget(new AADropdown<>(x, y, w, tr("browser.category"), true, categoryOptions,
                    c -> c.isEmpty() ? tr("browser.category.all")
                            : Component.literal(AADropdown.prettyName(c.toUpperCase(Locale.ROOT))),
                    vanillaCategory, c -> {
                        vanillaCategory = c;
                        refilter();
                    }));
        }
        y += AATheme.CTRL_H + AATheme.GAP;

        browserListWidth = w;
        browserListHeight = bottom - 12 - y;
        AAScrollList<SourceRow> list = new AAScrollList<>(x, y, w, browserListHeight, tr("browser.list"),
                library ? 24 : AATheme.ROW_H, library ? this::renderLibraryRow : this::renderVanillaRow);
        list.onSelect(i -> {
            if (i >= 0 && i < shown.size()) {
                chooseSource(shown.get(i).ref, false);
            }
        });
        list.onRowClick((row, index, relX, relY, button) -> {
            if (button != 0) {
                return false;
            }
            if (relX < 16) {
                togglePreview(row.ref);
                return true;
            }
            int rowW = AAScrollList.rowWidth(browserListWidth, browserListHeight, shown.size(),
                    browserTab == TAB_LIBRARY ? 24 : AATheme.ROW_H);
            if (canAppend && relX >= rowW - 14 && (browserTab != TAB_LIBRARY || relY < 12)) {
                // A full cue shows a greyed-out plus that says why; clicking it does nothing.
                if (!clipsFull) {
                    chooseSource(row.ref, true);
                }
                return true;
            }
            return false;
        });
        sourceList = list;
        refilter();
        addRenderableWidget(list);
    }

    private Component uploadsUnavailable() {
        AudioImporter imp = importer;
        if (imp == null) {
            return tip("import.no_audio");
        }
        String key = imp.uploadsUnavailableKey();
        return key == null ? tip("import.unavailable") : Component.translatable(key);
    }

    /** Applies the search box and filter to the visible tab's list and lays the rows' text out. */
    private void refilter() {
        AAScrollList<SourceRow> list = sourceList;
        if (list == null) {
            return;
        }
        Font f = font;
        boolean library = browserTab == TAB_LIBRARY;
        List<SourceRow> all = library ? libraryAll : vanillaAll;
        String category = library ? (libraryFilter == LibraryFilter.MINE ? MINE : SoundCatalog.ALL) : vanillaCategory;
        SoundCatalog.filter(all, category, library ? librarySearch : vanillaSearch, shown);
        // Rows are narrower when the list needs its scrollbar; names are trimmed to what is left.
        int rowW = AAScrollList.rowWidth(browserListWidth, browserListHeight, shown.size(),
                library ? 24 : AATheme.ROW_H);
        int nameW = rowW - 20 - (canAppend ? 14 : 0);
        AudioSourceRef current = hasClip ? state.clip().source() : null;
        int select = -1;
        for (int i = 0; i < shown.size(); i++) {
            SourceRow row = shown.get(i);
            row.shown = AATheme.fit(f, row.name, nameW);
            row.shownMeta = library ? AATheme.fit(f, row.meta, rowW - 20 - (row.own ? 12 : 0)) : "";
            if (select < 0 && row.ref.equals(current)) {
                select = i;
            }
        }
        list.emptyText(str(library && all.isEmpty() ? (connected() ? "browser.library.empty"
                : "browser.library.offline") : "browser.no_match"));
        list.setItems(shown);
        list.setSelected(select);
        browserFooter = library ? str("browser.library.count", shown.size())
                : str("browser.vanilla.count", shown.size(), all.size());
    }

    private void renderVanillaRow(GuiGraphics g, Font f, SourceRow row, int index, int x, int y, int w, int h,
                                  boolean hovered, boolean selected, int mouseX, int mouseY) {
        boolean overPlay = hovered && mouseX < x + 16;
        boolean playing = row.ref == previewRef;
        (playing ? AAIcon.STOP : AAIcon.PLAY).draw(g, x + 5, y + 4, playing || overPlay ? AATheme.START
                : hovered || selected ? AATheme.TEXT_DIM : AATheme.TEXT_MUTED);
        AATheme.text(g, f, row.shown, x + 17, y + 4, selected || hovered ? AATheme.TEXT : AATheme.TEXT_DIM);
        if (overPlay) {
            previewTip.showNow();
        } else if (canAppend && hovered) {
            boolean overAdd = mouseX >= x + w - 14;
            AAIcon.PLUS.draw(g, x + w - 11, y + 4, addIconColor(overAdd));
            if (overAdd) {
                addSourceTip().showNow();
            }
        }
    }

    private void renderLibraryRow(GuiGraphics g, Font f, SourceRow row, int index, int x, int y, int w, int h,
                                  boolean hovered, boolean selected, int mouseX, int mouseY) {
        boolean overPlay = hovered && mouseX < x + 16;
        boolean playing = row.ref == previewRef;
        (playing ? AAIcon.STOP : AAIcon.PLAY).draw(g, x + 5, y + 8, playing || overPlay ? AATheme.START
                : hovered || selected ? AATheme.TEXT_DIM : AATheme.TEXT_MUTED);
        AATheme.text(g, f, row.shown, x + 17, y + 3, selected || hovered ? AATheme.TEXT : AATheme.TEXT_DIM);
        AATheme.text(g, f, row.shownMeta, x + 17, y + 13, AATheme.TEXT_MUTED);
        if (row.own) {
            AAIcon.PERSON.draw(g, x + w - 11, y + 13, AATheme.ACCENT);
        }
        if (overPlay) {
            previewTip.showNow();
        } else if (hovered && mouseX >= x + w - 14) {
            if (canAppend && mouseY < y + 12) {
                addSourceTip().showNow();
            } else if (row.own && mouseY >= y + 12) {
                ownClipTip.showNow();
            }
        }
        if (canAppend && hovered) {
            AAIcon.PLUS.draw(g, x + w - 11, y + 3, addIconColor(mouseX >= x + w - 14 && mouseY < y + 12));
        }
    }

    /** The plus on a browser row: greyed out while the cue is full. */
    private int addIconColor(boolean over) {
        return clipsFull ? AATheme.TEXT_DISABLED : over ? AATheme.ACCENT_HOVER : AATheme.TEXT_MUTED;
    }

    /** What the plus on a browser row does, or why it does nothing. */
    private AATooltip addSourceTip() {
        return !clipsFull ? addClipTip : state.mode == PlaybackMode.LAYERED ? layersFullTip : clipsFullTip;
    }

    /** Why no clip can be added: the cue holds as many as its mode takes. */
    private Component clipsFullReason() {
        return state.mode == PlaybackMode.LAYERED ? tip("playlist.layers_full", SoundCueProfile.MAX_LAYERS)
                : tip("playlist.full", SoundCueProfile.MAX_CLIPS);
    }

    private void toastClipsFull() {
        AAToast.error(tr("toast.playlist_full"), state.mode == PlaybackMode.LAYERED ? clipsFullReason()
                : tr("toast.playlist_full.detail", SoundCueProfile.MAX_CLIPS));
    }

    private void buildImportTab(Font f, @Nullable AudioImporter imp, int x, int y, int w, int bottom) {
        int dropH = dropZoneHeight();
        Component choose = tr("import.choose");
        int chooseW = Math.min(w - 12, AAButton.widthFor(f, choose, true));
        addRenderableWidget(AAButton.secondary(x + (w - chooseW) / 2, y + dropH - AATheme.CTRL_H - 8, chooseW, choose,
                AAIcon.FOLDER, () -> {
                    if (imp != null && imp.uploadsAllowed()) {
                        imp.openFileDialog(this::onImportProgress);
                    }
                }).tooltip(tip("import.choose")));
        int listY = y + dropH + AATheme.GAP;
        importTextWidth = AAScrollList.rowWidth(w, bottom - 18 - listY, importRows.size(), 24) - 8;
        AAScrollList<ImportRow> list = new AAScrollList<>(x, listY, w, bottom - 18 - listY, tr("import.list"), 24,
                this::renderImportRow);
        list.emptyText(str("import.none"));
        for (int i = 0; i < importRows.size(); i++) {
            layoutImportRow(f, importRows.get(i));
        }
        list.setItems(importRows);
        importList = list;
        addRenderableWidget(list);
        ServerSettings settings = ClientNetState.settings();
        browserFooter = settings.quotaBytes() > 0L
                ? str("import.quota", megabytes(settings.usedBytes()), megabytes(settings.quotaBytes())) : "";
    }

    private int dropZoneHeight() {
        return layout.compact ? 58 : 72;
    }

    private void layoutImportRow(Font f, ImportRow row) {
        row.shownName = AATheme.fit(f, row.fileName, importTextWidth);
        row.status = AATheme.fit(f, row.status, importTextWidth);
    }

    private void renderImportRow(GuiGraphics g, Font f, ImportRow row, int index, int x, int y, int w, int h,
                                 boolean hovered, boolean selected, int mouseX, int mouseY) {
        AATheme.text(g, f, row.shownName, x + 4, y + 3, AATheme.TEXT);
        AATheme.text(g, f, row.status, x + 4, y + 13, row.statusColor);
        if (!row.finished()) {
            AATheme.rect(g, x + 4, y + h - 2, x + w - 4, y + h - 1, AATheme.WELL);
            if (row.progress >= 0f) {
                AATheme.rect(g, x + 4, y + h - 2, x + 4 + Math.round((w - 8) * Math.min(1f, row.progress)), y + h - 1,
                        AATheme.ACCENT);
            }
        }
    }

    /** Progress of one imported file, on the client thread. */
    private void onImportProgress(AudioImporter.Progress progress) {
        if (closed) {
            return;
        }
        ImportRow row = null;
        for (int i = importRows.size() - 1; i >= 0; i--) {
            ImportRow candidate = importRows.get(i);
            if (candidate.fileName.equals(progress.fileName()) && !candidate.finished()) {
                row = candidate;
                break;
            }
        }
        if (row == null) {
            row = new ImportRow(progress.fileName());
            importRows.add(0, row);
        }
        row.stage = progress.stage();
        row.progress = progress.progress();
        row.statusColor = AATheme.TEXT_MUTED;
        row.status = stageText[progress.stage().ordinal()];
        if (progress.stage() == AudioImporter.Stage.FAILED) {
            String key = progress.errorKey();
            row.status = key == null ? row.status : I18n.get(key, progress.errorArgs().toArray());
            row.statusColor = AATheme.DANGER_TEXT;
            AAToast.error(tr("toast.import_failed"), Component.literal(row.status));
        } else if (progress.stage() == AudioImporter.Stage.DONE) {
            row.statusColor = AATheme.OK;
            requestLibrary();
            AudioSourceRef.Custom result = progress.result();
            if (result != null) {
                AAToast.success(tr("toast.imported"), Component.literal(result.displayName()));
                chooseSource(result, false);
            }
        }
        layoutImportRow(font, row);
        if (importList != null) {
            importList.setItems(importRows);
        }
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        AudioImporter imp = importer;
        if (imp == null || !imp.uploadsAllowed()) {
            AAToast.error(tr("toast.import_unavailable"), uploadsUnavailable());
            return;
        }
        if (browserTab != TAB_IMPORT) {
            browserTab = TAB_IMPORT;
            requestRebuild();
        }
        imp.importFiles(paths, this::onImportProgress);
    }

    // ---- choosing and previewing sounds -------------------------------------------------------------------------

    /**
     * Makes {@code source} the cue's selected clip (or a new playlist clip when {@code append}) and opens it in
     * the clipper.
     */
    private void chooseSource(AudioSourceRef source, boolean append) {
        if (append) {
            if (!state.addClip(source)) {
                toastClipsFull();
                return;
            }
        } else if (hasClip && state.clip().source().equals(source)) {
            return;
        } else if (!canEdit) {
            // Somebody else's zone or binding: look and listen, but its cue stays as it is.
            return;
        } else {
            state.setSelectedSource(source);
        }
        hasClip = true;
        scheduleEditor();
        // The clipper's header changes with a playlist, and with whether the clip can be burned onto a disc.
        if (showPlaylistControls() || (burnButton != null) != InspectorRules.canBurn(source)) {
            requestRebuild();
        } else {
            updateClipTitle();
        }
    }

    private void togglePreview(AudioSourceRef source) {
        boolean same = previewSound != null && source.equals(previewRef);
        stopPreview();
        if (same) {
            return;
        }
        if (editor != null) {
            editor.stop();
        }
        SoundCueProfile cue = new SoundCueProfile("Preview", List.of(new CueClip(source, ClipRange.FULL)),
                PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
        CueSource cueSource = new CueSource(cue, PREVIEW_ID, playerUuid, playerName, "Preview", true, Channel.SFX, 100,
                0, 0, false, SpatialMode.UI_2D, 16f, false, cue, Conditions.ALWAYS, false, false, false, 0.0, 0.0, 0.0);
        AcousticSoundInstance sound = AcousticMixer.get().playPreview(cueSource, 0, false, 0.0, 0.0, 0.0);
        if (sound == null) {
            AAToast.info(tr(source instanceof AudioSourceRef.Custom ? "toast.preview_pending"
                    : "toast.preview_failed"), Component.literal(sourceName(source)));
            return;
        }
        previewSound = sound;
        previewRef = source;
    }

    private void stopPreview() {
        if (previewSound != null) {
            previewSound.stopNow();
        }
        previewSound = null;
        previewRef = null;
    }

    // ---- waveform clipper ---------------------------------------------------------------------------------------

    /** Closes the open editor now and opens the selected clip a few ticks later, once the selection has settled. */
    private void scheduleEditor() {
        closeEditor();
        editorDueTick = ticks + EDITOR_DEBOUNCE_TICKS;
    }

    private void closeEditor() {
        ClipEditor old = editor;
        editor = null;
        model.target = null;
        model.rangeDirty = false;
        seenEditorState = null;
        if (old != null) {
            old.close();
        }
    }

    private void openEditor() {
        closeEditor();
        editorDueTick = -1;
        if (!hasClip) {
            return;
        }
        CueClip clip = state.clip();
        if (!ClipEditors.isInstalled()) {
            // No audio implementation is installed in this build: the clipper says so instead of failing.
            audioMissing = true;
            return;
        }
        editor = ClipEditors.open(clip.source(), clip.range());
        audioMissing = false;
        model.target = editor;
        storedGain = editor.normalizeGainDb();
        if (waveform != null) {
            waveform.fit();
        }
    }

    private boolean showPlaylistControls() {
        return context.mode() != Mode.LIBRARY && (Playlist.multiClip(state.mode) || state.clips.size() > 1);
    }

    private void buildClipper(Font f) {
        StudioLayout.Rect p = layout.waveform;
        int x = p.x + AATheme.PAD, w = p.w - AATheme.PAD * 2;
        int headerH = AATheme.TAB_H;
        Component fit = tr("clipper.fit"), selection = tr("clipper.selection");
        int fitW = AAButton.widthFor(f, fit, false);
        int selW = AAButton.widthFor(f, selection, false);
        int bx = p.right() - 3 - fitW;
        WaveformView view = new WaveformView(x, p.y + headerH + AATheme.PAD + 1, w,
                p.h - headerH - 1 - AATheme.PAD * 3 - TransportBar.HEIGHT, tr("clipper.waveform"), model);
        if (waveform != null && model.totalFrames() > 0L) {
            // Keep the zoom across a rebuild.
            view.viewport().configure(model.totalFrames(), model.sampleRate(), Math.max(1, w - 2));
            if (!waveform.viewport().isFit()) {
                view.viewport().showRange(waveform.viewport().viewStart(), waveform.viewport().viewEnd());
            }
        }
        waveform = view;
        addRenderableWidget(new AAButton(bx - 2 - selW, p.y + 2, selW, 13, selection, null, AAButton.Style.GHOST,
                view::zoomToSelection).tooltip(tip("clipper.selection")));
        addRenderableWidget(new AAButton(bx, p.y + 2, fitW, 13, fit, null, AAButton.Style.GHOST, view::fit)
                .tooltip(tip("clipper.fit")));
        addRenderableWidget(view);

        TransportBar bar = new TransportBar(new TransportBar.Actions(this::playSelection, this::testLoop,
                this::stopPlayback, this::normalize, this::bake));
        bar.layout(f, x, p.bottom() - AATheme.PAD - TransportBar.HEIGHT, w);
        bar.forEach(this::addRenderableWidget);
        AudioImporter imp = importer;
        if (imp == null || !imp.uploadsAllowed()) {
            bar.bake.tooltip(uploadsUnavailable());
        }
        transport = bar;

        // Burn to disc: for a stored track, left of the zoom buttons; just its icon where the header is tight.
        burnButton = null;
        int left = bx - 2 - selW;
        if (hasClip && InspectorRules.canBurn(state.clip().source())) {
            Component burn = tr("clipper.burn");
            boolean iconOnly = p.w < 330;
            int burnW = iconOnly ? 13 : AAButton.widthFor(f, burn, true);
            left -= 2 + burnW;
            AAButton button = new AAButton(left, p.y + 2, burnW, 13, burn, AAIcon.NOTE, AAButton.Style.GHOST,
                    this::burnToDisc).iconOnly(iconOnly).tooltip(tip("clipper.burn"));
            button.active = burnSentAt < 0;
            burnButton = button;
            addRenderableWidget(button);
        }

        titleRoom = left - 8 - (p.x + 18);
        clipPicker = null;
        if (showPlaylistControls()) {
            buildPlaylistControls(p, titleRoom);
        }
        updateClipTitle();
    }

    /**
     * In the multi-clip modes the clipper's title is a clip picker with add / remove / reorder buttons beside it. A
     * layered cue's picker tags every clip with the rule that makes it audible, a sequence's with how long the clip
     * waits ("after 1.0 s").
     */
    private void buildPlaylistControls(StudioLayout.Rect p, int room) {
        int buttons = 4 * AATheme.CTRL_H;
        int pickerW = Math.max(56, Math.min(190, room - buttons - 6));
        int x = p.x + 18, y = p.y + 1;
        List<Integer> indexes = new ArrayList<>(state.clips.size());
        for (int i = 0; i < state.clips.size(); i++) {
            indexes.add(i);
        }
        boolean layered = state.mode == PlaybackMode.LAYERED;
        boolean sequence = InspectorRules.showsClipDelay(state.mode);
        AADropdown<Integer> picker = new AADropdown<>(x, y, pickerW, tr("playlist.clip"), false, indexes,
                i -> Component.literal((i + 1) + ". " + sourceName(state.clips.get(i).source())),
                Integer.valueOf(state.selectedClip), i -> {
                    state.selectedClip = i;
                    scheduleEditor();
                    requestRebuild();
                }).tooltip(tip(layered ? "playlist.layer" : sequence ? "playlist.step" : "playlist.clip"));
        if (layered) {
            picker.tags(i -> Playlist.plays(state.mode, i) ? enumName(state.clips.get(i).layer())
                    : tr("playlist.layer_unused"));
        } else if (sequence) {
            picker.tags(this::delayTag);
        }
        clipPicker = picker;
        addRenderableWidget(picker);
        int bx = x + pickerW + 2;
        boolean full = Playlist.multiClip(state.mode) && !Playlist.canAdd(state.mode, state.clips.size());
        AAButton add = AAButton.icon(bx, y, AAIcon.PLUS, full ? clipsFullReason() : tip("playlist.add"), () -> {
            if (!state.addClip(state.clip().source())) {
                toastClipsFull();
                return;
            }
            scheduleEditor();
            requestRebuild();
        });
        AAButton remove = AAButton.icon(bx + AATheme.CTRL_H, y, AAIcon.TRASH, tip("playlist.remove"), () -> {
            state.removeSelectedClip();
            scheduleEditor();
            requestRebuild();
        });
        AAButton earlier = AAButton.icon(bx + AATheme.CTRL_H * 2, y, AAIcon.CHEVRON_LEFT, tip("playlist.earlier"),
                () -> {
                    state.moveSelectedClip(-1);
                    requestRebuild();
                });
        AAButton later = AAButton.icon(bx + AATheme.CTRL_H * 3, y, AAIcon.CHEVRON_RIGHT, tip("playlist.later"), () -> {
            state.moveSelectedClip(1);
            requestRebuild();
        });
        add.active = canEdit && state.clips.size() < Playlist.clipCap(state.mode);
        remove.active = canEdit && state.clips.size() > 1;
        earlier.active = canEdit && state.selectedClip > 0;
        later.active = canEdit && state.selectedClip < state.clips.size() - 1;
        addRenderableWidget(add);
        addRenderableWidget(remove);
        addRenderableWidget(earlier);
        addRenderableWidget(later);
    }

    /**
     * Burns the selected stored track onto the Blank Disc the player holds. The server checks the disc and the
     * track; its answer (the track's name, or what is missing) is shown as a toast, also after the Studio closed.
     */
    private void burnToDisc() {
        if (burnSentAt >= 0 || !hasClip || !(state.clip().source() instanceof AudioSourceRef.Custom custom)) {
            return;
        }
        if (!connected()) {
            AAToast.error(tr("toast.burn_failed"), tr("toast.not_connected"));
            return;
        }
        burnSentAt = ticks;
        if (burnButton != null) {
            burnButton.active = false;
        }
        DiscBurner.burn(custom.sha256(), result -> {
            burnSentAt = -1;
            if (burnButton != null) {
                burnButton.active = true;
            }
            Component detail = Component.translatable(result.translationKey(), result.args().toArray());
            if (result.success()) {
                AAToast.success(tr("toast.burned"), detail);
            } else {
                AAToast.error(tr("toast.burn_failed"), detail);
            }
        });
    }

    /** A sequence clip's wait as the picker shows it: "after 1.5 s", or "no wait". */
    private Component delayTag(Integer index) {
        int ticks = state.clips.get(index).delayTicks();
        return ticks <= 0 ? tr("playlist.delay_none") : tr("playlist.delay_tag", StudioFormat.seconds(ticks));
    }

    private void updateClipTitle() {
        Font f = font;
        if (!hasClip || showPlaylistControls()) {
            cueTitle = "";
            cueBadges = "";
            cueTitleWidth = cueBadgesWidth = 0;
            return;
        }
        CueClip clip = state.clip();
        String badges = clip.source() instanceof AudioSourceRef.Custom custom
                ? str("clipper.badge.custom", custom.format().extension().toUpperCase(Locale.ROOT))
                : str("clipper.badge.vanilla");
        float gain = clip.range().normalizeGainDb();
        if (gain != 0f) {
            badges += "  " + str("clipper.badge.gain", String.format(Locale.ROOT, "%+.1f", gain));
        }
        cueBadges = badges;
        cueBadgesWidth = f.width(cueBadges);
        if (titleRoom < cueBadgesWidth + 110) {
            cueBadges = "";
            cueBadgesWidth = 0;
        }
        cueTitle = AATheme.fit(f, sourceName(clip.source()), titleRoom - (cueBadgesWidth > 0 ? cueBadgesWidth + 10 : 0));
        cueTitleWidth = f.width(cueTitle);
    }

    private boolean editorReady() {
        return editor != null && editor.state() == ClipEditor.LoadState.READY;
    }

    private void playSelection() {
        if (editorReady()) {
            stopPreview();
            editor.playSelection();
        }
    }

    private void testLoop() {
        if (editorReady()) {
            stopPreview();
            editor.testLoopTransition();
        }
    }

    private void stopPlayback() {
        stopPreview();
        if (editor != null) {
            editor.stop();
        }
    }

    private void normalize() {
        if (editorReady()) {
            editor.normalize();
        }
    }

    private void bake() {
        ClipEditor e = editor;
        if (e == null || e.state() != ClipEditor.LoadState.READY || e.bakeProgress() >= 0f) {
            return;
        }
        CompletableFuture<ClipEditor.Baked> future;
        try {
            future = e.bakeSlice();
        } catch (RuntimeException failure) {
            bakeFailed(failure);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        future.whenComplete((baked, failure) -> mc.execute(() -> bakeFinished(e, baked, failure)));
    }

    private void bakeFinished(ClipEditor from, @Nullable ClipEditor.Baked baked, @Nullable Throwable failure) {
        if (failure != null || baked == null) {
            bakeFailed(failure);
            return;
        }
        requestLibrary();
        AAToast.success(tr("toast.baked"), Component.literal(baked.source().displayName()));
        if (closed || editor != from) {
            // The clip was switched (or the Studio closed) while baking: the slice is in the library, nothing more.
            return;
        }
        state.setSelectedClip(new CueClip(baked.source(), baked.range(), state.clip().layer(), state.clip().delayTicks()));
        openEditor();
        requestRebuild();
    }

    private static void bakeFailed(@Nullable Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof StudioException studio) {
            AAToast.error(tr("toast.bake_failed"),
                    Component.translatable(studio.translationKey(), studio.args().toArray()));
        } else {
            AcousticArchitect.LOG.warn("Bake slice failed", cause);
            AAToast.error(tr("toast.bake_failed"), tr("toast.bake_failed.detail"));
        }
    }

    /** Shows the editor's load state in the waveform and enables the transport to match. Runs every tick. */
    private void updateEditorStatus() {
        ClipEditor e = editor;
        ClipEditor.LoadState loadState = e == null ? null : e.state();
        boolean ready = loadState == ClipEditor.LoadState.READY;
        if (waveform != null) {
            if (!hasClip) {
                waveform.setStatus(str("clipper.pick"), false, AATheme.TEXT_MUTED);
            } else if (e == null) {
                if (audioMissing) {
                    waveform.setStatus(str("clipper.no_audio"), false, AATheme.WARN);
                } else {
                    waveform.setStatus(null, true, AATheme.TEXT_MUTED);
                }
            } else if (loadState == ClipEditor.LoadState.DOWNLOADING) {
                waveform.setStatus(str("clipper.downloading"), true, AATheme.TEXT_MUTED);
            } else if (loadState == ClipEditor.LoadState.FAILED) {
                String key = e.errorKey();
                if (!Objects.equals(key, failedKey) || failedText.isEmpty()) {
                    failedKey = key;
                    failedText = key == null ? str("clipper.failed") : I18n.get(key);
                }
                waveform.setStatus(failedText, false, AATheme.DANGER_TEXT);
            } else {
                waveform.setStatus(null, true, AATheme.TEXT_MUTED);
            }
        }
        TransportBar bar = transport;
        if (bar != null) {
            AudioImporter imp = importer;
            bar.play.active = ready;
            bar.testLoop.active = ready;
            bar.stop.active = e != null || previewSound != null;
            bar.normalize.active = ready && canEdit;
            bar.bake.active = ready && canEdit && e.bakeProgress() < 0f && imp != null && imp.uploadsAllowed();
        }
        if (loadState != seenEditorState) {
            seenEditorState = loadState;
            updateClipTitle();
        }
        if (ready && (model.rangeDirty || e.normalizeGainDb() != storedGain)) {
            // The handles (or the normalize gain) changed: the cue's clip follows the editor.
            model.rangeDirty = false;
            storedGain = e.normalizeGainDb();
            if (canEdit) {
                state.setSelectedRange(e.range());
                updateClipTitle();
            }
        }
    }

    // ---- inspector ----------------------------------------------------------------------------------------------

    private void buildInspector(Font f) {
        StudioLayout.Rect p = layout.inspector;
        inspectorPane = null;
        deleteButton = null;
        applyButton = null;
        suppressMusicToggle = null;
        reverbMixSlider = null;
        rolloffSlider = null;
        yawSlider = null;
        coneInnerSlider = null;
        coneOuterSlider = null;
        falloffDropdown = null;
        falloffGraph = null;
        coneDiagram = null;
        biomeField = null;
        biomeStatus = null;
        groupStatus = null;
        filterAmountSlider = null;
        if (context.mode() == Mode.LIBRARY) {
            hintLines = f.split(tr("inspector.library_hint"), Math.max(40, p.w - 24));
            buildWorldTriggerControls(f, p);
            return;
        }
        int tab = switch (context.mode()) {
            case ZONE -> 0;
            case BLOCK -> 1;
            case ENTITY -> 2;
            default -> 3;
        };
        AATabBar tabs = new AATabBar(p.x + 1, p.y + 1, Math.min(p.w - 2, INSPECTOR_TABS_W), tr("inspector.tabs"), tab,
                i -> { }, tr("inspector.tab.zone"), tr("inspector.tab.block"), tr("inspector.tab.entity"),
                tr("inspector.tab.world"));
        tabs.setTabEnabled(0, tab == 0, tip("inspector.tab.zone"));
        tabs.setTabEnabled(1, tab == 1, tip("inspector.tab.block"));
        tabs.setTabEnabled(2, tab == 2, tip("inspector.tab.entity"));
        tabs.setTabEnabled(3, tab == 3, tip("inspector.tab.world"));
        addRenderableWidget(tabs);

        int footerY = p.bottom() - AATheme.PAD - AATheme.CTRL_H;
        int paneX = p.x + AATheme.PAD + 2, paneY = p.y + 1 + AATheme.TAB_H + AATheme.PAD;
        int paneW = p.w - AATheme.PAD * 2 - 4, paneH = footerY - AATheme.PAD - 1 - paneY;
        AAScrollPane pane = new AAScrollPane(paneX, paneY, paneW, paneH, tr("inspector.settings"));
        int needed = fillForm(new Form(pane, paneW, canEdit), f);
        if (pane.wouldScroll(needed)) {
            pane.clear();
            refreshers.clear();
            needed = fillForm(new Form(pane, paneW - AATheme.SCROLLBAR_W - 4, canEdit), f);
        }
        pane.setContentHeight(needed);
        pane.setScrollOffset(inspectorScroll);
        inspectorPane = pane;
        addRenderableWidget(pane);
        refreshActive();

        boolean zone = state.kind == Kind.ZONE;
        Component deleteLabel = tr(zone ? "inspector.delete_zone" : "inspector.delete_binding");
        boolean tight = p.w < 300;
        int deleteW = tight ? 20 : Math.max(AAButton.widthFor(f, deleteLabel, true),
                AAButton.widthFor(f, tr("inspector.delete_confirm"), true));
        AAButton delete = AAButton.danger(p.x + AATheme.PAD, footerY, deleteW, deleteLabel, AAIcon.TRASH,
                this::deletePressed).iconOnly(tight).tooltip(isNew ? tip("inspector.delete_new") : deleteLabel);
        delete.active = !isNew && canEdit;
        deleteArmedUntil = -1;
        deleteButton = delete;
        addRenderableWidget(delete);

        Component applyLabel = tr(isNew ? "inspector.create" : "inspector.apply");
        Component revertLabel = tr("inspector.revert");
        int applyW = AAButton.widthFor(f, applyLabel, true) + 8;
        int revertW = AAButton.widthFor(f, revertLabel, false);
        int right = p.right() - AATheme.PAD;
        AAButton revert = AAButton.secondary(right - applyW - AATheme.GAP - revertW, footerY, revertW, revertLabel,
                null, this::revert).tooltip(tip("inspector.revert"));
        revert.active = canEdit;
        addRenderableWidget(revert);
        AAButton apply = AAButton.primary(right - applyW, footerY, applyW, applyLabel, AAIcon.CHECK, this::apply);
        apply.active = canEdit && applySentAt < 0;
        applyButton = apply;
        addRenderableWidget(apply);

        footerTextLeft = delete.getX() + deleteW + 8;
        footerTextRight = revert.getX() - 8;
        readOnlyText = canEdit ? "" : AATheme.fit(f, str("inspector.read_only", state.ownerName),
                footerTextRight - footerTextLeft);
        readOnlyWidth = f.width(readOnlyText);
    }

    /**
     * The library's way into world-event bindings, along the bottom of the inspector panel: a picker of the
     * dimension's world triggers and a button for a new one. Operators only, as on the server.
     */
    private void buildWorldTriggerControls(Font f, StudioLayout.Rect p) {
        int y = p.bottom() - AATheme.PAD - AATheme.CTRL_H;
        int x = p.x + AATheme.PAD, w = p.w - AATheme.PAD * 2;
        hintBottom = y - AATheme.GAP;
        LocalPlayer player = Minecraft.getInstance().player;
        boolean operator = player != null && player.hasPermissions(2);
        Component opOnly = tip("world.op_only");
        Component create = tr("world.new");
        boolean tight = w < 230;
        int createW = tight ? AATheme.CTRL_H : AAButton.widthFor(f, create, true);
        AAButton add = AAButton.secondary(x + w - createW, y, createW, create, AAIcon.PLUS,
                () -> StudioOpener.openForWorld(null)).iconOnly(tight).tooltip(operator ? tip("world.new") : opOnly);
        add.active = operator;
        addRenderableWidget(add);

        List<AcousticBinding> existing = new ArrayList<>(ClientZoneCache.get().worldBindings());
        List<Integer> options = new ArrayList<>(existing.size() + 1);
        options.add(-1);
        for (int i = 0; i < existing.size(); i++) {
            options.add(i);
        }
        AADropdown<Integer> picker = new AADropdown<>(x, y, w - createW - AATheme.GAP, tr("world.pick"), false,
                options, i -> i < 0 ? tr(existing.isEmpty() ? "world.pick.none" : "world.pick.count", existing.size())
                        : Component.literal(existing.get(i).label()), Integer.valueOf(-1), i -> {
                    if (i >= 0) {
                        StudioOpener.openForWorld(existing.get(i));
                    }
                }).tooltip(operator ? tip("world.pick") : opOnly);
        picker.active = operator && !existing.isEmpty();
        addRenderableWidget(picker);
    }

    /** Re-applies which controls are enabled after a value they depend on changed. */
    private void refreshActive() {
        for (int i = 0; i < refreshers.size(); i++) {
            refreshers.get(i).run();
        }
    }

    /** A value changed in a way that only affects which controls are enabled. */
    private void changed() {
        refreshActive();
    }

    /** A value changed in a way that adds or removes controls: rebuild, keeping the scroll position. */
    private void restructure() {
        if (inspectorPane != null) {
            inspectorScroll = inspectorPane.scrollOffset();
        }
        requestRebuild();
    }

    private <E extends Enum<E>> Cell choice(String key, Class<E> type, E value, Consumer<E> set) {
        return (x, y, w) -> AADropdown.ofEnum(x, y, w, tr(key), type, AcousticStudioScreen::enumName, value, set);
    }

    private static Cell slider(String key, float min, float max, float step, float value, AASlider.Formatter format,
                               FloatConsumer set) {
        return (x, y, w) -> new AASlider(x, y, w, tr(key), min, max, step, value, format, set);
    }

    private static Cell number(String key, int min, int max, int value, String suffix, IntConsumer set) {
        return (x, y, w) -> new AANumberField(x, y, w, tr(key), min, max, value, suffix, set);
    }

    private static Cell number(String key, int min, int max, int value, String suffix, String tipKey,
                               IntConsumer set) {
        return (x, y, w) -> new AANumberField(x, y, w, tr(key), min, max, value, suffix, set).tooltip(tip(tipKey));
    }

    private static Cell check(Component label, @Nullable Component tooltip, boolean value, BooleanConsumer set) {
        return (x, y, w) -> AAToggle.checkbox(x, y, w, label, value, set).tooltip(tooltip);
    }

    /** A cell whose control is enabled only while {@code when} holds. */
    private Cell enabledWhen(BooleanSupplier when, Cell cell) {
        return (x, y, w) -> {
            AbstractWidget widget = cell.make(x, y, w);
            refreshers.add(() -> widget.active = canEdit && when.getAsBoolean());
            return widget;
        };
    }

    private Cell textField(Font f, String key, int maxLength, String value, Consumer<String> set) {
        return (x, y, w) -> {
            AATextField field = new AATextField(f, x, y, w, tr(key), tr(key), null);
            field.setMaxLength(maxLength);
            field.setValue(value);
            field.setResponder(set);
            return field;
        };
    }

    private int fillForm(Form form, Font f) {
        switch (state.kind) {
            case ZONE -> fillZone(form, f);
            case BLOCK -> fillBlock(form, f);
            case ENTITY -> fillEntity(form, f);
            case WORLD -> fillWorld(form, f);
        }
        fillCue(form, f);
        fillRouting(form);
        fillMotion(form);
        if (state.kind == Kind.ZONE) {
            fillAcoustics(form, f);
            fillEcho(form);
        } else {
            fillDirectivity(form);
        }
        fillConditions(form, f);
        fillSharing(form, f);
        fillVanillaAudio(form);
        return form.finish();
    }

    // ---- wave J sections ----------------------------------------------------------------------------------------

    /**
     * A binding to world events: where it listens (the whole dimension, or within a radius of a point), its
     * triggers, and for "advancement earned" which advancement. The server takes these from operators only.
     */
    private void fillWorld(Form form, Font f) {
        form.section(tr("inspector.section.world"));
        form.add(textField(f, "inspector.label", AcousticZone.MAX_LABEL, state.label, s -> {
            state.label = s;
            updateSummary(f);
        }));
        BindingTarget.World world = state.worldTarget();
        boolean area = InspectorRules.showsWorldArea(world);
        form.add((x, y, w) -> new AADropdown<>(x, y, w, tr("inspector.world_area"), true,
                List.of(Boolean.FALSE, Boolean.TRUE),
                a -> tr(a ? "inspector.world_area.radius" : "inspector.world_area.dimension"), Boolean.valueOf(area),
                a -> {
                    state.setWorldArea(a, herePos());
                    restructure();
                }).tooltip(tip("inspector.world_area")));
        if (area && world != null) {
            int xz = ZoneShape.MAX_COORD, yMax = ZoneShape.MAX_Y;
            form.newline();
            form.add(number("inspector.center_x", -xz, xz, world.x(), "", v -> {
                BindingTarget.World t = state.worldTarget();
                if (t != null) {
                    state.setWorldCenter(v, t.y(), t.z());
                }
            }));
            form.add(number("inspector.center_y", -yMax, yMax, world.y(), "", v -> {
                BindingTarget.World t = state.worldTarget();
                if (t != null) {
                    state.setWorldCenter(t.x(), v, t.z());
                }
            }));
            form.add(number("inspector.center_z", -xz, xz, world.z(), "", v -> {
                BindingTarget.World t = state.worldTarget();
                if (t != null) {
                    state.setWorldCenter(t.x(), t.y(), v);
                }
            }));
            form.add(number("inspector.world_radius", 1, BindingTarget.MAX_WORLD_RADIUS, world.radius(),
                    " " + str("unit.blocks"), "inspector.world_radius", state::setWorldRadius));
            form.add((x, y, w) -> AAButton.secondary(x, y, w, tr("inspector.world_here"), null, () -> {
                BlockPos here = herePos();
                state.setWorldCenter(here.getX(), here.getY(), here.getZ());
                restructure();
            }).tooltip(tip("inspector.world_here")));
        }
        fillBindingTriggers(form);
        form.wide(enabledWhen(() -> InspectorRules.worldAdvancementEnabled(state.triggersMask), (x, y, w) -> {
            AATextField field = new AATextField(f, x, y, w, tr("inspector.world_advancement"),
                    tr("inspector.world_advancement.hint"), null);
            field.setMaxLength(128);
            field.setValue(worldAdvancementText);
            field.setInvalid(!StudioFormat.idFieldOk(worldAdvancementText));
            field.setResponder(s -> {
                worldAdvancementText = s;
                state.setWorldAdvancement(StudioFormat.parseId(s));
                field.setInvalid(!StudioFormat.idFieldOk(s));
            });
            return field.tooltip(tip("inspector.world_advancement"));
        }));
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && !player.hasPermissions(2)) {
            form.wide((x, y, w) -> new AALabel(x, y, w, tip("world.op_only"), AALabel.Kind.WARN));
        }
    }

    private static BlockPos herePos() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? BlockPos.ZERO : player.blockPosition();
    }

    /**
     * The route a positional sound travels along and its Doppler factor. Points are relative to the anchor (a zone's
     * minimum corner, a binding's block, mob or event position); one point at a time is picked and edited, as with
     * the clips of a playlist. Hidden for UI_2D, which has no position to move.
     */
    private void fillMotion(Form form) {
        if (!InspectorRules.showsMotion(state.spatialMode)) {
            return;
        }
        form.section(tr("inspector.section.motion"));
        MotionPath path = state.motion;
        int count = path.points().size();
        selectedPoint = RouteEdits.clampIndex(path, selectedPoint);
        boolean moving = InspectorRules.routeDetailsEnabled(path);
        boolean full = !RouteEdits.canAdd(path);
        String blocks = " " + str("unit.blocks");
        if (moving) {
            List<Integer> indexes = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                indexes.add(i);
            }
            form.add((x, y, w) -> new AADropdown<>(x, y, w, tr("inspector.route_point"), false, indexes,
                    i -> tr("inspector.route_point.entry", i + 1, RouteEdits.describe(state.motion.points().get(i))),
                    Integer.valueOf(selectedPoint), i -> {
                        selectedPoint = i;
                        restructure();
                    }).tooltip(tip("inspector.route_point")));
        } else {
            form.add((x, y, w) -> new AALabel(x, y, w, tr("inspector.route_none"), AALabel.Kind.BODY));
        }
        double[] anchor = motionAnchor();
        form.add((x, y, w) -> {
            AAButton here = AAButton.secondary(x, y, w, tr("inspector.route_add_here"), AAIcon.PLUS, () -> {
                LocalPlayer player = Minecraft.getInstance().player;
                if (player != null && anchor != null) {
                    addRoutePoint(RouteEdits.relative(player.getX(), player.getY(), player.getZ(), anchor[0],
                            anchor[1], anchor[2]));
                }
            }).tooltip(full ? tip("inspector.route_full", MotionPath.MAX_POINTS)
                    : anchor == null ? tip("inspector.route_add_here.no_anchor") : tip("inspector.route_add_here"));
            refreshers.add(() -> here.active = canEdit && !full && anchor != null);
            return here;
        });
        form.add((x, y, w) -> {
            AAButton add = AAButton.secondary(x, y, w, tr("inspector.route_add"), AAIcon.PLUS, () -> {
                // A copy of the selected point (or the anchor itself), ready for its coordinates to be typed.
                List<PathPoint> points = state.motion.points();
                addRoutePoint(points.isEmpty() ? PathPoint.ORIGIN : points.get(selectedPoint));
            }).tooltip(full ? tip("inspector.route_full", MotionPath.MAX_POINTS) : tip("inspector.route_add"));
            refreshers.add(() -> add.active = canEdit && !full);
            return add;
        });
        if (moving) {
            PathPoint point = path.points().get(selectedPoint);
            form.add((x, y, w) -> AAButton.secondary(x, y, w, tr("inspector.route_remove"), AAIcon.TRASH, () -> {
                state.motion = RouteEdits.remove(state.motion, selectedPoint);
                selectedPoint = RouteEdits.clampIndex(state.motion, selectedPoint);
                restructure();
            }).tooltip(tip("inspector.route_remove")));
            form.newline();
            int limit = (int) MotionPath.MAX_COORD;
            String[] axisKeys = {"inspector.route_x", "inspector.route_y", "inspector.route_z"};
            for (int axis = 0; axis < 3; axis++) {
                int a = axis;
                form.add(number(axisKeys[a], -limit, limit, (int) Math.floor(RouteEdits.get(point, a)), "",
                        "inspector.route_xyz", v -> {
                            List<PathPoint> points = state.motion.points();
                            if (selectedPoint < points.size()) {
                                state.motion = RouteEdits.set(state.motion, selectedPoint, a,
                                        RouteEdits.withWhole(RouteEdits.get(points.get(selectedPoint), a), v));
                            }
                        }));
            }
            form.add((x, y, w) -> new AASlider(x, y, w, tr("inspector.route_speed"), MotionPath.MIN_SPEED,
                    MotionPath.MAX_SPEED, 0.1f, path.speed(), AASlider.decimals(1, blocks + str("unit.per_second")),
                    v -> state.motion = RouteEdits.withSpeed(state.motion, v))
                    .defaultValue(MotionPath.DEFAULT_SPEED).tooltip(tip("inspector.route_speed")));
            form.add((x, y, w) -> AADropdown.ofEnum(x, y, w, tr("inspector.route_mode"), MotionPath.Mode.class,
                    AcousticStudioScreen::enumName, path.mode(),
                    v -> state.motion = RouteEdits.withMode(state.motion, v)).tooltip(tip("inspector.route_mode")));
        }
        form.add((x, y, w) -> new AASlider(x, y, w, tr("inspector.doppler"), 0f, AcousticZone.MAX_DOPPLER, 0.05f,
                state.doppler, AASlider.decimals(2, "x"), v -> state.doppler = v).defaultValue(1f)
                .tooltip(tip("inspector.doppler")));
    }

    private void addRoutePoint(PathPoint point) {
        MotionPath before = state.motion;
        if (!RouteEdits.canAdd(before)) {
            return;
        }
        int after = before.points().isEmpty() ? -1 : selectedPoint;
        state.motion = RouteEdits.add(before, after, point);
        selectedPoint = RouteEdits.indexAfterAdd(before, after);
        restructure();
    }

    /**
     * Where the route's points are measured from, as the mixer anchors it: a zone's minimum corner, the middle of a
     * bound block, the mob the Studio was opened on, the centre of a world binding's area. Null when there is no
     * fixed place (a dimension-wide world binding plays where its event happens, a mob that is out of sight).
     */
    @Nullable
    private double[] motionAnchor() {
        switch (state.kind) {
            case ZONE -> {
                ZoneShape shape = state.shape();
                return new double[] {shape.minX(), shape.minY(), shape.minZ()};
            }
            case BLOCK -> {
                if (state.target instanceof BindingTarget.Block block) {
                    return new double[] {block.x() + 0.5, block.y() + 0.5, block.z() + 0.5};
                }
                return null;
            }
            case ENTITY -> {
                Minecraft mc = Minecraft.getInstance();
                UUID mob = state.entityUuid;
                if (mc.level == null || mob == null) {
                    return null;
                }
                for (net.minecraft.world.entity.Entity entity : mc.level.entitiesForRendering()) {
                    if (mob.equals(entity.getUUID())) {
                        return new double[] {entity.getX(), entity.getY(), entity.getZ()};
                    }
                }
                return null;
            }
            default -> {
                BindingTarget.World world = state.worldTarget();
                return world == null || world.isDimensionWide() ? null
                        : new double[] {world.x() + 0.5, world.y() + 0.5, world.z() + 0.5};
            }
        }
    }

    /**
     * The zone's echo: a repeating delay on its own EFX send. A mix of 0 is off, and the other values wait greyed
     * out until it is raised. The ranges are OpenAL's.
     */
    private void fillEcho(Form form) {
        form.section(tr("inspector.section.echo"));
        BooleanSupplier on = () -> InspectorRules.echoDetailsEnabled(state.echo);
        form.add((x, y, w) -> new AASlider(x, y, w, tr("inspector.echo_mix"), 0f, 1f, 0.01f,
                state.echoValue(EchoField.MIX), AASlider.percent(), v -> {
                    state.setEcho(EchoField.MIX, v);
                    changed();
                }).defaultValue(Echo.DEFAULT_MIX).tooltip(tip("inspector.echo_mix")));
        AASlider.Formatter ms = AASlider.integer(" " + str("unit.ms"));
        form.add(enabledWhen(on, (x, y, w) -> new AASlider(x, y, w, tr("inspector.echo_delay"), 0f,
                Echo.MAX_DELAY * 1000f, 1f, state.echoValue(EchoField.DELAY) * 1000f, ms,
                v -> state.setEcho(EchoField.DELAY, v / 1000f)).defaultValue(Echo.OFF.delay() * 1000f)
                .tooltip(tip("inspector.echo_delay"))));
        form.add(enabledWhen(on, (x, y, w) -> new AASlider(x, y, w, tr("inspector.echo_lr_delay"), 0f,
                Echo.MAX_LR_DELAY * 1000f, 1f, state.echoValue(EchoField.LR_DELAY) * 1000f, ms,
                v -> state.setEcho(EchoField.LR_DELAY, v / 1000f)).defaultValue(Echo.OFF.lrDelay() * 1000f)
                .tooltip(tip("inspector.echo_lr_delay"))));
        form.add(enabledWhen(on, (x, y, w) -> new AASlider(x, y, w, tr("inspector.echo_feedback"), 0f, 1f, 0.01f,
                state.echoValue(EchoField.FEEDBACK), AASlider.percent(), v -> state.setEcho(EchoField.FEEDBACK, v))
                .defaultValue(Echo.OFF.feedback()).tooltip(tip("inspector.echo_feedback"))));
        form.add(enabledWhen(on, (x, y, w) -> new AASlider(x, y, w, tr("inspector.echo_damping"), 0f,
                Echo.MAX_DAMPING, 0.01f, state.echoValue(EchoField.DAMPING), AASlider.percent(),
                v -> state.setEcho(EchoField.DAMPING, v)).defaultValue(Echo.OFF.damping())
                .tooltip(tip("inspector.echo_damping"))));
        form.add(enabledWhen(on, (x, y, w) -> new AASlider(x, y, w, tr("inspector.echo_spread"), -1f, 1f, 0.05f,
                state.echoValue(EchoField.SPREAD), AASlider.decimals(2, ""), v -> state.setEcho(EchoField.SPREAD, v))
                .defaultValue(Echo.OFF.spread()).tooltip(tip("inspector.echo_spread"))));
    }

    /**
     * Group and trusted editors. The group is a name shared by zones and bindings that /acoustic group switches on
     * and off together; the line under it says which it is now. The editor list is the owner's to change.
     */
    private void fillSharing(Form form, Font f) {
        form.section(tr("inspector.section.sharing"));
        form.add((x, y, w) -> {
            AATextField field = new AATextField(f, x, y, w, tr("inspector.group"), tr("inspector.group.hint"), null);
            field.setMaxLength(GroupState.MAX_NAME);
            field.setValue(state.group);
            field.setResponder(s -> {
                state.setGroup(s);
                showGroupStatus();
            });
            return field.tooltip(tip("inspector.group"));
        });
        form.wide((x, y, w) -> {
            AALabel status = new AALabel(x, y, w, Component.empty(), AALabel.Kind.BODY);
            groupStatus = status;
            return status;
        });
        showGroupStatus();

        boolean mayShare = InspectorRules.canChangeEditors(isNew, state.ownerUuid.equals(playerUuid),
                ClientNetState.settings().opBypass());
        Component why = tip("inspector.editors");
        form.wide((x, y, w) -> new AALabel(x, y, w, state.editors.isEmpty() ? tr("inspector.editors.none")
                : tr("inspector.editors.count", state.editors.size(), Editor.MAX_EDITORS), AALabel.Kind.BODY));
        for (int i = 0; i < state.editors.size(); i++) {
            Editor editor = state.editors.get(i);
            form.add(enabledWhen(() -> mayShare, (x, y, w) -> AAButton.secondary(x, y, w,
                    Component.literal(editor.name()), AAIcon.TRASH, () -> {
                        EditorEdits.remove(state.editors, editor.id());
                        restructure();
                    }).tooltip(mayShare ? tip("inspector.editor_remove", editor.name()) : why)));
        }
        form.newline();
        form.add(enabledWhen(() -> mayShare, (x, y, w) -> {
            AATextField field = new AATextField(f, x, y, w, tr("inspector.editor_name"),
                    tr("inspector.editor_name.hint"), AAIcon.PERSON);
            field.setMaxLength(Editor.MAX_NAME);
            field.setValue(editorNameText);
            field.setResponder(s -> editorNameText = s);
            return field.tooltip(why);
        }));
        form.add(enabledWhen(() -> mayShare && state.editors.size() < Editor.MAX_EDITORS,
                (x, y, w) -> AAButton.secondary(x, y, w, tr("inspector.editor_add"), AAIcon.PLUS, this::addEditor)
                        .tooltip(mayShare ? tip("inspector.editor_add") : why)));
    }

    /** Says under the group field whether the group is on or off in this dimension. */
    private void showGroupStatus() {
        AALabel status = groupStatus;
        if (status == null) {
            return;
        }
        if (state.group.isEmpty()) {
            status.show(tr("inspector.group.none"), AALabel.Kind.BODY);
        } else if (ClientZoneCache.get().groups().isEnabled(state.group)) {
            status.show(tr("inspector.group.on", state.group), AALabel.Kind.BODY);
        } else {
            status.show(tr("inspector.group.off", state.group), AALabel.Kind.WARN);
        }
    }

    /** Adds the online player named in the editor field to the trusted editors, or says why not. */
    private void addEditor() {
        List<Editor> online = new ArrayList<>();
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            for (PlayerInfo info : connection.getOnlinePlayers()) {
                online.add(new Editor(info.getProfile().getId(), info.getProfile().getName()));
            }
        }
        String typed = editorNameText.strip();
        switch (EditorEdits.add(state.editors, state.ownerUuid, online, typed)) {
            case ADDED -> {
                editorNameText = "";
                restructure();
            }
            case EMPTY -> AAToast.info(tr("toast.editor.empty"), null);
            case UNKNOWN_PLAYER -> AAToast.error(tr("toast.editor.unknown", typed), tr("toast.editor.unknown.detail"));
            case IS_OWNER -> AAToast.info(tr("toast.editor.owner", typed), null);
            case ALREADY_LISTED -> AAToast.info(tr("toast.editor.listed", typed), null);
            case FULL -> AAToast.error(tr("toast.editor.full", Editor.MAX_EDITORS), null);
        }
    }

    private void fillZone(Form form, Font f) {
        form.section(tr("inspector.section.zone"));
        form.add(textField(f, "inspector.label", AcousticZone.MAX_LABEL, state.label, s -> {
            state.label = s;
            updateSummary(f);
        }));
        form.add(choice("inspector.shape", ShapeType.class, state.shapeType, v -> {
            state.setShapeType(v);
            restructure();
        }));
        form.add(choice("inspector.channel", Channel.class, state.channel, v -> {
            state.channel = v;
            // A music zone takes over from vanilla's music unless the player switches that off again.
            state.suppressVanillaMusic = v == Channel.MUSIC;
            if (suppressMusicToggle != null) {
                suppressMusicToggle.setValue(state.suppressVanillaMusic);
            }
            changed();
        }));
        form.add(number("inspector.priority", 0, 100, state.priority, "", v -> state.priority = v));
        form.add(check(tr("inspector.synced_start"), tip("inspector.synced_start"), state.syncedStart,
                on -> state.syncedStart = on));

        form.section(tr("inspector.section.shape"));
        int xz = ZoneShape.MAX_COORD, yMax = ZoneShape.MAX_Y;
        switch (state.shapeType) {
            case BOX -> {
                form.add(number("inspector.box.min_x", -xz, xz, state.minX, "", v -> state.minX = v));
                form.add(number("inspector.box.min_y", -yMax, yMax, state.minY, "", v -> state.minY = v));
                form.add(number("inspector.box.min_z", -xz, xz, state.minZ, "", v -> state.minZ = v));
                form.add(number("inspector.box.max_x", -xz, xz, state.maxX, "", v -> state.maxX = v));
                form.add(number("inspector.box.max_y", -yMax, yMax, state.maxY, "", v -> state.maxY = v));
                form.add(number("inspector.box.max_z", -xz, xz, state.maxZ, "", v -> state.maxZ = v));
            }
            case SPHERE -> {
                addCenter(form, true);
                form.add(slider("inspector.radius", ZoneShape.MIN_RADIUS, ZoneShape.MAX_RADIUS, 0.5f, state.radius,
                        AASlider.decimals(1, ""), v -> state.radius = v));
            }
            case CYLINDER -> {
                addCenter(form, false);
                form.add(slider("inspector.radius", ZoneShape.MIN_RADIUS, ZoneShape.MAX_RADIUS, 0.5f, state.radius,
                        AASlider.decimals(1, ""), v -> state.radius = v));
                form.add(number("inspector.cylinder.bottom", -yMax, yMax, (int) Math.floor(state.bottomY), "",
                        v -> state.bottomY = v));
                form.add(number("inspector.cylinder.top", -yMax, yMax, (int) Math.ceil(state.topY), "",
                        v -> state.topY = v));
            }
            case FLOOD_ROOM -> fillFloodRoom(form);
        }

        form.section(tr("inspector.section.triggers"));
        for (ZoneTrigger trigger : ZoneTrigger.values()) {
            form.add(check(enumName(trigger), tip("trigger." + trigger.name().toLowerCase(Locale.ROOT)),
                    state.hasZoneTrigger(trigger), on -> state.setTrigger(trigger.bit(), on)));
        }
    }

    /** Centre coordinates as whole blocks; the fraction a centre already has (x.5 for a box's middle) is kept. */
    private void addCenter(Form form, boolean withY) {
        int xz = ZoneShape.MAX_COORD;
        form.add(number("inspector.center_x", -xz, xz, (int) Math.floor(state.centerX), "",
                v -> state.centerX = v + (state.centerX - Math.floor(state.centerX))));
        if (withY) {
            form.add(number("inspector.center_y", -ZoneShape.MAX_Y, ZoneShape.MAX_Y, (int) Math.floor(state.centerY),
                    "", v -> state.centerY = v + (state.centerY - Math.floor(state.centerY))));
        }
        form.add(number("inspector.center_z", -xz, xz, (int) Math.floor(state.centerZ), "",
                v -> state.centerZ = v + (state.centerZ - Math.floor(state.centerZ))));
    }

    private void fillFloodRoom(Form form) {
        ZoneShape.FloodRoom room = state.floodRoom;
        BlockPos o = state.floodOrigin;
        form.wide((x, y, w) -> new AALabel(x, y, w, room == null || state.reflood
                ? tr("inspector.flood.pending", o.getX(), o.getY(), o.getZ())
                : tr("inspector.flood.solved", room.blockCount(), o.getX(), o.getY(), o.getZ()), AALabel.Kind.BODY));
        form.add((x, y, w) -> AAButton.secondary(x, y, w, tr("inspector.flood.here"), null, () -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                state.floodOrigin = player.blockPosition();
                state.reflood = true;
                restructure();
            }
        }).tooltip(tip("inspector.flood.here")));
        BlockPos a = ClientSelection.posA();
        if (a != null) {
            form.add((x, y, w) -> AAButton.secondary(x, y, w, tr("inspector.flood.pos_a"), null, () -> {
                state.floodOrigin = a;
                state.reflood = true;
                restructure();
            }).tooltip(tip("inspector.flood.pos_a")));
        }
        if (room != null) {
            form.add(check(tr("inspector.flood.refill"), tip("inspector.flood.refill"), state.reflood, on -> {
                state.reflood = on;
                restructure();
            }));
        }
    }

    private void fillBlock(Form form, Font f) {
        form.section(tr("inspector.section.block"));
        form.add((x, y, w) -> new AALabel(x, y, w, Component.literal(context.subject()), AALabel.Kind.VALUE));
        form.add(textField(f, "inspector.label", AcousticZone.MAX_LABEL, state.label, s -> {
            state.label = s;
            updateSummary(f);
        }));
        fillBindingTriggers(form);
        form.add(enabledWhen(() -> state.hasBindingTrigger(BindingTrigger.REDSTONE_ANALOG),
                (x, y, w) -> AADropdown.ofEnum(x, y, w, tr("inspector.analog"), AnalogMapping.class,
                        AcousticStudioScreen::enumName, state.analogMapping, v -> state.analogMapping = v)
                        .tooltip(tip("inspector.analog"))));
    }

    private void fillEntity(Form form, Font f) {
        form.section(tr("inspector.section.entity"));
        form.add((x, y, w) -> new AALabel(x, y, w, Component.literal(context.subject()), AALabel.Kind.VALUE));
        form.add(textField(f, "inspector.label", AcousticZone.MAX_LABEL, state.label, s -> {
            state.label = s;
            updateSummary(f);
        }));
        boolean op = ClientNetState.settings().opBypass();
        List<EntityScope> scopes = new ArrayList<>();
        for (EntityScope scope : EntityScope.values()) {
            if (state.canUseScope(scope) || scope == state.entityScope()) {
                scopes.add(scope);
            }
        }
        form.add((x, y, w) -> {
            AADropdown<EntityScope> scope = new AADropdown<>(x, y, w, tr("inspector.scope"), true, scopes,
                    AcousticStudioScreen::enumName, state.entityScope(), state::setEntityScope);
            // Rules reach every mob of a type or name on the server, so only operators may make them.
            scope.active = op && canEdit;
            return scope.tooltip(tip(op ? "inspector.scope" : "inspector.scope.op_only"));
        });
        fillBindingTriggers(form);
        form.add(enabledWhen(() -> state.hasBindingTrigger(BindingTrigger.ENTITY_PROXIMITY),
                slider("inspector.proximity", 2f, 64f, 1f, state.proximityRadius,
                        AASlider.integer(" " + str("unit.blocks")), v -> state.proximityRadius = v)));
    }

    private void fillBindingTriggers(Form form) {
        form.section(tr("inspector.section.triggers"));
        int allowed = InspectorState.allowedBindingTriggers(state.kind);
        for (BindingTrigger trigger : BindingTrigger.values()) {
            if ((allowed & trigger.bit()) != 0) {
                form.add(check(enumName(trigger), tip("trigger." + trigger.name().toLowerCase(Locale.ROOT)),
                        state.hasBindingTrigger(trigger), on -> {
                            state.setTrigger(trigger.bit(), on);
                            changed();
                        }));
            }
        }
        form.newline();
    }

    private void fillCue(Form form, Font f) {
        form.section(tr("inspector.section.cue"));
        form.add(textField(f, "inspector.cue_name", SoundCueProfile.MAX_NAME, state.cueName, s -> state.cueName = s));
        form.add(choice("inspector.mode", PlaybackMode.class, state.mode, v -> {
            state.mode = v;
            restructure();
        }));
        form.add((x, y, w) -> new VolumeSlider(x, y, w, tr("inspector.volume"), state.volume, v -> state.volume = v)
                .defaultValue(1f).tooltip(tip("inspector.volume")));
        form.add((x, y, w) -> new AASlider(x, y, w, tr("inspector.pitch"), 0.5f, 2f, 0.01f, state.basePitch,
                AASlider.decimals(2, "x"), v -> state.basePitch = v).defaultValue(1f));
        form.add(slider("inspector.volume_jitter", 0f, 0.25f, 0.01f, state.volumeVariance, AASlider.percent(),
                v -> state.volumeVariance = v));
        form.add(slider("inspector.pitch_jitter", 0f, 0.25f, 0.01f, state.pitchVariance, AASlider.percent(),
                v -> state.pitchVariance = v));
        String ticksSuffix = " " + str("unit.ticks");
        form.add((x, y, w) -> new AANumberField(x, y, w, tr("inspector.cooldown"), 0,
                SoundCueProfile.MAX_COOLDOWN_TICKS, state.cooldownTicks, ticksSuffix, v -> state.cooldownTicks = v));
        form.add((x, y, w) -> new AASlider(x, y, w, tr("inspector.chance"), 0f, 1f, 0.01f, state.chance,
                AASlider.percent(), v -> state.chance = v).defaultValue(SoundCueProfile.ALWAYS)
                .tooltip(tip("inspector.chance")));
        boolean scatter = state.mode == PlaybackMode.SCATTER;
        if (InspectorRules.showsGaps(state.mode, state.kind)) {
            String gapTip = scatter ? "inspector.gap.scatter" : "inspector.gap.playlist";
            form.add(number("inspector.min_gap", 0, SoundCueProfile.MAX_GAP_TICKS, state.minGapTicks, ticksSuffix,
                    gapTip, v -> state.minGapTicks = v));
            form.add(number("inspector.max_gap", 0, SoundCueProfile.MAX_GAP_TICKS, state.maxGapTicks, ticksSuffix,
                    gapTip, v -> state.maxGapTicks = v));
        }
        if (InspectorRules.showsScatterRadius(state.mode, state.kind)) {
            form.add((x, y, w) -> new AASlider(x, y, w, tr("inspector.scatter_radius"),
                    SoundCueProfile.MIN_SCATTER_RADIUS, SoundCueProfile.MAX_SCATTER_RADIUS, 0.5f, state.scatterRadius,
                    AASlider.decimals(1, " " + str("unit.blocks")), v -> state.scatterRadius = v)
                    .defaultValue(SoundCueProfile.DEFAULT_SCATTER_RADIUS).tooltip(tip("inspector.scatter_radius")));
        }
        if (InspectorRules.showsClipDelay(state.mode)) {
            form.add((x, y, w) -> new AANumberField(x, y, w, tr("inspector.clip_delay"), 0, CueClip.MAX_DELAY_TICKS,
                    state.clip().delayTicks(), ticksSuffix, v -> {
                        state.setSelectedDelay(v);
                        // The clip picker shows each clip's wait.
                        if (clipPicker != null) {
                            clipPicker.tags(this::delayTag);
                        }
                    }).tooltip(tip("inspector.clip_delay")));
        }
        if (InspectorRules.showsLayerRule(state.mode)) {
            fillLayer(form);
        }
        if (InspectorRules.showsTempo(state.mode)) {
            fillTempo(form);
        }
    }

    /**
     * The beat grid of a layered cue: with a tempo set, layers fade in and out on the next beat or bar instead of at
     * once. The tempo field's lower end is "off".
     */
    private void fillTempo(Form form) {
        form.add((x, y, w) -> {
            AANumberField bpm = new AANumberField(x, y, w, tr("inspector.tempo"), (int) Tempo.MIN_BPM,
                    (int) Tempo.MAX_BPM, 120, " " + str("unit.bpm"), v -> {
                        state.setTempoBpm(v);
                        changed();
                    }).openEnd(0, 120, str("inspector.tempo.off")).tooltip(tip("inspector.tempo"));
            bpm.setValue(state.tempo.isOff() ? 0 : Math.round(state.tempo.bpm()));
            return bpm;
        });
        BooleanSupplier timed = () -> InspectorRules.tempoDetailsEnabled(state.tempo.bpm());
        form.add(enabledWhen(timed, number("inspector.beats_per_bar", 1, Tempo.MAX_BEATS_PER_BAR,
                state.tempo.beatsPerBar(), "", "inspector.beats_per_bar",
                v -> state.tempo = new Tempo(state.tempo.bpm(), v, state.tempo.quantize()))));
        form.add(enabledWhen(timed, (x, y, w) -> AADropdown.ofEnum(x, y, w, tr("inspector.quantize"),
                Tempo.Quantize.class, AcousticStudioScreen::enumName, state.tempo.quantize(),
                v -> state.tempo = new Tempo(state.tempo.bpm(), state.tempo.beatsPerBar(), v))
                .tooltip(tip("inspector.quantize"))));
    }

    /** Layered music: when the selected clip is audible, and a warning for clips beyond the four that play. */
    private void fillLayer(Form form) {
        boolean plays = Playlist.plays(state.mode, state.selectedClip);
        form.wide(enabledWhen(() -> plays, (x, y, w) -> AADropdown.ofEnum(x, y, w, tr("inspector.layer"),
                LayerRule.class, AcousticStudioScreen::enumName, state.clip().layer(), v -> {
                    state.setSelectedLayer(v);
                    // The clip picker shows each clip's rule.
                    restructure();
                }).tooltip(tip("inspector.layer"))));
        if (Playlist.ignoredClips(state.mode, state.clips.size()) > 0) {
            form.wide((x, y, w) -> new AALabel(x, y, w,
                    tr("inspector.layer_overflow", SoundCueProfile.MAX_LAYERS), AALabel.Kind.WARN));
        }
    }

    private void fillRouting(Form form) {
        form.section(tr("inspector.section.routing"));
        if (state.kind != Kind.ZONE) {
            form.add(choice("inspector.channel", Channel.class, state.channel, v -> state.channel = v));
            form.add(number("inspector.priority", 0, 100, state.priority, "", v -> state.priority = v));
        }
        AASlider.Formatter ms = AASlider.integer(" " + str("unit.ms"));
        form.add(slider("inspector.fade_in", 0f, AcousticZone.MAX_FADE_MS, 50f, state.fadeInMs, ms,
                v -> state.fadeInMs = Math.round(v)));
        form.add(slider("inspector.fade_out", 0f, AcousticZone.MAX_FADE_MS, 50f, state.fadeOutMs, ms,
                v -> state.fadeOutMs = Math.round(v)));
        form.add(choice("inspector.space", SpatialMode.class, state.spatialMode, v -> {
            state.spatialMode = v;
            // The falloff curve (and a binding's sound cone) come and go with positional sound.
            restructure();
        }));
        String blocks = " " + str("unit.blocks");
        boolean positional = InspectorRules.showsFalloff(state.spatialMode);
        if (positional) {
            // The curve editor, with the same two values as plain controls beside it; each keeps the other in step.
            form.block(form.cols >= 3 ? 2 : 1, AAFalloffGraph.HEIGHT, (x, y, w) -> {
                AAFalloffGraph graph = new AAFalloffGraph(x, y, w, tr("inspector.falloff_graph"),
                        AcousticStudioScreen::enumName, blocks, state.falloff, state.attenuationDistance, v -> {
                            state.attenuationDistance = v;
                            if (rolloffSlider != null) {
                                rolloffSlider.setValue(v);
                            }
                        }, v -> {
                            state.falloff = v;
                            if (falloffDropdown != null) {
                                falloffDropdown.setValue(v);
                            }
                        }).tooltip(tip("inspector.falloff_graph"));
                falloffGraph = graph;
                return graph;
            });
            form.add((x, y, w) -> {
                AADropdown<Falloff> curve = AADropdown.ofEnum(x, y, w, tr("inspector.falloff"), Falloff.class,
                        AcousticStudioScreen::enumName, state.falloff, v -> {
                            state.falloff = v;
                            if (falloffGraph != null) {
                                falloffGraph.setFalloff(v);
                            }
                        }).tooltip(tip("inspector.falloff"));
                falloffDropdown = curve;
                return curve;
            });
        }
        form.add(enabledWhen(() -> state.spatialMode == SpatialMode.POSITIONAL_3D, (x, y, w) -> {
            AASlider distance = new AASlider(x, y, w, tr("inspector.rolloff"), FalloffGraphMath.MIN_DISTANCE,
                    FalloffGraphMath.MAX_DISTANCE, 1f, state.attenuationDistance, AASlider.integer(blocks), v -> {
                        state.attenuationDistance = v;
                        if (falloffGraph != null) {
                            falloffGraph.setDistance(v);
                        }
                    }).tooltip(tip("inspector.rolloff"));
            rolloffSlider = distance;
            return distance;
        }));
        if (state.kind == Kind.ZONE) {
            form.add(enabledWhen(() -> state.spatialMode == SpatialMode.POSITIONAL_3D,
                    check(tr("inspector.occlusion"), tip("inspector.occlusion"), state.occlusion,
                            on -> state.occlusion = on)));
        }
    }

    /**
     * A binding's sound cone: full volume in front of the source, fading to the "behind" volume outside it. Shown for
     * positional sound only (UI_2D ignores it), and the angles only once the cone is on.
     */
    private void fillDirectivity(Form form) {
        if (!InspectorRules.showsDirectivity(state.kind, state.spatialMode, state.directivity)) {
            return;
        }
        form.section(tr("inspector.section.directivity"));
        form.add((x, y, w) -> AAToggle.toggle(x, y, w, tr("inspector.directivity"), state.directivity.enabled(), on -> {
            state.setDirectivityEnabled(on);
            restructure();
        }).tooltip(tip("inspector.directivity")));
        if (!InspectorRules.showsCone(state.kind, state.spatialMode, state.directivity)) {
            return;
        }
        coneFacingYaw = blockFacingYaw();
        if (InspectorRules.showsFollowFacing(state.kind)) {
            form.add(check(tr("inspector.follow_facing"), tip("inspector.follow_facing"),
                    state.directivity.followFacing(), on -> {
                        Directivity d = state.directivity;
                        state.directivity = new Directivity(d.enabled(), on, d.yaw(), d.pitch(), d.innerAngle(),
                                d.outerAngle(), d.outerGain());
                        syncCone();
                        changed();
                    }));
        }
        form.block(1, AAConeDiagram.HEIGHT, (x, y, w) -> {
            Directivity d = state.directivity;
            AAConeDiagram diagram = new AAConeDiagram(x, y, w, tr("inspector.cone_diagram"),
                    str("inspector.cone_diagram.north"), shownYaw(), d.innerAngle(), d.outerAngle(), d.outerGain(),
                    yaw -> {
                        aimCone(yaw, state.directivity.pitch());
                        if (yawSlider != null) {
                            yawSlider.setValue(yaw);
                        }
                    }).tooltip(tip("inspector.cone_diagram"));
            diagram.setAimable(canEdit && InspectorRules.aimEnabled(state.kind, d));
            coneDiagram = diagram;
            return diagram;
        });
        AASlider.Formatter degrees = AASlider.integer(str("unit.degrees"));
        BooleanSupplier aimed = () -> InspectorRules.aimEnabled(state.kind, state.directivity);
        form.add(enabledWhen(aimed, (x, y, w) -> {
            AASlider yaw = new AASlider(x, y, w, tr("inspector.cone_yaw"), -180f, 180f, 1f, state.directivity.yaw(),
                    degrees, v -> {
                        aimCone(v, state.directivity.pitch());
                        syncCone();
                    }).defaultValue(0f).tooltip(tip("inspector.cone_yaw"));
            yawSlider = yaw;
            return yaw;
        }));
        form.add(enabledWhen(aimed, (x, y, w) -> new AASlider(x, y, w, tr("inspector.cone_pitch"), -90f, 90f, 1f,
                state.directivity.pitch(), degrees, v -> aimCone(state.directivity.yaw(), v)).defaultValue(0f)
                .tooltip(tip("inspector.cone_pitch"))));
        form.add((x, y, w) -> {
            AASlider inner = new AASlider(x, y, w, tr("inspector.cone_inner"), 0f, 360f, 1f,
                    state.directivity.innerAngle(), degrees, v -> {
                        state.setConeInner(v);
                        if (coneOuterSlider != null) {
                            coneOuterSlider.setValue(state.directivity.outerAngle());
                        }
                        syncCone();
                    }).defaultValue(90f).tooltip(tip("inspector.cone_inner"));
            coneInnerSlider = inner;
            return inner;
        });
        form.add((x, y, w) -> {
            AASlider outer = new AASlider(x, y, w, tr("inspector.cone_outer"), 0f, 360f, 1f,
                    state.directivity.outerAngle(), degrees, v -> {
                        state.setConeOuter(v);
                        if (coneInnerSlider != null) {
                            coneInnerSlider.setValue(state.directivity.innerAngle());
                        }
                        syncCone();
                    }).defaultValue(180f).tooltip(tip("inspector.cone_outer"));
            coneOuterSlider = outer;
            return outer;
        });
        form.add((x, y, w) -> new AASlider(x, y, w, tr("inspector.cone_outer_gain"), 0f, 1f, 0.01f,
                state.directivity.outerGain(), AASlider.percent(), v -> {
                    Directivity d = state.directivity;
                    state.directivity = new Directivity(d.enabled(), d.followFacing(), d.yaw(), d.pitch(),
                            d.innerAngle(), d.outerAngle(), v);
                    syncCone();
                }).defaultValue(0.25f).tooltip(tip("inspector.cone_outer_gain")));
    }

    private void aimCone(float yaw, float pitch) {
        Directivity d = state.directivity;
        state.directivity = new Directivity(d.enabled(), d.followFacing(), yaw, pitch, d.innerAngle(), d.outerAngle(),
                d.outerGain());
    }

    /** The yaw the diagram draws: the block's own facing while the cone follows it, else the yaw that was set. */
    private float shownYaw() {
        Directivity d = state.directivity;
        return InspectorRules.aimEnabled(state.kind, d) || Float.isNaN(coneFacingYaw) ? d.yaw() : coneFacingYaw;
    }

    private void syncCone() {
        AAConeDiagram diagram = coneDiagram;
        if (diagram != null) {
            Directivity d = state.directivity;
            diagram.setCone(shownYaw(), d.innerAngle(), d.outerAngle(), d.outerGain());
            diagram.setAimable(canEdit && InspectorRules.aimEnabled(state.kind, d));
        }
    }

    /** The yaw of the bound block's FACING / HORIZONTAL_FACING, or NaN when it has none or faces up or down. */
    private float blockFacingYaw() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(state.target instanceof BindingTarget.Block block)) {
            return Float.NaN;
        }
        BlockState blockState = mc.level.getBlockState(BlockPos.of(block.pos()));
        Direction facing = blockState.hasProperty(BlockStateProperties.FACING)
                ? blockState.getValue(BlockStateProperties.FACING)
                : blockState.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? blockState.getValue(BlockStateProperties.HORIZONTAL_FACING) : null;
        return facing == null || facing.getAxis().isVertical() ? Float.NaN : facing.toYRot();
    }

    /** The zone's reverb: a preset and how much of each sound is sent to it. */
    private void fillAcoustics(Form form, Font f) {
        form.section(tr("inspector.section.acoustics"));
        Component caption = tr("inspector.reverb");
        int autoNeeds = f.width(enumName(ReverbPreset.AUTO)) + 6 + f.width(caption);
        form.add((x, y, w) -> {
            // "Auto (from room size)" where the column shows it whole beside the caption, plain "Auto" where not.
            boolean roomy = autoNeeds <= w - 14 - AAIcon.SIZE;
            return AADropdown.ofEnum(x, y, w, caption, ReverbPreset.class,
                    preset -> preset == ReverbPreset.AUTO && !roomy ? tr("inspector.reverb.auto") : enumName(preset),
                    state.reverbPreset, preset -> {
                        state.setReverbPreset(preset);
                        if (reverbMixSlider != null) {
                            // Picking a reverb while the mix is 0 starts it at the default level.
                            reverbMixSlider.setValue(state.reverbMix);
                        }
                        changed();
                    }).tooltip(tip("inspector.reverb"));
        });
        form.add(enabledWhen(() -> state.reverbPreset != ReverbPreset.NONE, (x, y, w) -> {
            AASlider mix = new AASlider(x, y, w, tr("inspector.reverb_mix"), 0f, 1f, 0.01f, state.reverbMix,
                    AASlider.percent(), v -> state.reverbMix = v).defaultValue(ZoneAcoustics.DEFAULT_MIX)
                    .tooltip(tip("inspector.reverb_mix"));
            reverbMixSlider = mix;
            return mix;
        }));
        // The tone filter colours every sound of the mod heard in the zone: muffled, radio or thin.
        form.add((x, y, w) -> AADropdown.ofEnum(x, y, w, tr("inspector.tone_filter"), ToneFilter.class,
                AcousticStudioScreen::enumName, state.toneFilter, filter -> {
                    state.setToneFilter(filter);
                    if (filterAmountSlider != null) {
                        // Picking a filter while the amount is 0 starts it at half.
                        filterAmountSlider.setValue(state.filterAmount);
                    }
                    changed();
                }).tooltip(tip("inspector.tone_filter")));
        form.add(enabledWhen(() -> InspectorRules.filterAmountEnabled(state.toneFilter), (x, y, w) -> {
            AASlider amount = new AASlider(x, y, w, tr("inspector.filter_amount"), 0f, 1f, 0.01f, state.filterAmount,
                    AASlider.percent(), v -> state.filterAmount = v)
                    .defaultValue(InspectorState.DEFAULT_FILTER_AMOUNT).tooltip(tip("inspector.filter_amount"));
            filterAmountSlider = amount;
            return amount;
        }));
    }

    private void fillConditions(Form form, Font f) {
        form.section(tr("inspector.section.conditions"));
        form.add(choice("inspector.time", TimeOfDay.class, state.time, v -> state.time = v));
        form.add(choice("inspector.weather", Weather.class, state.weather, v -> state.weather = v));
        form.add(number("inspector.max_sky_light", 0, 15, state.maxSkyLight, "", v -> state.maxSkyLight = v));
        form.add(number("inspector.max_block_light", 0, 15, state.maxBlockLight, "", v -> state.maxBlockLight = v));
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation here = mc.level == null ? null : mc.level.dimension().location();
        ResourceLocation named = state.dimension != null ? state.dimension : here;
        if (named != null) {
            form.add(check(tr("inspector.only_dimension", SoundCatalog.displayName(named.getNamespace(),
                    named.getPath())), tip("inspector.only_dimension"), state.dimension != null,
                    on -> state.dimension = on ? named : null));
        }
        form.add(number("inspector.min_y", Conditions.Y_MIN, Conditions.Y_MAX, state.minConditionY, "", v -> state.minConditionY = v));
        form.add(number("inspector.max_y", Conditions.Y_MIN, Conditions.Y_MAX, state.maxConditionY, "",
                v -> state.maxConditionY = v));
        fillBiomes(form, f);
        fillScore(form, f);
        fillAdvancement(form, f);
    }

    /**
     * Biomes: one field of ids and #tags separated by commas, with a line under it that says how it was read. What
     * is typed stays as typed; the draft takes the entries that are valid.
     */
    private void fillBiomes(Form form, Font f) {
        form.wide((x, y, w) -> {
            AATextField field = new AATextField(f, x, y, w, tr("inspector.biomes"), tr("inspector.biomes.hint"), null);
            field.setMaxLength(BIOME_TEXT_MAX);
            field.setValue(biomeText);
            field.setResponder(s -> {
                biomeText = s;
                readBiomes(true);
            });
            biomeField = field;
            return field.tooltip(tip("inspector.biomes"));
        });
        form.wide((x, y, w) -> {
            AALabel status = new AALabel(x, y, w, Component.empty(), AALabel.Kind.BODY);
            biomeStatus = status;
            return status;
        });
        readBiomes(false);
    }

    /** Reads the biome field, stores its valid entries into the draft if {@code store}, and reports under it. */
    private void readBiomes(boolean store) {
        BiomeEntries.Parsed parsed = BiomeEntries.parse(biomeText, biomeKnown);
        if (store) {
            state.setBiomes(parsed.valid());
        }
        BiomeEntries.Problem problem = parsed.problem();
        if (biomeField != null) {
            biomeField.setInvalid(problem == BiomeEntries.Problem.INVALID);
        }
        AALabel status = biomeStatus;
        if (status == null) {
            return;
        }
        switch (problem) {
            case INVALID -> status.show(tr("inspector.biomes.invalid", BiomeEntries.brief(parsed.invalid(), 2)),
                    AALabel.Kind.WARN);
            case TOO_MANY -> status.show(tr("inspector.biomes.too_many", Conditions.MAX_BIOMES), AALabel.Kind.WARN);
            case UNKNOWN -> status.show(tr("inspector.biomes.unknown", BiomeEntries.brief(parsed.unknown(), 2)),
                    AALabel.Kind.WARN);
            case NONE -> status.show(parsed.valid().isEmpty() ? tr("inspector.biomes.any")
                    : tr("inspector.biomes.count", parsed.valid().size(), Conditions.MAX_BIOMES), AALabel.Kind.BODY);
        }
    }

    /** Says whether a biome id or #tag exists in the world the player is in; null when there is no world. */
    @Nullable
    private static Predicate<String> biomeCheck() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        Registry<Biome> biomes = mc.level.registryAccess().registryOrThrow(Registries.BIOME);
        return entry -> {
            boolean tag = entry.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? entry.substring(1) : entry);
            if (id == null) {
                return false;
            }
            return tag ? biomes.getTag(TagKey.create(Registries.BIOME, id)).isPresent() : biomes.containsKey(id);
        };
    }

    /**
     * A scoreboard condition (the server checks it): the objective, whose score (empty: the player's own) and the
     * range. Either end of the range can be left open.
     */
    private void fillScore(Form form, Font f) {
        form.newline();
        form.add(check(tr("inspector.score"), tip("inspector.score"), state.scoreCondition != null, on -> {
            state.setScoreEnabled(on, "");
            restructure();
        }));
        ScoreCondition score = state.scoreCondition;
        if (score == null) {
            return;
        }
        String open = str("inspector.score.no_limit");
        form.add((x, y, w) -> {
            AATextField field = new AATextField(f, x, y, w, tr("inspector.score_objective"),
                    tr("inspector.score_objective"), null);
            field.setMaxLength(ScoreCondition.MAX_OBJECTIVE);
            field.setValue(score.objective());
            // Without an objective there is nothing to check: the server drops the condition.
            field.setInvalid(score.objective().isBlank());
            field.setResponder(s -> {
                ScoreCondition c = state.scoreCondition;
                if (c != null) {
                    state.scoreCondition = new ScoreCondition(s, c.holder(), c.min(), c.max());
                }
                field.setInvalid(s.isBlank());
            });
            return field.tooltip(tip("inspector.score_objective"));
        });
        form.add((x, y, w) -> {
            AATextField field = new AATextField(f, x, y, w, tr("inspector.score_holder"),
                    tr("inspector.score_holder.hint"), null);
            field.setMaxLength(ScoreCondition.MAX_HOLDER);
            field.setValue(score.holder());
            field.setResponder(s -> {
                ScoreCondition c = state.scoreCondition;
                if (c != null) {
                    state.scoreCondition = new ScoreCondition(c.objective(), s.strip(), c.min(), c.max());
                }
            });
            return field.tooltip(tip("inspector.score_holder"));
        });
        form.add((x, y, w) -> {
            AANumberField min = new AANumberField(x, y, w, tr("inspector.score_min"), Integer.MIN_VALUE + 1,
                    Integer.MAX_VALUE, 0, "", v -> {
                        ScoreCondition c = state.scoreCondition;
                        if (c != null) {
                            state.scoreCondition = new ScoreCondition(c.objective(), c.holder(), v, c.max());
                        }
                    }).openEnd(Integer.MIN_VALUE, 0, open).tooltip(tip("inspector.score_min"));
            min.setValue(score.min());
            return min;
        });
        form.add((x, y, w) -> {
            AANumberField max = new AANumberField(x, y, w, tr("inspector.score_max"), Integer.MIN_VALUE,
                    Integer.MAX_VALUE - 1, 0, "", v -> {
                        ScoreCondition c = state.scoreCondition;
                        if (c != null) {
                            state.scoreCondition = new ScoreCondition(c.objective(), c.holder(), c.min(), v);
                        }
                    }).openEnd(Integer.MAX_VALUE, 0, open).tooltip(tip("inspector.score_max"));
            max.setValue(score.max());
            return max;
        });
    }

    /** An advancement condition (the server checks it): its id, and whether it must be completed or must not be. */
    private void fillAdvancement(Form form, Font f) {
        form.newline();
        form.add((x, y, w) -> {
            AATextField field = new AATextField(f, x, y, w, tr("inspector.advancement"),
                    tr("inspector.advancement.hint"), null);
            field.setMaxLength(128);
            field.setValue(advancementText);
            field.setInvalid(!StudioFormat.idFieldOk(advancementText));
            field.setResponder(s -> {
                advancementText = s;
                state.advancementCondition = StudioFormat.parseId(s);
                field.setInvalid(!StudioFormat.idFieldOk(s));
                changed();
            });
            return field.tooltip(tip("inspector.advancement"));
        });
        form.add(enabledWhen(() -> state.advancementCondition != null, (x, y, w) -> new AADropdown<>(x, y, w,
                tr("inspector.advancement_state"), true, List.of(Boolean.TRUE, Boolean.FALSE),
                done -> tr(done ? "inspector.advancement.done" : "inspector.advancement.not_done"),
                Boolean.valueOf(state.advancementDone), done -> state.advancementDone = done)
                .tooltip(tip("inspector.advancement_state"))));
    }

    /** Fills the id fields' text from the draft, after the draft was loaded or restored. */
    private void syncTexts() {
        biomeText = BiomeEntries.join(state.biomes);
        advancementText = state.advancementCondition == null ? "" : state.advancementCondition.toString();
        BindingTarget.World world = state.worldTarget();
        worldAdvancementText = world == null || world.advancement() == null ? "" : world.advancement().toString();
    }

    private void fillVanillaAudio(Form form) {
        form.section(tr("inspector.section.vanilla"));
        if (state.kind != Kind.ZONE) {
            form.add((x, y, w) -> AAToggle.toggle(x, y, w, tr("inspector.mute_vanilla"), state.muteVanillaSound,
                    on -> state.muteVanillaSound = on).tooltip(tip("inspector.mute_vanilla.binding")));
            return;
        }
        form.add(enabledWhen(() -> state.channel == Channel.MUSIC, (x, y, w) -> {
            AAToggle toggle = AAToggle.toggle(x, y, w, tr("inspector.suppress_music"), state.suppressVanillaMusic,
                    on -> state.suppressVanillaMusic = on).tooltip(tip("inspector.suppress_music"));
            suppressMusicToggle = toggle;
            return toggle;
        }));
        form.add((x, y, w) -> AAToggle.toggle(x, y, w, tr("inspector.mute_vanilla"), state.muteVanillaSound,
                on -> state.muteVanillaSound = on).tooltip(tip("inspector.mute_vanilla.zone")));
        form.add((x, y, w) -> AAToggle.toggle(x, y, w, tr("inspector.silence"), state.silenceZone, on -> {
            state.silenceZone = on;
            if (on && state.silencedCategoriesMask == 0) {
                state.silencedCategoriesMask = AcousticZone.ALL_CATEGORIES_MASK & ~(1 << SoundSource.MASTER.ordinal());
                restructure();
            }
            changed();
        }).tooltip(tip("inspector.silence")));
        form.newline();
        for (SoundSource category : SoundSource.values()) {
            if (category == SoundSource.MASTER) {
                continue;
            }
            int bit = 1 << category.ordinal();
            form.add(enabledWhen(() -> state.silenceZone,
                    check(Component.translatable("soundCategory." + category.getName()), null,
                            (state.silencedCategoriesMask & bit) != 0, on -> state.silencedCategoriesMask =
                                    on ? state.silencedCategoriesMask | bit : state.silencedCategoriesMask & ~bit)));
        }
    }

    // ---- apply / delete / revert --------------------------------------------------------------------------------

    private void apply() {
        if (!canEdit || applySentAt >= 0) {
            return;
        }
        if (!connected()) {
            AAToast.error(tr("toast.rejected"), tr("toast.not_connected"));
            return;
        }
        if (inspectorPane != null) {
            inspectorScroll = inspectorPane.scrollOffset();
        }
        // A change made this very tick is still its own undo step; the clamping below is not one.
        draft.observe(state, ticks, false);
        if (state.kind == Kind.ZONE) {
            boolean flood = state.needsFloodSolve();
            BlockPos origin = state.floodOrigin;
            AcousticZone zone = state.toZone().sanitized();
            if (!flood) {
                // Show what the server will store (clamped values, trimmed names).
                state.load(zone);
                state.floodOrigin = origin;
            }
            int request = ClientNetState.newRequest(result -> onSaved(result, zone, null));
            send(flood ? new CreateFloodRoom(request, origin, zone) : new UpsertZone(request, zone));
        } else {
            AcousticBinding binding = state.toBinding().sanitized();
            state.load(binding);
            int request = ClientNetState.newRequest(result -> onSaved(result, null, binding));
            send(new UpsertBinding(request, binding));
        }
        syncTexts();
        draft.resync(state);
        applySentAt = ticks;
        requestRebuild();
    }

    /**
     * The server's answer to Apply. May arrive after the Studio closed; the toast is shown and the edit goes into
     * the undo history either way. A refused edit leaves the history alone.
     */
    private void onSaved(EditResult result, @Nullable AcousticZone sentZone, @Nullable AcousticBinding sentBinding) {
        Component detail = Component.translatable(result.translationKey(), result.args().toArray());
        if (!result.success()) {
            AAToast.error(tr("toast.rejected"), detail);
        } else {
            AAToast.success(tr(sentZone != null ? "toast.zone_saved" : "toast.binding_saved"), detail);
        }
        Object stored = null;
        if (result.success()) {
            // The server's copy has the owner it decided on and, for a flood room, the filled shape.
            Object sent = sentZone != null ? sentZone : sentBinding;
            Object cached = sentZone != null ? ClientZoneCache.get().zone(sentZone.id())
                    : sentBinding != null ? ClientZoneCache.get().bindings().get(sentBinding.id()) : null;
            stored = cached != null ? cached : sent;
            Object before = isNew ? null : sentZone != null ? baseZone : baseBinding;
            if (stored != null && !stored.equals(before)) {
                StudioSession.history().record(before, stored);
            }
        }
        if (closed) {
            return;
        }
        applySentAt = -1;
        if (stored != null) {
            isNew = false;
            if (stored instanceof AcousticZone zone) {
                boolean untouched = state.needsFloodSolve() || state.toZone().equals(sentZone);
                baseZone = zone;
                if (untouched) {
                    state.load(zone);
                    settled();
                }
                ClientSelection.clearBox();
                ClientSelection.selectZone(zone.id());
            } else if (stored instanceof AcousticBinding binding) {
                boolean untouched = state.toBinding().equals(sentBinding);
                baseBinding = binding;
                if (untouched) {
                    state.load(binding);
                    settled();
                }
            }
        }
        requestRebuild();
    }

    /** The draft now equals what is saved: its text fields follow it and there is nothing left to undo in it. */
    private void settled() {
        syncTexts();
        draft.reset(state);
    }

    private void deletePressed() {
        if (isNew || !canEdit) {
            return;
        }
        if (deleteArmedUntil < 0) {
            // First press arms the button; a second press within three seconds deletes.
            deleteArmedUntil = ticks + DELETE_CONFIRM_TICKS;
            if (deleteButton != null) {
                deleteButton.setMessage(tr("inspector.delete_confirm"));
                deleteButton.setLatched(true);
            }
            return;
        }
        disarmDelete();
        if (!connected()) {
            AAToast.error(tr("toast.rejected"), tr("toast.not_connected"));
            return;
        }
        boolean zone = state.kind == Kind.ZONE;
        UUID id = state.id;
        // What undo brings back: the server's copy as this client last saw it.
        Object cached = zone ? ClientZoneCache.get().zone(id) : ClientZoneCache.get().bindings().get(id);
        Object before = cached != null ? cached : zone ? baseZone : baseBinding;
        int request = ClientNetState.newRequest(result -> {
            Component detail = Component.translatable(result.translationKey(), result.args().toArray());
            if (!result.success()) {
                AAToast.error(tr("toast.rejected"), detail);
                return;
            }
            if (before != null) {
                StudioSession.history().record(before, null);
            }
            AAToast.success(tr(zone ? "toast.zone_deleted" : "toast.binding_deleted"), detail);
            if (zone && id.equals(ClientSelection.selectedZone())) {
                ClientSelection.selectZone(null);
            }
            if (!closed) {
                onClose();
            }
        });
        send(zone ? new DeleteZone(request, id) : new DeleteBinding(request, id));
    }

    private void disarmDelete() {
        deleteArmedUntil = -1;
        if (deleteButton != null) {
            deleteButton.setMessage(tr(state.kind == Kind.ZONE ? "inspector.delete_zone" : "inspector.delete_binding"));
            deleteButton.setLatched(false);
        }
    }

    /** Back to what is saved. The draft history sees this as one more change, so Undo brings the edits back. */
    private void revert() {
        state.selectedClip = 0;
        loadBase();
        syncTexts();
        inspectorScroll = 0;
        scheduleEditor();
        requestRebuild();
    }

    private boolean computeUnsaved() {
        if (context.mode() == Mode.LIBRARY || !canEdit) {
            return false;
        }
        if (isNew) {
            return true;
        }
        return state.kind == Kind.ZONE ? state.needsFloodSolve() || !state.toZone().equals(baseZone)
                : !state.toBinding().equals(baseBinding);
    }

    // ---- undo / redo --------------------------------------------------------------------------------------------

    /** Field-by-field undo applies while this player's own zone or binding is open in the inspector. */
    private boolean draftActive() {
        return context.mode() != Mode.LIBRARY && canEdit;
    }

    /** Ctrl+Z and the Undo button: an unapplied change first, else the newest edit the server accepted. */
    private void undoPressed() {
        if (draftActive()) {
            InspectorState back = draft.undo(state);
            if (back != null) {
                restoreDraft(back);
                return;
            }
        }
        historyStep(true);
    }

    /** Ctrl+Y, Ctrl+Shift+Z and the Redo button. */
    private void redoPressed() {
        if (draftActive()) {
            InspectorState again = draft.redo(state);
            if (again != null) {
                restoreDraft(again);
                return;
            }
        }
        historyStep(false);
    }

    /** Puts a snapshot back into the inspector; the clipper reopens only if the clip it shows changed. */
    private void restoreDraft(InspectorState snapshot) {
        CueClip shown = state.clip();
        state.copyFrom(snapshot);
        syncTexts();
        if (!state.clip().equals(shown)) {
            scheduleEditor();
        }
        restructure();
    }

    /**
     * Sends the newest undoable (or oldest redoable) applied edit back to the server as an ordinary edit packet. The
     * history is locked until the answer comes and only moves if the server accepted it.
     */
    private void historyStep(boolean undo) {
        EditHistory<Object> history = StudioSession.history();
        if (undo ? !history.canUndo() : !history.canRedo()) {
            return;
        }
        if (!connected()) {
            AAToast.error(tr(undo ? "toast.undo_failed" : "toast.redo_failed"), tr("toast.not_connected"));
            return;
        }
        EditHistory.Step<Object> step = undo ? history.beginUndo() : history.beginRedo();
        if (step == null) {
            return;
        }
        Object restores = step.restores();
        AcousticZone existing = restores instanceof AcousticZone zone ? ClientZoneCache.get().zone(zone.id()) : null;
        StudioEdits.ZoneRoute route = restores instanceof AcousticZone zone ? StudioEdits.routeFor(zone, existing)
                : StudioEdits.ZoneRoute.UPSERT;
        boolean refilled = route == StudioEdits.ZoneRoute.REFILL;
        int request = ClientNetState.newRequest(result -> onHistoryResult(history, step, refilled, result));
        if (restores instanceof AcousticZone zone) {
            if (refilled) {
                send(new CreateFloodRoom(request, ((ZoneShape.FloodRoom) zone.shape()).origin(), zone));
            } else if (route == StudioEdits.ZoneRoute.KEEP_ROOM && existing != null) {
                send(new UpsertZone(request, zone.withShape(existing.shape())));
            } else {
                send(new UpsertZone(request, zone));
            }
        } else if (restores instanceof AcousticBinding binding) {
            send(new UpsertBinding(request, binding));
        } else {
            Object gone = Objects.requireNonNull(step.replaces());
            UUID id = StudioEdits.idOf(gone);
            send(gone instanceof AcousticZone ? new DeleteZone(request, id) : new DeleteBinding(request, id));
        }
        StudioSession.stepSent();
    }

    /** The server's answer to an undo or redo. May arrive after the Studio closed. */
    private void onHistoryResult(EditHistory<Object> history, EditHistory.Step<Object> step, boolean refilled,
                                 EditResult result) {
        Object restores = step.restores();
        boolean deletes = restores == null;
        Object subject = deletes ? Objects.requireNonNull(step.replaces()) : restores;
        UUID id = StudioEdits.idOf(subject);
        // Taking back a creation that somebody already deleted has nothing left to do: that counts as done.
        boolean accepted = result.success() || (deletes && NOT_FOUND.equals(result.translationKey()));
        Object stored = null;
        if (accepted && !deletes) {
            stored = subject instanceof AcousticZone ? ClientZoneCache.get().zone(id)
                    : ClientZoneCache.get().bindings().get(id);
        }
        if (!history.complete(step, accepted, stored)) {
            if (!accepted) {
                AAToast.error(tr(step.undo() ? "toast.undo_failed" : "toast.redo_failed"),
                        Component.translatable(result.translationKey(), result.args().toArray()));
            }
            return;
        }
        AAToast.success(tr(step.undo() ? "toast.undone" : "toast.redone"), historyDetail(step, refilled));
        if (deletes && subject instanceof AcousticZone && id.equals(ClientSelection.selectedZone())) {
            ClientSelection.selectZone(null);
        }
        if (closed || context.mode() == Mode.LIBRARY || !id.equals(state.id)) {
            return;
        }
        // The record open in the inspector changed under it.
        if (deletes) {
            // It is gone from the server; what is shown can be created again.
            isNew = true;
        } else {
            Object now = stored != null ? stored : subject;
            if (now instanceof AcousticZone zone) {
                baseZone = zone;
            } else {
                baseBinding = (AcousticBinding) now;
            }
            isNew = false;
            if (!draft.canUndo()) {
                // No unapplied work to protect: show what is saved now.
                CueClip shown = state.clip();
                loadBase();
                settled();
                if (!state.clip().equals(shown)) {
                    scheduleEditor();
                }
            }
        }
        restructure();
    }

    /** One line for the toast: what an undo or redo did, and to what. */
    private static Component historyDetail(EditHistory.Step<Object> step, boolean refilled) {
        Object subject = step.restores() != null ? step.restores() : step.replaces();
        String label = subject == null ? "" : StudioEdits.labelOf(subject);
        if (refilled) {
            return tr("history.refilled", label);
        }
        boolean undo = step.undo();
        return tr(switch (step.entry().kind()) {
            case CREATE -> undo ? "history.removed" : "history.created";
            case DELETE -> undo ? "history.restored" : "history.deleted";
            case EDIT -> undo ? "history.reverted" : "history.reapplied";
        }, label);
    }

    /** Enables Undo and Redo while there is something for them to do. Runs every tick; allocates nothing. */
    private void refreshHistoryButtons() {
        EditHistory<Object> history = StudioSession.history();
        boolean drafting = draftActive();
        if (undoButton != null) {
            undoButton.active = (drafting && draft.canUndo()) || history.canUndo();
        }
        if (redoButton != null) {
            redoButton.active = (drafting && draft.canRedo()) || history.canRedo();
        }
    }

    // ---- now playing drawer -------------------------------------------------------------------------------------

    private void buildDrawer(Font f, List<AbstractWidget> out) {
        StudioLayout.Rect d = layout.drawer;
        playingList = null;
        mutedList = null;
        unmuteButton = null;
        if (layout.drawerCollapsed) {
            out.add(AAButton.icon(d.x, d.y + 1, AAIcon.CHEVRON_LEFT, tr("drawer.show"), () -> {
                drawerChoice = Boolean.TRUE;
                requestRebuild();
            }));
            return;
        }
        out.add(AAButton.icon(d.right() - 1 - AATheme.CTRL_H, d.y + 1, AAIcon.CHEVRON_RIGHT, tr("drawer.hide"), () -> {
            drawerChoice = Boolean.FALSE;
            requestRebuild();
        }));
        int x = d.x + AATheme.PAD, w = d.w - AATheme.PAD * 2;
        int y = d.y + 1 + AATheme.TAB_H + AATheme.PAD;
        // From the bottom up: Unmute all, the Muted list, its one-line heading; Now Playing takes what is left.
        int buttonY = d.bottom() - AATheme.PAD - AATheme.CTRL_H;
        int mutedH = MutedEntries.listHeight(buttonY - AATheme.GAP - y, AATheme.ROW_H);
        int mutedY = buttonY - AATheme.GAP - mutedH;
        mutedHeaderY = mutedY - 11;
        int footerH = d.bottom() - AATheme.PAD - mutedHeaderY + 3;
        AAScrollList<PlayingRow> list = new AAScrollList<>(x, y, w, d.bottom() - AATheme.PAD - footerH - y,
                tr("drawer.list"), 26, this::renderPlayingRow);
        list.emptyText(str("drawer.empty"));
        list.setItems(playingRows);
        list.onRowClick((row, index, relX, relY, button) -> {
            int rowW = w - 2;
            if (button != 0 || relX < rowW - 28) {
                return false;
            }
            if (relX >= rowW - 14) {
                AcousticMixer.get().muteZone(row.playing.sourceId());
                AAToast.info(tr("toast.zone_muted"), Component.literal(row.playing.label()));
            } else {
                AcousticMixer.get().muteCreator(row.playing.ownerUuid());
                AAToast.info(tr("toast.creator_muted"), Component.literal(row.playing.ownerName()));
            }
            refreshNowPlaying();
            return true;
        });
        playingTextWidth = w - 2 - 16 - 32;
        playingList = list;
        out.add(list);

        AAScrollList<MutedRow> muted = new AAScrollList<>(x, mutedY, w, mutedH, tr("drawer.muted.list"), AATheme.ROW_H,
                this::renderMutedRow);
        muted.emptyText(str("drawer.muted.empty"));
        muted.setItems(mutedRows);
        muted.onRowClick((row, index, relX, relY, button) -> {
            int rowW = AAScrollList.rowWidth(w, mutedH, mutedRows.size(), AATheme.ROW_H);
            if (button != 0 || relX < rowW - UNMUTE_HIT_W) {
                return false;
            }
            unmute(row);
            return true;
        });
        muted.onActivate(index -> {
            if (index >= 0 && index < mutedRows.size()) {
                unmute(mutedRows.get(index));
            }
        });
        // trimmed for the narrower row a scrolling list gives, so a name never runs under the unmute icon
        mutedTextWidth = w - 2 - (AATheme.SCROLLBAR_W + 2) - 16 - UNMUTE_HIT_W;
        mutedList = muted;
        out.add(muted);

        Component unmute = tr("drawer.unmute_all");
        AAButton button = AAButton.secondary(x, buttonY, w, unmute, AAIcon.SPEAKER,
                this::unmuteAll).tooltip(tip("drawer.unmute_all"));
        unmuteButton = button;
        out.add(button);
        mutedCreatorsSeen = null;
        mutedZonesSeen = null;
        refreshMuted(f);
    }

    /** Takes a fresh snapshot of what the mixer is playing. Runs every 10 ticks, never per frame. */
    private void refreshNowPlaying() {
        Font f = font;
        List<NowPlaying> now = AcousticMixer.get().nowPlaying();
        playingRows.clear();
        for (int i = 0; i < now.size(); i++) {
            NowPlaying p = now.get(i);
            if (PREVIEW_ID.equals(p.sourceId())) {
                continue;
            }
            String detail = p.distance() > 0.0 ? str("drawer.row.detail", p.ownerName(), Math.round(p.distance()))
                    : p.ownerName();
            int color = p.fadingOut() ? AATheme.TEXT_DISABLED : p.channel() == Channel.MUSIC ? AATheme.ZONE_MUSIC
                    : p.channel() == Channel.AMBIENT ? AATheme.ZONE_AMBIENT : AATheme.ZONE_CONDITIONAL;
            playingRows.add(new PlayingRow(p, AATheme.fit(f, p.label(), playingTextWidth),
                    AATheme.fit(f, detail, playingTextWidth), color));
        }
        if (playingList != null) {
            playingList.setItems(playingRows);
        }
        refreshMuted(f);
    }

    /**
     * Rebuilds the Muted list when the blocklist changed, or when zones arrived that may put a name to an entry.
     * Called with the Now Playing refresh (every 10 ticks) and straight after a mute or unmute.
     */
    private void refreshMuted(Font f) {
        List<? extends String> creators = List.of(), zones = List.of();
        try {
            creators = AAConfig.CLIENT.mutedCreators.get();
            zones = AAConfig.CLIENT.mutedZones.get();
        } catch (IllegalStateException e) {
            // Client config not loaded yet: nothing is muted.
        }
        long revision = ClientZoneCache.get().revision();
        if (creators == mutedCreatorsSeen && zones == mutedZonesSeen && revision == mutedRevisionSeen) {
            return;
        }
        mutedCreatorsSeen = creators;
        mutedZonesSeen = zones;
        mutedRevisionSeen = revision;
        MutedEntries.collect(creators, zones, mutedNames, mutedScratch);
        mutedRows.clear();
        int creatorCount = 0;
        for (int i = 0; i < mutedScratch.size(); i++) {
            MutedEntries.Entry entry = mutedScratch.get(i);
            String name = entry.name() != null ? entry.name()
                    : str(entry.creator() ? "drawer.muted.player" : "drawer.muted.zone", entry.shortId());
            mutedRows.add(new MutedRow(entry, name, AATheme.fit(f, name, mutedTextWidth)));
            if (entry.creator()) {
                creatorCount++;
            }
        }
        mutedScratch.clear();
        if (mutedList != null) {
            mutedList.setItems(mutedRows);
        }
        int total = mutedRows.size();
        drawerFooter = total == 0 ? str("drawer.nothing_muted")
                : AATheme.fit(f, str("drawer.muted", creatorCount, total - creatorCount),
                        layout.drawer.w - AATheme.PAD * 2 - 2);
        if (unmuteButton != null) {
            unmuteButton.active = total > 0;
        }
    }

    /** Takes one creator or zone/trigger off the blocklist; the mixer saves it and lets its zones resume. */
    private void unmute(MutedRow row) {
        if (row.entry.creator()) {
            AcousticMixer.get().unmuteCreator(row.entry.id());
        } else {
            AcousticMixer.get().unmuteZone(row.entry.id());
        }
        AAToast.info(tr("toast.unmuted_one"), Component.literal(row.name));
        refreshNowPlaying();
    }

    private void renderMutedRow(GuiGraphics g, Font f, MutedRow row, int index, int x, int y, int w, int h,
                                boolean hovered, boolean selected, int mouseX, int mouseY) {
        boolean overUnmute = hovered && mouseX >= x + w - UNMUTE_HIT_W;
        (row.entry.creator() ? AAIcon.PERSON : AAIcon.MUTE).draw(g, x + 4, y + 4, AATheme.TEXT_MUTED);
        AATheme.text(g, f, row.shownName, x + 16, y + AATheme.TEXT_DY, hovered || selected ? AATheme.TEXT
                : AATheme.TEXT_DIM);
        if (overUnmute) {
            AATheme.rect(g, x + w - UNMUTE_HIT_W, y + 1, x + w - 1, y + h - 1, AATheme.ACCENT_DIM);
        }
        AAIcon.SPEAKER.draw(g, x + w - 11, y + 4, overUnmute ? AATheme.ACCENT_HOVER : AATheme.TEXT_MUTED);
        if (overUnmute) {
            (row.entry.creator() ? unmuteCreatorTip : unmuteZoneTip).showNow();
        }
    }

    private void unmuteAll() {
        try {
            AAConfig.CLIENT.mutedCreators.set(List.<String>of());
            AAConfig.CLIENT.mutedZones.set(List.<String>of());
            AAConfig.CLIENT.mutedZones.save();
            AAToast.info(tr("toast.unmuted"), null);
        } catch (IllegalStateException e) {
            AcousticArchitect.LOG.warn("Could not save the mute list to the client config: {}", e.toString());
        }
        refreshNowPlaying();
    }

    private void renderPlayingRow(GuiGraphics g, Font f, PlayingRow row, int index, int x, int y, int w, int h,
                                  boolean hovered, boolean selected, int mouseX, int mouseY) {
        AATheme.chip(g, x + 5, y + 5, 6, row.color);
        boolean overZone = hovered && mouseX >= x + w - 14;
        boolean overCreator = hovered && !overZone && mouseX >= x + w - 28;
        AAIcon.PERSON.draw(g, x + w - 25, y + 9, overCreator ? AATheme.DANGER_TEXT : AATheme.TEXT_MUTED);
        AAIcon.MUTE.draw(g, x + w - 11, y + 9, overZone ? AATheme.DANGER_TEXT : AATheme.TEXT_MUTED);
        AATheme.text(g, f, row.shownLabel, x + 16, y + 4, AATheme.TEXT);
        AATheme.text(g, f, row.shownDetail, x + 16, y + 14, AATheme.TEXT_MUTED);
        if (overZone) {
            muteZoneTip.showNow();
        } else if (overCreator) {
            muteCreatorTip.showNow();
        }
    }

    // ---- tick ---------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        ticks++;
        if (searchDueTick >= 0 && ticks >= searchDueTick) {
            searchDueTick = -1;
            refilter();
        }
        if (editorDueTick >= 0 && ticks >= editorDueTick) {
            openEditor();
        }
        updateEditorStatus();
        if (previewSound != null && !Minecraft.getInstance().getSoundManager().isActive(previewSound)) {
            previewSound = null;
            previewRef = null;
        }
        if (seenLibraryRevision != ClientNetState.libraryRevision()) {
            rebuildLibrary();
            if (browserTab == TAB_LIBRARY) {
                refilter();
            }
        }
        if (deleteArmedUntil >= 0 && ticks >= deleteArmedUntil) {
            disarmDelete();
        }
        if (applySentAt >= 0 && ticks - applySentAt > APPLY_TIMEOUT_TICKS) {
            // No answer: let the player try again rather than leave Apply greyed out for good.
            applySentAt = -1;
            if (applyButton != null) {
                applyButton.active = canEdit;
            }
        }
        if (burnSentAt >= 0 && ticks - burnSentAt > APPLY_TIMEOUT_TICKS) {
            burnSentAt = -1;
            if (burnButton != null) {
                burnButton.active = true;
            }
        }
        if (draftActive()) {
            draft.observe(state, ticks, mouseHeld);
        }
        refreshHistoryButtons();
        if (ticks % NOW_PLAYING_TICKS == 0) {
            refreshNowPlaying();
            unsaved = computeUnsaved();
        }
    }

    // ---- input --------------------------------------------------------------------------------------------------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (Screen.hasControlDown() && !Screen.hasAltDown() && popup() == null) {
            if (keyCode == GLFW.GLFW_KEY_Z) {
                if (Screen.hasShiftDown()) {
                    redoPressed();
                } else {
                    undoPressed();
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_Y) {
                redoPressed();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            // While the button is down, whatever changes is one gesture and so one undo step.
            mouseHeld = true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            mouseHeld = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    // ---- paint --------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (rebuildWanted) {
            rebuildWanted = false;
            rebuildWidgets();
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    protected void renderChrome(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font f = font;

        // Header bar.
        StudioLayout.Rect h = layout.header;
        AATheme.rect(g, 0, 0, h.w, h.h - 1, AATheme.RAISED);
        AATheme.rect(g, 0, 0, h.w, 1, AATheme.HILITE);
        AATheme.rect(g, 0, h.h - 1, h.w, h.h, AATheme.BORDER_DARK);
        int ty = (h.h - 8) / 2;
        AAIcon.NOTE.draw(g, 7, ty, AATheme.ACCENT);
        AATheme.text(g, f, brand, 20, ty, AATheme.TEXT);
        if (layout.title.w > 190) {
            AATheme.text(g, f, studioWord, 20 + brandWidth + 5, ty, AATheme.TEXT_MUTED);
            if (!subject.isEmpty()) {
                int sx = 20 + brandWidth + 5 + studioWidth + 8;
                AATheme.rect(g, sx - 4, ty, sx - 3, ty + 8, AATheme.BORDER_STRONG);
                AATheme.text(g, f, subject, sx, ty, AATheme.TEXT_DIM);
            }
        }

        // Source browser.
        StudioLayout.Rect b = layout.browser;
        AATheme.panel(g, b.x, b.y, b.w, b.h);
        AATheme.panelHeader(g, b.x, b.y, b.w, AATheme.TAB_H + 1);
        if (browserTab == TAB_IMPORT) {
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
        if (context.mode() == Mode.LIBRARY) {
            AAIcon.INFO.draw(g, i.x + 6, i.y + 5, AATheme.TEXT_MUTED);
            int ly = i.y + AATheme.TAB_H + 10;
            for (int n = 0; n < hintLines.size() && ly + 9 < hintBottom; n++, ly += 11) {
                AATheme.text(g, f, hintLines.get(n), i.x + 12, ly, AATheme.TEXT_DIM);
            }
        } else {
            if (!zoneSummary.isEmpty()) {
                int sx = i.right() - 6 - zoneSummaryWidth;
                AATheme.chip(g, sx - 10, i.y + 6, 6, zoneColor());
                AATheme.text(g, f, zoneSummary, sx, i.y + 5, AATheme.TEXT_DIM);
            }
            int footerY = i.bottom() - AATheme.PAD - AATheme.CTRL_H;
            AATheme.separatorH(g, i.x + 1, i.right() - 1, footerY - AATheme.PAD - 1);
            if (!readOnlyText.isEmpty()) {
                AATheme.text(g, f, readOnlyText, i.x + (i.w - readOnlyWidth) / 2, footerY + AATheme.TEXT_DY,
                        AATheme.TEXT_MUTED);
            } else if (unsaved && footerTextRight - footerTextLeft >= 10) {
                // A dot (and the word, where there is room) between Delete and Revert while there is work to save.
                boolean worded = footerTextRight - footerTextLeft > unsavedWidth + 12;
                int left = footerTextRight - (worded ? unsavedWidth + 10 : 6);
                AATheme.chip(g, left, footerY + 5, 6, AATheme.WARN);
                if (worded) {
                    AATheme.text(g, f, unsavedText, left + 10, footerY + AATheme.TEXT_DY, AATheme.TEXT_MUTED);
                }
                if (mouseX >= left && mouseX < footerTextRight && mouseY >= footerY
                        && mouseY < footerY + AATheme.CTRL_H) {
                    unsavedTip.showNow();
                }
            }
        }

        if (!layout.drawerOverlay) {
            drawDrawerChrome(g);
        }
    }

    @Override
    protected void renderOverlay(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ClipEditor e = editor;
        WaveformView view = waveform;
        if (e == null || view == null) {
            return;
        }
        float progress = e.bakeProgress();
        if (progress < 0f) {
            return;
        }
        // Baking: a bar along the bottom of the waveform and a label over it.
        Font f = font;
        int percent = Math.round(Math.min(1f, progress) * 100f);
        if (percent != bakePercent) {
            bakePercent = percent;
            bakeText.clear().sb.append(bakingLabel).append(' ').append(percent).append('%');
            bakeText.width = f.width(bakeText);
        }
        int x = view.getX() + 1, w = view.getWidth() - 2, y = view.getY() + view.getHeight() - 4;
        AATheme.rect(g, x, y, x + w, y + 3, AATheme.WELL);
        AATheme.rect(g, x, y, x + Math.round(w * Math.min(1f, progress)), y + 3, AATheme.ACCENT);
        int bw = bakeText.width + 12, bx = x + (w - bw) / 2, by = y - 18;
        AATooltip.drawBox(g, bx, by, bw, 14);
        AATheme.text(g, f, bakeText, bx + 6, by + 3, AATheme.TEXT);
    }

    /** The overlay colour the world renderer gives this zone: the spec's cyan/blue, amber, crimson. */
    private int zoneColor() {
        if (state.kind == Kind.ZONE && state.silenceZone) {
            return AATheme.ZONE_SILENCE;
        }
        if (state.kind != Kind.ZONE || state.time != TimeOfDay.ANY || state.weather != Weather.ANY
                || state.maxSkyLight < 15 || state.maxBlockLight < 15 || state.dimension != null
                || state.minConditionY != Conditions.Y_MIN || state.maxConditionY != Conditions.Y_MAX
                || state.scoreCondition != null || state.advancementCondition != null
                || (state.triggersMask & ~ZoneTrigger.WHILE_INSIDE.bit()) != 0) {
            return AATheme.ZONE_CONDITIONAL;
        }
        return state.channel == Channel.MUSIC ? AATheme.ZONE_MUSIC : AATheme.ZONE_AMBIENT;
    }

    private void drawDropZone(GuiGraphics g, Font f, StudioLayout.Rect b) {
        int x = b.x + AATheme.PAD, w = b.w - AATheme.PAD * 2;
        int y = b.y + 1 + AATheme.TAB_H + AATheme.PAD;
        int h = dropZoneHeight();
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
        int top = layout.compact ? y + 6 : y + 9;
        if (dropLine1Width <= w - 8) {
            AATheme.text(g, f, dropLine1, x + (w - dropLine1Width) / 2, top, AATheme.TEXT);
        } else {
            AAIcon.BAKE.draw(g, x + (w - AAIcon.SIZE) / 2, top, AATheme.ACCENT);
        }
        if (dropLine2Width > 0 && dropLine2Width <= w - 8) {
            AATheme.text(g, f, dropLine2, x + (w - dropLine2Width) / 2, top + 11, AATheme.TEXT_MUTED);
        }
        // Quota bar above the footer text.
        int qy = b.bottom() - AATheme.PAD - 14;
        AATheme.rect(g, x, qy, x + w, qy + 3, AATheme.WELL);
        AATheme.rect(g, x, qy, x + Math.round(w * quotaFraction), qy + 3,
                quotaFraction > 0.9f ? AATheme.WARN : AATheme.ACCENT);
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
            int live = playingRows.size();
            AATheme.rect(g, d.x + 3, d.y + 36, d.x + 13, d.y + 47, live > 0 ? AATheme.ACCENT_DIM : AATheme.RAISED);
            AATheme.text(g, f, live < 10 ? DIGITS[live] : "9+", d.x + (live < 10 ? 6 : 3), d.y + 38,
                    live > 0 ? AATheme.ACCENT_HOVER : AATheme.TEXT_MUTED);
            return;
        }
        AATheme.panelHeader(g, d.x, d.y, d.w, AATheme.TAB_H + 1);
        AAIcon.SPEAKER.draw(g, d.x + 6, d.y + 5, AATheme.TEXT_MUTED);
        AATheme.text(g, f, nowPlayingTitle, d.x + 18, d.y + 5, AATheme.TEXT);
        AATheme.text(g, f, drawerFooter, d.x + AATheme.PAD + 1, mutedHeaderY, AATheme.TEXT_MUTED);
    }

    // ---- closing ------------------------------------------------------------------------------------------------

    @Override
    public void removed() {
        super.removed();
        closed = true;
        mouseHeld = false;
        closeEditor();
        stopPreview();
        MasterVolume.saveIfChanged();
    }
}
