package net.acousticarchitect.client.dev;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import javax.annotation.Nullable;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.client.ClientSelection;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.CueSink;
import net.acousticarchitect.client.audio.AcousticMixer;
import net.acousticarchitect.client.audio.AcousticSoundInstance;
import net.acousticarchitect.client.audio.AnalogMap;
import net.acousticarchitect.client.audio.MusicDucker;
import net.acousticarchitect.client.audio.NowPlaying;
import net.acousticarchitect.client.screen.AcousticStudioScreen;
import net.acousticarchitect.client.screen.StudioOpener;
import net.acousticarchitect.client.tutorial.TutorialScreen;
import net.acousticarchitect.client.studio.AudioImporter;
import net.acousticarchitect.client.studio.ClipEditor;
import net.acousticarchitect.client.studio.ClipEditors;
import net.acousticarchitect.client.ui.AAButton;
import net.acousticarchitect.client.ui.AAScrollList;
import net.acousticarchitect.client.ui.AAScrollPane;
import net.acousticarchitect.client.ui.AATextField;
import net.acousticarchitect.audio.SyncedTimeline;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.item.AAItems;
import net.acousticarchitect.mixin.client.MusicManagerAccessor;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.c2s.DeleteBinding;
import net.acousticarchitect.network.c2s.UpsertBinding;
import net.acousticarchitect.network.c2s.UpsertZone;
import net.acousticarchitect.network.client.ClientNetState;
import net.acousticarchitect.network.s2c.EditResult;
import net.acousticarchitect.network.s2c.LibraryList;
import net.acousticarchitect.server.AcousticSavedData;
import net.acousticarchitect.server.Perms;
import net.acousticarchitect.server.ZoneRules;
import net.acousticarchitect.server.ZoneService;
import net.acousticarchitect.server.audio.AudioService;
import net.acousticarchitect.server.trigger.TriggerEvents;
import net.acousticarchitect.server.trigger.TriggerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.sounds.Musics;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev-only end-to-end run, registered only with {@code -Dacoustic_architect.e2e=<dir>} ({@code runClient -Pe2e=<dir>}).
 *
 * <p>From the title screen it creates a throwaway flat creative world and then runs a scripted single-player session
 * the way a player would: Baton clicks through {@code MultiPlayerGameMode}, zone and binding edits as the same
 * messages the Studio sends, doors and levers operated on the integrated server, the Studio screen opened through
 * {@link StudioOpener}, and the real audio back end ({@code client.studio.impl}, {@link AcousticMixer}) doing the
 * playback. State is read back from both sides (the server's {@link AcousticSavedData}, the client's
 * {@link ClientZoneCache} and {@code AcousticMixer#nowPlaying}). The script runs on its own thread and hops onto the
 * client or server thread for every read and write, with a timeout per wait. It writes {@code e2e-results.txt} and
 * screenshots into the directory, then quits. The log lines are prefixed {@code E2E:}.
 */
public final class E2eScenario {
    private static final Logger LOG = LoggerFactory.getLogger("AcousticE2E");
    private static final String OUT = System.getProperty("acoustic_architect.e2e", "");
    private static final String FIXTURES = System.getProperty("acoustic_architect.e2e.fixtures", "");
    private static final String WORLD = "aa_e2e";

    private enum Phase { TITLE, LOADING, RUNNING, DONE }

    private static Phase phase = Phase.TITLE;
    private static int idle;
    private static boolean busy;
    private static volatile int clientTicks;
    private static volatile boolean inWorld;

    private E2eScenario() {
    }

    // ---- bootstrap: title screen to a loaded world, then hand over to the script thread ----------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        clientTicks++;
        if (busy) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            switch (phase) {
                case TITLE -> {
                    if (mc.screen != null && mc.level == null && mc.getOverlay() == null && ++idle > 30) {
                        mc.options.pauseOnLostFocus = false;
                        mc.options.guiScale().set(2);
                        mc.getWindow().setWindowed(1280, 720);
                        mc.resizeDisplay();
                        phase = Phase.LOADING;
                        idle = 0;
                        createWorld(mc);
                    }
                }
                case LOADING -> {
                    if (mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null
                            && mc.player.onGround() && ++idle > 60) {
                        phase = Phase.RUNNING;
                        MinecraftForge.EVENT_BUS.register(ServerTiming.class);
                        Thread thread = new Thread(new Script(mc), "aa-e2e");
                        thread.setDaemon(true);
                        thread.start();
                    }
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            LOG.error("E2E: bootstrap failed", t);
            busy = true;
            mc.stop();
        }
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        inWorld = true;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        inWorld = false;
    }

    private static void createWorld(Minecraft mc) throws IOException {
        LevelStorageSource saves = mc.getLevelSource();
        if (saves.levelExists(WORLD)) {
            try (LevelStorageSource.LevelStorageAccess access = saves.createAccess(WORLD)) {
                access.deleteLevel();
            }
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules,
                WorldDataConfiguration.DEFAULT);
        LOG.info("E2E: creating the test world");
        busy = true; // loading a world runs the game loop from inside this call
        try {
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(0L, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
        } finally {
            busy = false;
        }
    }

    // ---- server tick timing -----------------------------------------------------------------------------------------

    /** Measures whole server ticks (start to end of the tick event pair) while a {@link Burst} is running. */
    public static final class ServerTiming {
        private static volatile Burst burst;
        private static long startNanos;

        private ServerTiming() {
        }

        @SubscribeEvent
        public static void onServerTick(TickEvent.ServerTickEvent event) {
            Burst b = burst;
            if (b == null) {
                return;
            }
            if (event.phase == TickEvent.Phase.START) {
                startNanos = System.nanoTime();
                b.work(event.getServer());
            } else if (b.ticksDone < b.ticks) {
                b.nanos += System.nanoTime() - startNanos;
                b.ticksDone++;
            }
        }
    }

    /** A run of block updates in chunks without bindings, timed over whole server ticks. */
    private static final class Burst {
        final int ticks;
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        final int x0, z0, y;
        volatile int ticksDone;
        long nanos;
        boolean stone;

        Burst(int ticks, int x0, int z0, int y) {
            this.ticks = ticks;
            this.x0 = x0;
            this.z0 = z0;
            this.y = y;
        }

        void work(MinecraftServer server) {
            ServerLevel level = server.overworld();
            BlockState state = stone ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
            for (int dx = 0; dx < 48; dx++) {
                for (int dz = 0; dz < 48; dz++) {
                    level.setBlock(cursor.set(x0 + dx, y, z0 + dz), state, 3);
                }
            }
            stone = !stone;
        }

        double msPerTick() {
            return nanos / 1.0e6 / Math.max(1, ticksDone);
        }
    }

    // ---- the script -------------------------------------------------------------------------------------------------

    private interface Step {
        void run() throws Exception;
    }

    /** Counts cues the client receives from the server, then passes them to the real mixer. */
    private static final class CountingSink implements CueSink {
        /** One cue as the client received it. */
        record Ev(UUID binding, BindingTrigger trigger, int entityId, int analog, double x, double y, double z, long nanos) {
        }

        final CueSink delegate;
        volatile int total;
        final int[] byTrigger = new int[BindingTrigger.values().length];
        volatile UUID lastBinding;
        final List<Ev> events = java.util.Collections.synchronizedList(new ArrayList<>());
        final List<UUID> stops = java.util.Collections.synchronizedList(new ArrayList<>());

        CountingSink(CueSink delegate) {
            this.delegate = delegate;
        }

        @Override
        public void fire(AcousticBinding binding, BindingTrigger trigger, double x, double y, double z, int entityId,
                         int analogPower) {
            byTrigger[trigger.ordinal()]++;
            total++;
            lastBinding = binding.id();
            events.add(new Ev(binding.id(), trigger, entityId, analogPower, x, y, z, System.nanoTime()));
            delegate.fire(binding, trigger, x, y, z, entityId, analogPower);
        }

        @Override
        public void stop(UUID bindingId) {
            stops.add(bindingId);
            delegate.stop(bindingId);
        }

        int count(BindingTrigger trigger) {
            return byTrigger[trigger.ordinal()];
        }

        /** Cues received for one binding (and trigger), oldest first. */
        List<Ev> eventsOf(UUID binding, BindingTrigger trigger) {
            List<Ev> out = new ArrayList<>();
            synchronized (events) {
                for (Ev e : events) {
                    if (e.binding().equals(binding) && e.trigger() == trigger) {
                        out.add(e);
                    }
                }
            }
            return out;
        }

        int stopsOf(UUID binding) {
            int n = 0;
            synchronized (stops) {
                for (UUID id : stops) {
                    if (id.equals(binding)) {
                        n++;
                    }
                }
            }
            return n;
        }
    }

    private static final class Script implements Runnable {
        private final Minecraft mc;
        private final E2eResults res;
        private final Path out;
        private final CountingSink sink;
        private int logLinesSeen;
        private java.util.Set<String> only;
        private E2eProgress progress;

        // world layout, filled by setUp
        private BlockPos home;
        private BlockPos doorPos;
        private BlockPos stonePos;
        private BlockPos leverPos;
        private double homeX, homeY, homeZ;
        private BlockPos zoneA, zoneB;

        // things created by steps
        private AcousticZone zone;
        private UUID zoneId;
        private UUID doorBindingId;
        private UUID redstoneBindingId;
        private String uploadedSha;
        private String bakedSha;
        private AudioSourceRef.Custom uploadedCustom;
        private long clientThreadId;

        Script(Minecraft mc) {
            this.mc = mc;
            this.out = Path.of(OUT);
            this.res = new E2eResults(out.resolve("e2e-results.txt"));
            this.sink = new CountingSink(AcousticMixer.get());
        }

        @Override
        public void run() {
            try {
                Files.createDirectories(out);
                res.line("Acoustic Architect end-to-end run, " + java.time.LocalDateTime.now());
                progress = E2eProgress.open(out, System.getProperty("acoustic_architect.e2e.fingerprint"));
                if (progress.resumed()) {
                    res.line("Resuming an interrupted run: the mod's sources and resources are unchanged since it "
                            + "stopped. Delete " + E2eProgress.FILE + " to run everything.");
                }
                clientThreadId = onClient(() -> Thread.currentThread().getId());
                logLinesSeen = readLog().size();
                step("1  world loads, network channel, ServerSettings", this::stepWorld);
                step("2  Baton selection + overlay (selection)", this::stepSelection);
                step("3  zone create via UpsertZone, sync, overlay (zone)", this::stepZoneCreate);
                step("3b zone create through the Studio screen's Create button", this::stepStudioCreate);
                step("4  zone presence: enter, duck vanilla music, leave", this::stepPresence);
                step("5  door binding: cue + vanilla sound muted", this::stepDoor);
                step("6  redstone binding: rising/falling + cooldown", this::stepRedstone);
                step("6b entity binding by UUID: hurt, death, cooldown, follow", this::stepEntityHurtDeath);
                step("6c entity aggro by rule: once per episode", this::stepEntityAggro);
                step("6d entity rule by custom name", this::stepEntityCustomName);
                step("6e entity proximity: enter, leave, re-enter", this::stepEntityProximity);
                step("6f redstone analog: comparator power to pitch/volume", this::stepAnalog);
                step("6g entity proximity by rule: type and custom name", this::stepProximityRules);
                step("6h redstone analog from a lever through dust (strength 15-N)", this::stepAnalogDust);
                step("6i entity aggro timing: zombie with real AI", this::stepAggroTiming);
                step("7  custom upload, library, editor, normalize, bake", this::stepUpload);
                step("8  Studio screen: zone, block binding, library", this::stepStudio);
                step("8b Studio entity mode: Baton on a mob, Create", this::stepStudioEntity);
                step("9  /acoustic list and quota", this::stepCommands);
                step("10 persistence: save, quit to title, reload", this::stepPersistence);
                step("12 zone reverb: EFX routing follows the zone preset", this::stepReverb);
                step("13 layered music: stems, NIGHT/DAY gain ramps, leave", this::stepLayered);
                step("14 /acoustic play and stop a block binding", this::stepPlayStop);
                step("15 /acoustic audio gc preview", this::stepAudioGc);
                step("16 zone pack: export, import at an offset", this::stepPack);
                step("17 debug HUD lines list the zone", this::stepHud);
                step("18 custom-audio subtitle text and options", this::stepSubtitles);
                step("19 tutorial: command, every chapter and step, screenshots", this::stepTutorial);
                step("20 Acoustic Speaker block: place, redstone cue, break", this::stepSpeaker);
                step("21 distance falloff: SMOOTH louder than LINEAR mid-range, silent past the distance", this::stepFalloff);
                step("22 sound cone: a block binding facing north is louder to the north than the south", this::stepCone);
                step("23 score and advancement conditions: zone and binding", this::stepServerConditions);
                step("24 datapack zones: file in datapacks/, /reload, update in place, remove", this::stepDatapackZones);
                step("25 vanilla preload: a nearby zone's static clip is decoded before entering", this::stepPreload);
                step("26 Studio Muted list: mute a zone, unmute from its row", this::stepUnmute);
                step("27 Studio playhead follows what is heard (2 s, 150 ms)", this::stepPlayhead);
                step("28 sequence binding by redstone: clip order and delays", this::stepSequenceBinding);
                step("29 scatter zone: one-shots at different points inside the box", this::stepScatterZone);
                step("30 tempo layers: stem fade starts on a bar line", this::stepTempoLayers);
                step("31 custom music disc: burn, jukebox plays it, comparator, eject and break stop it", this::stepDisc);
                step("32 sound around corners: an open doorway occludes less than a shut one", this::stepSoundAroundCorners);
                step("33 moving sound: position follows the path", this::stepMovingSound);
                step("34 doppler: approaching source has a positive velocity toward the listener", this::stepDoppler);
                step("35 echo and tone filter: zone sets the echo slot and source filter", this::stepEchoFilter);
                step("36 trigger chance: 0% never fires, 100% always fires", this::stepTriggerChance);
                step("37 zone groups: /acoustic group off silences, on restores", this::stepGroups);
                step("38 world events: thunder start fires a world binding", this::stepWorldEvents);
                step("39 shared editing: an editor can edit, a stranger cannot", this::stepSharedEditing);
                step("40 synced playback: start offset matches the shared timeline", this::stepSyncedPlayback);
                step("41 Studio wave J controls: set chance, route, echo, group, synced start and apply", this::stepStudioWaveJ);
                step("11 mandate verify: 200 zones + 200 bindings", this::stepPerf);
                if (res.failed() == 0) {
                    progress.finished(); // everything passed: the next run is a full one
                } else {
                    // keep the progress: rerunning unchanged code skips what passed and retries only what failed
                    res.line("Kept " + E2eProgress.FILE + ": a rerun with unchanged sources retries only the failed steps.");
                }
            } catch (Throwable t) {
                LOG.error("E2E: script crashed", t);
                res.line("SCRIPT CRASHED: " + t);
            } finally {
                res.finish();
                mc.execute(mc::stop);
            }
        }

        // ---- plumbing ---------------------------------------------------------------------------------------------

        /**
         * Dev aid: when {@code <out>/only.txt} exists, only the steps whose number it lists (one per line, such as
         * {@code 19}) run; the rest are skipped. For iterating on one screen without the whole scenario.
         */
        private java.util.Set<String> onlySteps() {
            if (only == null) {
                only = new java.util.HashSet<>();
                try {
                    Path file = out.resolve("only.txt");
                    if (Files.isRegularFile(file)) {
                        for (String line : Files.readAllLines(file)) {
                            if (!line.isBlank()) {
                                only.add(line.trim());
                            }
                        }
                    }
                } catch (IOException e) {
                    LOG.warn("E2E: only.txt could not be read", e);
                }
            }
            return only;
        }

        /**
         * Steps 2 to 10 build on each other (the zone, bindings and uploads of one are used by the next), so a resumed
         * run skips them only when all of them passed. Step 1 lays out the world and always runs; the others stand
         * alone.
         */
        private static final java.util.Set<String> CHAINED = java.util.Set.of("2", "3", "3b", "4", "5", "6", "6b",
                "6c", "6d", "6e", "6f", "6g", "6h", "6i", "7", "8", "8b", "9", "10");

        private boolean skipOnResume(String number) {
            if (!progress.resumed() || number.equals("1") || !progress.passed(number)) {
                return false;
            }
            if (CHAINED.contains(number)) {
                for (String chained : CHAINED) {
                    if (!progress.passed(chained)) {
                        return false;
                    }
                }
            }
            return true;
        }

        private void step(String name, Step step) {
            String number = name.substring(0, name.indexOf(' '));
            if (!onlySteps().isEmpty() && !onlySteps().contains(number)) {
                res.line("---- skipped (only.txt): " + name);
                return;
            }
            if (skipOnResume(number)) {
                res.carried(name, progress.passLine(number));
                return;
            }
            long t0 = System.nanoTime();
            res.line("---- " + name);
            try {
                step.run();
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                res.pass(name, ms);
                progress.recordPass(number, "PASS  " + name + "  (" + ms + " ms)");
            } catch (Throwable t) {
                LOG.error("E2E: step failed: {}", name, t);
                try {
                    Thread.sleep(500); // let the log flush, then skip this failure's own stack trace for the next step
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                logLinesSeen = readLog().size();
                res.fail(name, String.valueOf(t.getMessage() != null ? t.getMessage() : t), (System.nanoTime() - t0) / 1_000_000L);
            }
        }

        private void info(String text) {
            res.line("     " + text);
        }

        private static void check(boolean ok, String message) {
            if (!ok) {
                throw new AssertionError(message);
            }
        }

        private <T> T onClient(Supplier<T> task) throws Exception {
            return mc.submit(task).get(30, TimeUnit.SECONDS);
        }

        private void onClientRun(Runnable task) throws Exception {
            onClient(() -> {
                task.run();
                return null;
            });
        }

        @Nullable
        private IntegratedServer server() throws Exception {
            return onClient(mc::getSingleplayerServer);
        }

        private <T> T onServer(Function<MinecraftServer, T> task) throws Exception {
            IntegratedServer server = server();
            check(server != null, "no integrated server");
            return server.submit(() -> task.apply(server)).get(30, TimeUnit.SECONDS);
        }

        private static ServerPlayer player(MinecraftServer server) {
            return server.getPlayerList().getPlayers().get(0);
        }

        /** Polls a client-thread condition every 10 ms; returns the wait in milliseconds. */
        private long waitClient(String what, long timeoutMs, Supplier<Boolean> cond) throws Exception {
            long t0 = System.nanoTime();
            while (true) {
                if (Boolean.TRUE.equals(onClient(cond))) {
                    return (System.nanoTime() - t0) / 1_000_000L;
                }
                if ((System.nanoTime() - t0) / 1_000_000L > timeoutMs) {
                    throw new AssertionError("timed out after " + timeoutMs + " ms waiting for " + what);
                }
                Thread.sleep(10);
            }
        }

        private long waitServer(String what, long timeoutMs, Function<MinecraftServer, Boolean> cond) throws Exception {
            long t0 = System.nanoTime();
            while (true) {
                if (Boolean.TRUE.equals(onServer(cond))) {
                    return (System.nanoTime() - t0) / 1_000_000L;
                }
                if ((System.nanoTime() - t0) / 1_000_000L > timeoutMs) {
                    throw new AssertionError("timed out after " + timeoutMs + " ms waiting for " + what);
                }
                Thread.sleep(10);
            }
        }

        private void waitTicks(int n) throws InterruptedException {
            int target = clientTicks + n;
            long t0 = System.nanoTime();
            while (clientTicks < target) {
                Thread.sleep(5);
                if ((System.nanoTime() - t0) / 1_000_000L > 60_000L) {
                    throw new IllegalStateException("client is not ticking");
                }
            }
        }

        private void teleport(double x, double y, double z, float yaw, float pitch) throws Exception {
            onServer(server -> {
                ServerPlayer p = player(server);
                p.teleportTo(server.overworld(), x, y, z, yaw, pitch);
                return null;
            });
            waitClient("the client to arrive at " + (int) x + "," + (int) z, 10_000, () -> mc.player != null
                    && mc.player.distanceToSqr(x, y, z) < 4.0);
        }

        private List<NowPlaying> nowPlaying() throws Exception {
            return onClient(() -> AcousticMixer.get().nowPlaying());
        }

        private static boolean playing(List<NowPlaying> list, String label) {
            for (NowPlaying p : list) {
                if (p.label().equals(label)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean playingAndAudible(List<NowPlaying> list, String label) {
            for (NowPlaying p : list) {
                if (p.label().equals(label) && !p.fadingOut()) {
                    return true;
                }
            }
            return false;
        }

        private EditResult sendEdit(java.util.function.IntFunction<Object> factory) throws Exception {
            CompletableFuture<EditResult> reply = new CompletableFuture<>();
            onClientRun(() -> {
                int id = ClientNetState.newRequest(reply::complete);
                AANetwork.sendToServer(factory.apply(id));
            });
            return reply.get(10, TimeUnit.SECONDS);
        }

        private void shot(String name) throws Exception {
            File dir = out.toFile();
            String file = name + ".png";
            CompletableFuture<Void> done = new CompletableFuture<>();
            waitTicks(4);
            onClientRun(() -> Screenshot.grab(dir, file, mc.getMainRenderTarget(), message -> {
                try {
                    Path written = dir.toPath().resolve(Screenshot.SCREENSHOT_DIR).resolve(file);
                    Files.move(written, dir.toPath().resolve(file), StandardCopyOption.REPLACE_EXISTING);
                    done.complete(null);
                } catch (IOException e) {
                    done.completeExceptionally(e);
                }
            }));
            done.get(30, TimeUnit.SECONDS);
            info("screenshot " + file);
        }

        private List<String> readLog() {
            try {
                Path log = mc.gameDirectory.toPath().resolve("logs").resolve("latest.log");
                return Files.readAllLines(log, java.nio.charset.StandardCharsets.ISO_8859_1);
            } catch (IOException e) {
                return List.of();
            }
        }

        /** New ERROR/FATAL lines or stack traces in latest.log since the last call; returns them. */
        private List<String> newLogProblems() {
            List<String> lines = readLog();
            List<String> bad = new ArrayList<>();
            boolean ignoring = false;
            for (int i = Math.min(logLinesSeen, lines.size()); i < lines.size(); i++) {
                String line = lines.get(i);
                boolean problem = line.contains("/ERROR]") || line.contains("/FATAL]") || line.contains("Exception")
                        || line.startsWith("\tat ");
                if (!problem) {
                    ignoring = false;
                    continue;
                }
                if (line.contains("AcousticE2E") || line.contains("Realms")) {
                    ignoring = true; // this run's own step failures, and the unrelated Realms check
                }
                if (!ignoring) {
                    bad.add(line);
                }
            }
            logLinesSeen = lines.size();
            return bad;
        }

        private void checkLogClean(String where) {
            List<String> bad = newLogProblems();
            if (!bad.isEmpty()) {
                for (int i = 0; i < Math.min(8, bad.size()); i++) {
                    info("log: " + bad.get(i));
                }
                throw new AssertionError(bad.size() + " error/exception line(s) in the log during " + where);
            }
        }

        private Path audioDir() throws Exception {
            return onServer(server -> server.getWorldPath(LevelResource.ROOT).resolve("acoustic_architect")
                    .resolve("audio"));
        }

        // ---- step 1: world, channel, settings -----------------------------------------------------------------------

        private void stepWorld() throws Exception {
            check(inWorld || onClient(() -> mc.level != null), "no world");
            boolean channel = onClient(() -> mc.getConnection() != null
                    && AANetwork.CHANNEL.isRemotePresent(mc.getConnection().getConnection()));
            check(channel, "the acoustic_architect network channel is not present on the connection");
            waitClient("ServerSettings", 10_000, () -> ClientNetState.settings().maxZoneVolume() > 0);
            var s = onClient(ClientNetState::settings);
            info("ServerSettings: " + s);
            check(!s.allowCustomUploads(), "uploads should be off by default");
            check(ClipEditors.isInstalled(), "the real Studio audio provider is not installed");
            info("Studio audio provider: " + onClient(() -> ClipEditors.importer().getClass().getName()));
            check(!onClient(() -> ClipEditors.importer().uploadsAllowed()), "importer should report uploads off");
            // Count cues the server sends, in front of the real mixer.
            onClientRun(() -> CueSink.install(sink));
            // World furniture: a Baton, noon, a door, a stone block with a lever.
            IntegratedServer server = server();
            home = onClient(() -> mc.player.blockPosition());
            Vec3 at = onClient(() -> mc.player.position());
            homeX = at.x;
            homeY = at.y;
            homeZ = at.z;
            doorPos = home.offset(3, 0, 2);
            stonePos = home.offset(-4, 0, 3);
            leverPos = stonePos.east();
            zoneA = home.offset(20, -1, -6);
            zoneB = home.offset(34, 6, 6);
            onClientRun(() -> mc.getTutorial().setStep(TutorialSteps.NONE));
            onServer(sv -> {
                ServerPlayer p = player(sv);
                ServerLevel level = p.serverLevel();
                p.getInventory().setItem(p.getInventory().selected, new net.minecraft.world.item.ItemStack(AAItems.TUNING_BATON.get()));
                level.setDayTime(6000L);
                level.setBlock(doorPos, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 18);
                level.setBlock(doorPos.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 18);
                level.setBlock(stonePos, Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(leverPos, Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), 3);
                return null;
            });
            check(server != null, "no integrated server");
            waitClient("the baton in hand", 5_000, () -> mc.player.getMainHandItem().is(AAItems.TUNING_BATON.get()));
            info("home " + home + ", door " + doorPos + ", stone " + stonePos + ", lever " + leverPos);
        }

        // ---- step 2: Baton selection ------------------------------------------------------------------------------------

        private void stepSelection() throws Exception {
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            BlockPos a = zoneA;
            BlockPos b = zoneB;
            onClientRun(ClientSelection::clearAll);
            // Left-click: the real client code path (gameMode -> Forge LeftClickBlock event -> BatonEvents).
            onClientRun(() -> mc.gameMode.startDestroyBlock(a, Direction.UP));
            check(onClient(() -> a.equals(ClientSelection.posA())), "PosA was not set by the Baton left-click");
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(b), Direction.UP, b, false);
            onClientRun(() -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit));
            check(onClient(() -> b.equals(ClientSelection.posB())), "PosB was not set by the Baton right-click");
            check(onClient(ClientSelection::hasBox), "selection has no box");
            info("selection A=" + a + " B=" + b);
            waitTicks(10);
            check(onClient(() -> mc.player.getMainHandItem().is(AAItems.TUNING_BATON.get())), "Baton not held");
            shot("overlay_selection");
            checkLogClean("the overlay frames");
        }

        // ---- step 3: zone create ----------------------------------------------------------------------------------------

        private AcousticZone buildZone(String label, BlockPos a, BlockPos b) throws Exception {
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            long rate = 44_100L;
            ClipRange range = new ClipRange(2 * rate, 6 * rate, 3 * rate, 0f, 0);
            SoundCueProfile cue = new SoundCueProfile("E2E loop", List.of(new CueClip(
                    new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:music.creative")), range)),
                    PlaybackMode.LOOP, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
            return AcousticZone.create(owner, name, new ZoneShape.Box(a, b)).withLabel(label).withChannel(Channel.MUSIC)
                    .withFades(500, 500).withCue(cue);
        }

        private void stepZoneCreate() throws Exception {
            AcousticZone z = buildZone("E2E Music", zoneA, zoneB);
            long t0 = System.nanoTime();
            EditResult result = sendEdit(id -> new UpsertZone(id, z));
            long replyMs = (System.nanoTime() - t0) / 1_000_000L;
            check(result.success(), "server refused the zone: " + result.translationKey() + " " + result.args());
            zone = z;
            zoneId = z.id();
            long serverMs = waitServer("the zone in AcousticSavedData", 5_000,
                    sv -> AcousticSavedData.get(sv.overworld()).getZone(zoneId) != null);
            AcousticZone saved = onServer(sv -> AcousticSavedData.get(sv.overworld()).getZone(zoneId));
            check(saved.channel() == Channel.MUSIC && saved.cue().mode() == PlaybackMode.LOOP, "saved zone differs: " + saved);
            ClipRange savedRange = saved.cue().clips().get(0).range();
            check(savedRange.loopStartSample() == 3 * 44_100L && savedRange.endSample() == 6 * 44_100L,
                    "clip range changed on the server: " + savedRange);
            long clientMs = waitClient("the zone in ClientZoneCache", 5_000, () -> ClientZoneCache.get().zone(zoneId) != null);
            info("EditResult after " + replyMs + " ms, in server data after " + serverMs + " ms, in client cache after "
                    + clientMs + " ms");
            onClientRun(() -> {
                ClientSelection.clearAll();
                ClientSelection.selectZone(zoneId);
            });
            waitTicks(10);
            shot("overlay_zone");
            checkLogClean("zone creation and overlay");
        }

        private void stepStudioCreate() throws Exception {
            BlockPos a = home.offset(-30, -1, -10);
            BlockPos b = home.offset(-18, 5, 2);
            int before = onServer(sv -> AcousticSavedData.get(sv.overworld()).zones().size());
            onClientRun(() -> {
                ClientSelection.clearAll();
                ClientSelection.setPosA(a);
                ClientSelection.setPosB(b);
                StudioOpener.openFromAir();
            });
            check(onClient(() -> mc.screen instanceof AcousticStudioScreen), "the Studio did not open from the selection");
            waitTicks(10);
            onClientRun(() -> {
                AATextField field = find(mc.screen.children(), AATextField.class, f -> f.getX() < mc.screen.width / 3);
                check(field != null, "no search box");
                field.setValue("music_disc.cat");
            });
            waitTicks(12);
            onClientRun(this::clickFirstBrowserRow);
            waitTicks(12);
            onClientRun(() -> {
                var button = find(mc.screen.children(), AAButton.class, btn -> btn.getMessage().getContents()
                        instanceof TranslatableContents c && c.getKey().equals("screen.acoustic_architect.inspector.create"));
                check(button != null, "no Create button");
                click(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
            });
            long ms = waitServer("the Studio-created zone on the server", 8_000,
                    sv -> AcousticSavedData.get(sv.overworld()).zones().size() == before + 1);
            info("Studio Create button: zone appeared on the server after " + ms + " ms");
            onClientRun(() -> mc.setScreen(null));
            onClientRun(ClientSelection::clearAll);
            checkLogClean("the Studio create flow");
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        private void clickFirstBrowserRow() {
            AAScrollList list = find(mc.screen.children(), AAScrollList.class, l -> l.getX() < mc.screen.width / 3);
            check(list != null, "no source list");
            click(list.getX() + 60.0, list.getY() + 9.0);
        }

        private void click(double x, double y) {
            Screen screen = mc.screen;
            screen.mouseClicked(x, y, 0);
            screen.mouseReleased(x, y, 0);
        }

        @Nullable
        private static <T extends GuiEventListener> T find(List<? extends GuiEventListener> in, Class<T> type,
                                                           Predicate<T> test) {
            for (GuiEventListener child : in) {
                if (type.isInstance(child) && test.test(type.cast(child))) {
                    return type.cast(child);
                }
                if (child instanceof AAScrollPane pane) {
                    T inside = find(pane.children(), type, test);
                    if (inside != null) {
                        return inside;
                    }
                }
            }
            return null;
        }

        // ---- step 4: presence --------------------------------------------------------------------------------------------

        private void stepPresence() throws Exception {
            check(!playing(nowPlaying(), "E2E Music"), "zone playing before entering it");
            // Vanilla music first, so there is something to duck.
            onClientRun(() -> mc.getMusicManager().startPlaying(Musics.CREATIVE));
            long musicMs = waitClient("vanilla music to start", 15_000, () -> ((MusicManagerAccessor) mc.getMusicManager())
                    .acoustic_architect$getCurrentMusic() != null);
            info("vanilla music started after " + musicMs + " ms");
            double cx = (zoneA.getX() + zoneB.getX() + 1) / 2.0;
            long tEnter = System.nanoTime();
            teleport(cx, homeY, homeZ + 0.5, -90f, 0f);
            long arrivedMs = (System.nanoTime() - tEnter) / 1_000_000L;
            long playMs = waitClient("the zone in nowPlaying", 6_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Music"));
            info("teleport arrived after " + arrivedMs + " ms; zone in nowPlaying " + playMs + " ms after arrival");
            check(playMs < 3_000, "zone took " + playMs + " ms to start (limit 3000 ms after arrival)");
            long duckMs = waitClient("vanilla music to be ducked and stopped", 10_000, () -> ((MusicManagerAccessor) mc.getMusicManager())
                    .acoustic_architect$getCurrentMusic() == null);
            info("vanilla music stopped " + duckMs + " ms after the zone began (duck ramp is 40 ticks = 2000 ms)");
            check(onClient(() -> MusicDucker.get().state().blocksNewMusic()), "new vanilla music is not blocked inside the zone");
            info("duck state: gain=" + onClient(() -> MusicDucker.get().state().gain()) + " blocksNewMusic=true");
            // Try to force new vanilla music: it must stay blocked while we are inside.
            onClientRun(() -> mc.getMusicManager().startPlaying(Musics.CREATIVE));
            waitTicks(60);
            info("after startPlaying inside the zone, vanilla music playing: " + onClient(() -> ((MusicManagerAccessor) mc.getMusicManager())
                    .acoustic_architect$getCurrentMusic() != null));
            waitTicks(40);
            check(playingAndAudible(nowPlaying(), "E2E Music"), "zone stopped playing while the player stood inside");
            // Loop check: stay long enough for the 4 s range to wrap at least once.
            Thread.sleep(6_000);
            check(playingAndAudible(nowPlaying(), "E2E Music"), "zone music not playing after the loop should have wrapped");
            info("zone music still playing after 6 s (clip range is 4 s, loop wrapped)");
            long tLeave = System.nanoTime();
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            long gone = waitClient("the zone to leave nowPlaying", 8_000, () -> !playing(AcousticMixer.get().nowPlaying(), "E2E Music"));
            info("left the zone: gone from nowPlaying " + gone + " ms after arrival (teleport took "
                    + (System.nanoTime() - tLeave) / 1_000_000L + " ms total; fadeOut is 500 ms)");
            long released = waitClient("vanilla music to be allowed again", 8_000, () -> !MusicDucker.get().state().blocksNewMusic());
            info("vanilla music unblocked " + released + " ms after leaving");
            checkLogClean("zone presence");
        }

        // ---- step 5: door -----------------------------------------------------------------------------------------------

        private AcousticBinding doorBinding() throws Exception {
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            SoundCueProfile cue = new SoundCueProfile("E2E bell", List.of(new CueClip(
                    new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:block.note_block.bell")), ClipRange.FULL)),
                    PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
            return AcousticBinding.create(owner, name, new BindingTarget.Block(doorPos.asLong()),
                    BindingTrigger.BLOCK_OPEN.bit()).withLabel("E2E Door").withCue(cue).withMuteVanillaSound(true);
        }

        private void stepDoor() throws Exception {
            AcousticBinding binding = doorBinding();
            doorBindingId = binding.id();
            EditResult result = sendEdit(id -> new UpsertBinding(id, binding));
            check(result.success(), "server refused the binding: " + result.translationKey() + " " + result.args());
            waitServer("the binding in AcousticSavedData", 5_000, sv -> AcousticSavedData.get(sv.overworld()).getBinding(doorBindingId) != null);
            waitClient("the binding in ClientZoneCache", 5_000, () -> ClientZoneCache.get().bindings().at(doorPos.asLong()) != null);
            long cancelBefore = onClient(ClientZoneCache::muteCancellations);
            int cuesBefore = sink.total;
            // Open the door through the server, as a use-on would (null entity so the sound reaches this client too).
            long t0 = System.nanoTime();
            onServer(sv -> {
                ServerLevel level = sv.overworld();
                BlockState state = level.getBlockState(doorPos);
                ((DoorBlock) state.getBlock()).setOpen(null, level, state, doorPos, true);
                return null;
            });
            // The cue is one short bell; poll every 10 ms for it showing up in nowPlaying.
            boolean[] seen = new boolean[1];
            long deadline = System.nanoTime() + 3_000_000_000L;
            while (System.nanoTime() < deadline && !(seen[0] && sink.count(BindingTrigger.BLOCK_OPEN) > 0)) {
                if (playing(nowPlaying(), "E2E Door")) {
                    seen[0] = true;
                }
                Thread.sleep(10);
            }
            long cueMs = (System.nanoTime() - t0) / 1_000_000L;
            check(sink.count(BindingTrigger.BLOCK_OPEN) >= 1, "client never received PlayBindingCue for BLOCK_OPEN");
            check(sink.total == cuesBefore + 1, "expected exactly one cue, got " + (sink.total - cuesBefore));
            check(seen[0], "the door cue never showed in nowPlaying (static one-shot path)");
            info("PlayBindingCue received and playing within " + cueMs + " ms of setOpen");
            Thread.sleep(300);
            long cancelled = onClient(ClientZoneCache::muteCancellations) - cancelBefore;
            info("vanilla sounds cancelled by the mute mixin after open: " + cancelled);
            check(cancelled >= 1, "the vanilla door sound was not cancelled (0 cancellations)");
            // Closing is not a trigger of this binding, but its sound is still muted (mute belongs to the block).
            onServer(sv -> {
                ServerLevel level = sv.overworld();
                BlockState state = level.getBlockState(doorPos);
                ((DoorBlock) state.getBlock()).setOpen(null, level, state, doorPos, false);
                return null;
            });
            Thread.sleep(500);
            long cancelledAll = onClient(ClientZoneCache::muteCancellations) - cancelBefore;
            info("cancellations after open+close: " + cancelledAll + "; cues received: " + (sink.total - cuesBefore));
            check(cancelledAll >= 2, "the close sound was not cancelled either (" + cancelledAll + ")");
            check(sink.total == cuesBefore + 1, "closing the door fired a cue it has no trigger for");
            checkLogClean("the door binding");
        }

        // ---- step 6: redstone ---------------------------------------------------------------------------------------------

        private void stepRedstone() throws Exception {
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            SoundCueProfile cue = new SoundCueProfile("E2E click", List.of(new CueClip(
                    new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:block.note_block.hat")), ClipRange.FULL)),
                    PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 40, 0, 0, AnalogMapping.NONE);
            AcousticBinding binding = AcousticBinding.create(owner, name, new BindingTarget.Block(stonePos.asLong()),
                    BindingTrigger.REDSTONE_RISING.bit() | BindingTrigger.REDSTONE_FALLING.bit())
                    .withLabel("E2E Redstone").withCue(cue);
            redstoneBindingId = binding.id();
            EditResult result = sendEdit(id -> new UpsertBinding(id, binding));
            check(result.success(), "server refused the binding: " + result.translationKey() + " " + result.args());
            waitClient("the binding in ClientZoneCache", 5_000, () -> ClientZoneCache.get().bindings().at(stonePos.asLong()) != null);
            int rising0 = sink.count(BindingTrigger.REDSTONE_RISING);
            int falling0 = sink.count(BindingTrigger.REDSTONE_FALLING);
            // 1) lever on: rising fires.
            pull();
            waitCue(BindingTrigger.REDSTONE_RISING, rising0 + 1, "REDSTONE_RISING after the lever went on");
            // 2) lever off 10 ticks later: each trigger cools down on its own, so the falling edge still fires.
            Thread.sleep(500);
            pull();
            waitCue(BindingTrigger.REDSTONE_FALLING, falling0 + 1, "REDSTONE_FALLING right after a rising edge");
            info("falling edge 10 ticks after the rising edge fired: cooldowns are per trigger");
            // 3) lever on again inside the rising edge's 40-tick cooldown: suppressed.
            Thread.sleep(300);
            pull();
            Thread.sleep(700);
            check(sink.count(BindingTrigger.REDSTONE_RISING) == rising0 + 1,
                    "REDSTONE_RISING fired inside its cooldown (" + (sink.count(BindingTrigger.REDSTONE_RISING) - rising0) + ")");
            info("second rising edge inside its 40-tick cooldown was suppressed");
            // 4) after the cooldowns: off (falling), then on (rising) again.
            Thread.sleep(2_500);
            pull();
            waitCue(BindingTrigger.REDSTONE_FALLING, falling0 + 2, "REDSTONE_FALLING after the cooldown");
            Thread.sleep(2_500);
            pull();
            waitCue(BindingTrigger.REDSTONE_RISING, rising0 + 2, "second REDSTONE_RISING after the cooldown");
            Thread.sleep(300);
            pull();
            info("rising=" + (sink.count(BindingTrigger.REDSTONE_RISING) - rising0) + " falling="
                    + (sink.count(BindingTrigger.REDSTONE_FALLING) - falling0));
            checkLogClean("the redstone binding");
        }

        private void pull() throws Exception {
            onServer(sv -> {
                ServerLevel level = sv.overworld();
                BlockState state = level.getBlockState(leverPos);
                ((LeverBlock) state.getBlock()).pull(state, level, leverPos);
                return null;
            });
        }

        private void waitCue(BindingTrigger trigger, int atLeast, String what) throws Exception {
            long t0 = System.nanoTime();
            while (sink.count(trigger) < atLeast) {
                if ((System.nanoTime() - t0) > 3_000_000_000L) {
                    throw new AssertionError("no cue for " + what);
                }
                Thread.sleep(10);
            }
            info(what + ": cue after " + (System.nanoTime() - t0) / 1_000_000L + " ms");
        }

        // ---- steps 6b-6f, 8b: entity bindings, analog redstone, Studio entity mode ---------------------------------------

        private static final ClipRange MUSIC_4S = new ClipRange(0L, 4 * 44_100L, 0L, 0f, 0);
        private static final String MUSIC = "minecraft:music.creative";
        private static final String BELL = "minecraft:block.note_block.bell";

        private record Spawned(UUID uuid, int id) {
        }

        /** What one playing sound of a binding looks like on the client right now. */
        private record Inst(int identity, float pitch, float volume, double x, double y, double z, boolean relative,
                            boolean fading) {
            double distanceTo(Vec3 p) {
                double dx = x - p.x, dy = y - p.y, dz = z - p.z;
                return Math.sqrt(dx * dx + dy * dy + dz * dz);
            }
        }

        private java.lang.reflect.Field liveField;

        private AcousticBinding binding(String label, BindingTarget target, int mask, PlaybackMode mode, String sound,
                                        ClipRange range, int cooldownTicks, AnalogMapping analog) throws Exception {
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            SoundCueProfile cue = new SoundCueProfile(label, List.of(new CueClip(
                    new AudioSourceRef.Vanilla(CoreCodec.parseId(sound)), range)),
                    mode, 1f, 1f, 0f, 0f, cooldownTicks, 0, 0, analog);
            return AcousticBinding.create(owner, name, target, mask).withLabel(label).withCue(cue);
        }

        private void upsert(AcousticBinding b) throws Exception {
            EditResult result = sendEdit(id -> new UpsertBinding(id, b));
            check(result.success(), "server refused binding '" + b.label() + "': " + result.translationKey() + " " + result.args());
        }

        private void deleteBinding(UUID id) throws Exception {
            EditResult result = sendEdit(req -> new DeleteBinding(req, id));
            check(result.success(), "server refused to delete binding " + id + ": " + result.translationKey());
        }

        private Spawned spawn(EntityType<?> type, double x, double y, double z, @Nullable String name, boolean noAi)
                throws Exception {
            Spawned s = onServer(sv -> {
                ServerLevel level = sv.overworld();
                Mob mob = (Mob) type.create(level);
                mob.moveTo(x, y, z, 0f, 0f);
                mob.setNoAi(noAi);
                mob.setSilent(true);
                mob.setPersistenceRequired();
                if (name != null) {
                    mob.setCustomName(Component.literal(name));
                }
                level.addFreshEntity(mob);
                return new Spawned(mob.getUUID(), mob.getId());
            });
            waitClient("the " + type.getDescriptionId() + " on the client", 8_000,
                    () -> mc.level != null && mc.level.getEntity(s.id()) != null);
            return s;
        }

        private boolean hurtMob(UUID uuid, float amount) throws Exception {
            return onServer(sv -> {
                Entity e = sv.overworld().getEntity(uuid);
                return e != null && e.hurt(e.damageSources().playerAttack(player(sv)), amount);
            });
        }

        private void moveMob(UUID uuid, double x, double y, double z) throws Exception {
            onServer(sv -> {
                Entity e = sv.overworld().getEntity(uuid);
                check(e != null, "mob to move is gone");
                e.moveTo(x, y, z, 0f, 0f);
                return null;
            });
        }

        private void discardMob(UUID uuid) throws Exception {
            onServer(sv -> {
                Entity e = sv.overworld().getEntity(uuid);
                if (e != null) {
                    e.discard();
                }
                return null;
            });
        }

        @Nullable
        private Vec3 clientEntityPos(int entityId) {
            Entity e = mc.level == null ? null : mc.level.getEntity(entityId);
            return e == null ? null : new Vec3(e.getX(), e.getY(0.5), e.getZ());
        }

        /** Client thread only. */
        @SuppressWarnings("unchecked")
        private List<Inst> snapshotLive(UUID sourceId) {
            try {
                if (liveField == null) {
                    liveField = AcousticMixer.class.getDeclaredField("live");
                    liveField.setAccessible(true);
                }
                ObjectArrayList<AcousticSoundInstance> live = (ObjectArrayList<AcousticSoundInstance>) liveField.get(AcousticMixer.get());
                List<Inst> out = new ArrayList<>();
                for (int i = 0; i < live.size(); i++) {
                    AcousticSoundInstance inst = live.get(i);
                    if (inst.source().id().equals(sourceId)) {
                        out.add(new Inst(System.identityHashCode(inst), inst.getPitch(), inst.getVolume(), inst.getX(),
                                inst.getY(), inst.getZ(), inst.isRelative(), inst.isFadingOut()));
                    }
                }
                return out;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        private List<Inst> liveFor(UUID sourceId) throws Exception {
            return onClient(() -> snapshotLive(sourceId));
        }

        /** Waits until the client has received at least {@code atLeast} cues of the trigger for this binding. */
        private long waitCueFor(UUID binding, BindingTrigger trigger, int atLeast, String what, long timeoutMs)
                throws Exception {
            long t0 = System.nanoTime();
            while (sink.eventsOf(binding, trigger).size() < atLeast) {
                if ((System.nanoTime() - t0) / 1_000_000L > timeoutMs) {
                    throw new AssertionError("no " + trigger + " cue (" + what + ") after " + timeoutMs + " ms; have "
                            + sink.eventsOf(binding, trigger).size() + ", want " + atLeast);
                }
                Thread.sleep(10);
            }
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            info(what + ": " + trigger + " cue #" + sink.eventsOf(binding, trigger).size() + " after " + ms + " ms");
            return ms;
        }

        private int cues(UUID binding, BindingTrigger trigger) {
            return sink.eventsOf(binding, trigger).size();
        }

        // ---- step 6b: UUID-bound entity -----------------------------------------------------------------------------------

        private void stepEntityHurtDeath() throws Exception {
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            Spawned pig = spawn(EntityType.PIG, homeX + 13, homeY, homeZ + 3, null, true);
            Spawned bystander = spawn(EntityType.PIG, homeX + 13, homeY, homeZ + 6, null, true);
            AcousticBinding hurtB = binding("E2E Hurt", new BindingTarget.Entity(pig.uuid()),
                    BindingTrigger.ENTITY_HURT.bit(), PlaybackMode.ONE_SHOT, MUSIC, MUSIC_4S, 60, AnalogMapping.NONE);
            AcousticBinding deathB = binding("E2E Death", new BindingTarget.Entity(pig.uuid()),
                    BindingTrigger.ENTITY_DEATH.bit(), PlaybackMode.ONE_SHOT, MUSIC, MUSIC_4S, 0, AnalogMapping.NONE);
            // One binding with both triggers and a cooldown: the killing blow's hurt must not hold back its death cue.
            AcousticBinding bothB = binding("E2E Both", new BindingTarget.Entity(pig.uuid()),
                    BindingTrigger.ENTITY_HURT.bit() | BindingTrigger.ENTITY_DEATH.bit(), PlaybackMode.ONE_SHOT, MUSIC,
                    MUSIC_4S, 60, AnalogMapping.NONE);
            upsert(hurtB);
            upsert(deathB);
            upsert(bothB);
            waitClient("the three entity bindings in the client cache", 5_000, () -> {
                AcousticBinding[] on = ClientZoneCache.get().bindings().forEntity(pig.uuid());
                return on != null && on.length == 3;
            });
            check(onServer(sv -> AcousticSavedData.get(sv.overworld()).bindings().forEntity(pig.uuid()).length == 3),
                    "server does not hold the three entity bindings");
            try {
                // A different mob is hurt: nothing may fire.
                int total0 = sink.total;
                check(hurtMob(bystander.uuid(), 1f), "the bystander pig could not be hurt");
                Thread.sleep(600);
                check(sink.total == total0, "hurting an unbound pig fired " + (sink.total - total0) + " cue(s)");
                info("an unbound pig was hurt: no cue");

                // 1) hurt: exactly one cue, with the entity id, playing positionally on the pig.
                long t0 = System.nanoTime();
                check(hurtMob(pig.uuid(), 1f), "the pig could not be hurt");
                waitCueFor(hurtB.id(), BindingTrigger.ENTITY_HURT, 1, "hurt", 3_000);
                Thread.sleep(400);
                check(cues(hurtB.id(), BindingTrigger.ENTITY_HURT) == 1,
                        "expected exactly one HURT cue, got " + cues(hurtB.id(), BindingTrigger.ENTITY_HURT));
                check(cues(deathB.id(), BindingTrigger.ENTITY_DEATH) == 0, "a death cue fired on a hurt");
                CountingSink.Ev ev = sink.eventsOf(hurtB.id(), BindingTrigger.ENTITY_HURT).get(0);
                check(ev.entityId() == pig.id(), "HURT cue carries entity id " + ev.entityId() + ", the pig is " + pig.id());
                waitClient("the hurt sound in nowPlaying", 3_000,
                        () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Hurt"));
                List<Inst> insts = liveFor(hurtB.id());
                check(insts.size() == 1, "expected one hurt sound instance, got " + insts.size());
                check(!insts.get(0).relative(), "the hurt sound is not positional");
                Vec3 at = onClient(() -> clientEntityPos(pig.id()));
                info(String.format("hurt sound is at (%.1f, %.1f, %.1f), the pig at (%.1f, %.1f, %.1f)", insts.get(0).x(),
                        insts.get(0).y(), insts.get(0).z(), at.x, at.y, at.z));
                check(insts.get(0).distanceTo(at) < 1.5, "the hurt sound did not start at the pig");
                // The sound follows the pig when it moves.
                moveMob(pig.uuid(), homeX + 17, homeY, homeZ + 3);
                long followMs = waitClient("the hurt sound to follow the pig", 3_000, () -> {
                    Vec3 p = clientEntityPos(pig.id());
                    List<Inst> l = snapshotLive(hurtB.id());
                    return p != null && p.x > homeX + 16 && l.size() == 1 && l.get(0).distanceTo(p) < 1.5;
                });
                info("the sound followed the pig 4 blocks east after " + followMs + " ms");

                // 2) a second hit inside the 60-tick cooldown is suppressed on the server.
                check(hurtMob(pig.uuid(), 1f), "second hit was not applied (damage immunity), so the cooldown test would be vacuous");
                Thread.sleep(700);
                check(cues(hurtB.id(), BindingTrigger.ENTITY_HURT) == 1,
                        "HURT fired inside the cooldown: " + cues(hurtB.id(), BindingTrigger.ENTITY_HURT));
                info("second hit inside the 60-tick cooldown: no cue, as designed");
                // 3) after the cooldown it fires again.
                long left = 3_400L - (System.nanoTime() - t0) / 1_000_000L;
                if (left > 0) {
                    Thread.sleep(left);
                }
                check(hurtMob(pig.uuid(), 1f), "third hit was not applied");
                waitCueFor(hurtB.id(), BindingTrigger.ENTITY_HURT, 2, "hurt after the cooldown", 3_000);

                // 4) death: exactly one cue; it must be allowed to finish.
                int hurtBeforeKill = cues(hurtB.id(), BindingTrigger.ENTITY_HURT);
                check(hurtMob(pig.uuid(), 1000f), "the pig could not be killed");
                waitCueFor(deathB.id(), BindingTrigger.ENTITY_DEATH, 1, "death", 3_000);
                long arrived = System.nanoTime();
                Thread.sleep(500);
                check(cues(deathB.id(), BindingTrigger.ENTITY_DEATH) == 1,
                        "expected exactly one DEATH cue, got " + cues(deathB.id(), BindingTrigger.ENTITY_DEATH));
                CountingSink.Ev dev = sink.eventsOf(deathB.id(), BindingTrigger.ENTITY_DEATH).get(0);
                check(dev.entityId() == pig.id(), "DEATH cue carries entity id " + dev.entityId());
                check(cues(bothB.id(), BindingTrigger.ENTITY_DEATH) == 1,
                        "the hurt+death binding got " + cues(bothB.id(), BindingTrigger.ENTITY_DEATH)
                                + " DEATH cues; its hurt cooldown must not hold back its death cue");
                info("one binding with hurt+death: HURT cues " + cues(bothB.id(), BindingTrigger.ENTITY_HURT)
                        + ", DEATH cue fired on the kill (cooldowns are per trigger)");
                info("the killing blow also hurt: HURT cues went from " + hurtBeforeKill + " to "
                        + cues(hurtB.id(), BindingTrigger.ENTITY_HURT) + " (still inside the cooldown)");
                // By now four 4 s hurt sounds may hold every streaming slot (STREAM_CAP), so the equal-priority death
                // sound can wait for one to end before it starts. Wait for it to start, then it must play on for 2 s.
                long startWait = waitClient("the death sound to start", 1_500,
                        () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Death"));
                long started = System.nanoTime();
                info("the death sound started " + startWait + " ms after the wait began (it may queue for a stream slot)");
                long audibleFor = 0;
                long deadline = started + 2_500_000_000L;
                while (System.nanoTime() < deadline) {
                    if (!playingAndAudible(nowPlaying(), "E2E Death")) {
                        break;
                    }
                    audibleFor = (System.nanoTime() - started) / 1_000_000L;
                    Thread.sleep(50);
                }
                info("the death sound was audible for at least " + audibleFor + " ms after it started (clip is 4000 ms)");
                check(audibleFor >= 2_000, "the death sound was cut off after " + audibleFor + " ms (clip is 4000 ms)");
                // The dead mob's bindings are dropped on the server and the client.
                waitServer("the dead mob's bindings to be dropped", 3_000,
                        sv -> AcousticSavedData.get(sv.overworld()).bindings().forEntity(pig.uuid()) == null);
                waitClient("the dead mob's bindings to leave the client cache", 3_000,
                        () -> ClientZoneCache.get().bindings().forEntity(pig.uuid()) == null);
                info("bindings of the dead mob removed on server and client");
            } finally {
                discardMob(bystander.uuid());
                discardMob(pig.uuid());
                if (onServer(sv -> AcousticSavedData.get(sv.overworld()).getBinding(hurtB.id()) != null)) {
                    deleteBinding(hurtB.id());
                }
                if (onServer(sv -> AcousticSavedData.get(sv.overworld()).getBinding(deathB.id()) != null)) {
                    deleteBinding(deathB.id());
                }
                if (onServer(sv -> AcousticSavedData.get(sv.overworld()).getBinding(bothB.id()) != null)) {
                    deleteBinding(bothB.id());
                }
            }
            checkLogClean("the UUID entity binding");
        }

        // ---- step 6c: aggro ----------------------------------------------------------------------------------------------

        private void setTarget(UUID mobUuid, boolean toPlayer, @Nullable Boolean noAi) throws Exception {
            onServer(sv -> {
                Mob mob = (Mob) sv.overworld().getEntity(mobUuid);
                check(mob != null, "mob is gone");
                if (noAi != null) {
                    mob.setNoAi(noAi);
                }
                mob.setTarget(toPlayer ? player(sv) : null);
                return null;
            });
        }

        private boolean aggroTracked(UUID mobUuid) throws Exception {
            return onServer(sv -> TriggerRegistry.aggro().contains(mobUuid));
        }

        private void stepEntityAggro() throws Exception {
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            AcousticBinding aggroB = binding("E2E Aggro", new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:husk"), null),
                    BindingTrigger.ENTITY_AGGRO.bit(), PlaybackMode.LOOP, MUSIC, ClipRange.FULL, 0, AnalogMapping.NONE);
            upsert(aggroB);
            UUID id = aggroB.id();
            waitClient("the rule in the client cache", 5_000,
                    () -> ClientZoneCache.get().bindings().entityRules().size() >= 1);
            Spawned husk = null;
            Spawned husk2 = null;
            try {
                // Hostile mobs need a difficulty above peaceful and a player they are allowed to target.
                onServer(sv -> {
                    sv.setDifficulty(Difficulty.NORMAL, true);
                    ServerPlayer p = player(sv);
                    p.setGameMode(GameType.SURVIVAL);
                    p.setHealth(20f);
                    return null;
                });
                husk = spawn(EntityType.HUSK, homeX - 3, homeY, homeZ - 5, null, false);
                UUID huskUuid = husk.uuid();
                // A) the mob's own AI acquires the player.
                waitCueFor(id, BindingTrigger.ENTITY_AGGRO, 1, "husk acquires the player", 12_000);
                check(sink.eventsOf(id, BindingTrigger.ENTITY_AGGRO).get(0).entityId() == husk.id(), "AGGRO cue has the wrong entity id");
                check(aggroTracked(huskUuid), "the aggro tracker does not know the husk");
                waitClient("the aggro loop in nowPlaying", 3_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Aggro"));
                // Keep re-targeting the same player for a while: the episode must not restart.
                for (int i = 0; i < 20; i++) {
                    setTarget(huskUuid, true, null);
                    Thread.sleep(50);
                }
                Thread.sleep(1_500);
                check(cues(id, BindingTrigger.ENTITY_AGGRO) == 1,
                        "AGGRO fired " + cues(id, BindingTrigger.ENTITY_AGGRO) + " times while the husk kept its target");
                check(liveFor(id).size() == 1, "the aggro loop restarted: " + liveFor(id).size() + " instances");
                info("20 repeated setTarget calls + 1.5 s: still exactly one AGGRO cue and one loop");
                // B) the target is lost: the episode ends and the loop is stopped.
                int stops0 = sink.stopsOf(id);
                setTarget(huskUuid, false, true);
                waitClient("the StopBindingCue", 3_000, () -> sink.stopsOf(id) > stops0);
                waitClient("the aggro loop to end", 3_000, () -> !playing(AcousticMixer.get().nowPlaying(), "E2E Aggro"));
                check(!aggroTracked(huskUuid), "the aggro tracker still holds the husk after it lost its target");
                check(cues(id, BindingTrigger.ENTITY_AGGRO) == 1, "an AGGRO cue fired when the target was lost");
                info("target lost: stop cue received, loop gone, tracker empty");
                // C) it acquires the player again: a new episode, one more cue.
                setTarget(huskUuid, true, null);
                waitCueFor(id, BindingTrigger.ENTITY_AGGRO, 2, "re-aggro after losing the target", 3_000);
                for (int i = 0; i < 3; i++) {
                    setTarget(huskUuid, true, null);
                }
                Thread.sleep(500);
                check(cues(id, BindingTrigger.ENTITY_AGGRO) == 2, "re-aggro fired " + cues(id, BindingTrigger.ENTITY_AGGRO) + " times");
                waitClient("the aggro loop to play again", 3_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Aggro"));
                // D) the mob leaves the world: the episode ends.
                int stops1 = sink.stopsOf(id);
                discardMob(huskUuid);
                waitClient("the StopBindingCue after the mob left", 3_000, () -> sink.stopsOf(id) > stops1);
                waitClient("the aggro loop to end", 3_000, () -> !playing(AcousticMixer.get().nowPlaying(), "E2E Aggro"));
                check(!aggroTracked(huskUuid), "the aggro tracker still holds a discarded mob");
                info("mob discarded: episode ended, loop gone");
                // E) a mob that dies while aggroed ends the episode too.
                husk2 = spawn(EntityType.HUSK, homeX - 3, homeY, homeZ - 5, null, true);
                UUID husk2Uuid = husk2.uuid();
                setTarget(husk2Uuid, true, null);
                waitCueFor(id, BindingTrigger.ENTITY_AGGRO, 3, "second husk acquires the player", 3_000);
                int stops2 = sink.stopsOf(id);
                check(hurtMob(husk2Uuid, 1000f), "the second husk could not be killed");
                waitClient("the StopBindingCue after the mob died", 3_000, () -> sink.stopsOf(id) > stops2);
                check(!aggroTracked(husk2Uuid), "the aggro tracker still holds a dead mob");
                info("aggroed mob killed: episode ended; AGGRO cues in total " + cues(id, BindingTrigger.ENTITY_AGGRO));
            } finally {
                onServer(sv -> {
                    sv.setDifficulty(Difficulty.PEACEFUL, true);
                    ServerPlayer p = player(sv);
                    p.setGameMode(GameType.CREATIVE);
                    p.setHealth(20f);
                    return null;
                });
                if (husk != null) {
                    discardMob(husk.uuid());
                }
                if (husk2 != null) {
                    discardMob(husk2.uuid());
                }
                deleteBinding(id);
            }
            checkLogClean("the aggro binding");
        }

        // ---- step 6d: custom-name rules ----------------------------------------------------------------------------------

        private void stepEntityCustomName() throws Exception {
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            String boss = "E2E Bossy";
            AcousticBinding byName = binding("E2E NameAny", new BindingTarget.EntityRule(null, boss),
                    BindingTrigger.ENTITY_HURT.bit(), PlaybackMode.ONE_SHOT, BELL, ClipRange.FULL, 0, AnalogMapping.NONE);
            AcousticBinding pigByName = binding("E2E NamePig", new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:pig"), boss),
                    BindingTrigger.ENTITY_HURT.bit(), PlaybackMode.ONE_SHOT, BELL, ClipRange.FULL, 0, AnalogMapping.NONE);
            upsert(byName);
            upsert(pigByName);
            waitClient("both rules in the client cache", 5_000,
                    () -> ClientZoneCache.get().bindings().entityRules().size() >= 2);
            Spawned namedPig = spawn(EntityType.PIG, homeX + 13, homeY, homeZ + 3, boss, true);
            Spawned plainPig = spawn(EntityType.PIG, homeX + 13, homeY, homeZ + 5, null, true);
            Spawned otherPig = spawn(EntityType.PIG, homeX + 13, homeY, homeZ + 7, "Somebody Else", true);
            Spawned namedCow = spawn(EntityType.COW, homeX + 13, homeY, homeZ + 9, boss, true);
            try {
                // named pig: both rules
                check(hurtMob(namedPig.uuid(), 1f), "named pig not hurt");
                waitCueFor(byName.id(), BindingTrigger.ENTITY_HURT, 1, "named pig, name rule", 3_000);
                waitCueFor(pigByName.id(), BindingTrigger.ENTITY_HURT, 1, "named pig, pig+name rule", 3_000);
                check(sink.eventsOf(byName.id(), BindingTrigger.ENTITY_HURT).get(0).entityId() == namedPig.id(), "wrong entity id on the name rule cue");
                // unnamed pig of the same type: nothing
                int total0 = sink.total;
                check(hurtMob(plainPig.uuid(), 1f), "plain pig not hurt");
                Thread.sleep(600);
                check(sink.total == total0, "an unnamed pig triggered " + (sink.total - total0) + " cue(s)");
                info("unnamed pig of the same type: no cue");
                // a pig with another name: nothing
                check(hurtMob(otherPig.uuid(), 1f), "other pig not hurt");
                Thread.sleep(600);
                check(sink.total == total0, "a pig with a different name triggered a cue");
                info("pig with a different name: no cue");
                // a cow with the same name: the name-only rule, not the pig+name rule
                check(hurtMob(namedCow.uuid(), 1f), "named cow not hurt");
                waitCueFor(byName.id(), BindingTrigger.ENTITY_HURT, 2, "named cow, name rule", 3_000);
                Thread.sleep(500);
                check(cues(pigByName.id(), BindingTrigger.ENTITY_HURT) == 1, "the pig+name rule fired for a cow");
                check(cues(byName.id(), BindingTrigger.ENTITY_HURT) == 2, "name rule count is " + cues(byName.id(), BindingTrigger.ENTITY_HURT));
                check(sink.eventsOf(byName.id(), BindingTrigger.ENTITY_HURT).get(1).entityId() == namedCow.id(), "wrong entity id for the cow");
                info("name-only rule: pig + cow fired (2 cues); pig+name rule: only the pig (1 cue)");
            } finally {
                discardMob(namedPig.uuid());
                discardMob(plainPig.uuid());
                discardMob(otherPig.uuid());
                discardMob(namedCow.uuid());
                deleteBinding(byName.id());
                deleteBinding(pigByName.id());
            }
            checkLogClean("the custom-name rules");
        }

        // ---- step 6e: proximity ------------------------------------------------------------------------------------------

        private void stepEntityProximity() throws Exception {
            double qx = homeX + 10;
            double qz = homeZ + 12;
            teleport(qx, homeY, qz - 20, -90f, 0f);
            Spawned pig = spawn(EntityType.PIG, qx, homeY, qz, null, true);
            AcousticBinding prox = binding("E2E Proximity", new BindingTarget.Entity(pig.uuid()),
                    BindingTrigger.ENTITY_PROXIMITY.bit(), PlaybackMode.LOOP, MUSIC, ClipRange.FULL, 0, AnalogMapping.NONE)
                    .withProximityRadius(6f);
            upsert(prox);
            UUID id = prox.id();
            waitClient("the binding in the client cache", 5_000, () -> ClientZoneCache.get().bindings().forEntity(pig.uuid()) != null);
            try {
                Thread.sleep(1_500);
                check(liveFor(id).isEmpty(), "proximity sound playing 20 blocks away");
                // inside the radius (5.5 of 6 blocks)
                teleport(qx, homeY, qz - 5.5, 0f, 0f);
                long inMs = waitClient("the proximity sound to start", 4_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Proximity"));
                info("entered at 5.5 blocks (radius 6): sound started " + inMs + " ms after arrival (scan runs every 10 ticks)");
                Thread.sleep(2_000);
                List<Inst> inside = liveFor(id);
                check(inside.size() == 1, "expected one proximity sound after 2 s inside, got " + inside.size() + " (re-fired by the scan?)");
                check(inside.get(0).distanceTo(onClient(() -> clientEntityPos(pig.id()))) < 1.5, "proximity sound is not at the pig");
                int identity = inside.get(0).identity();
                Thread.sleep(1_000);
                check(liveFor(id).size() == 1 && liveFor(id).get(0).identity() == identity, "the proximity sound restarted while the player stayed inside");
                // just outside (6.5)
                teleport(qx, homeY, qz - 6.5, 0f, 0f);
                long outMs = waitClient("the proximity sound to stop", 4_000, () -> !playing(AcousticMixer.get().nowPlaying(), "E2E Proximity"));
                info("left to 6.5 blocks: sound gone " + outMs + " ms after arrival");
                // back in: it fires again
                teleport(qx, homeY, qz - 5.5, 0f, 0f);
                waitClient("the proximity sound to start again", 4_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Proximity"));
                Thread.sleep(1_500);
                check(liveFor(id).size() == 1, "re-entry produced " + liveFor(id).size() + " sounds");
                info("re-entered: plays again, one instance");
                // the mob goes away while the player is inside: the sound ends
                discardMob(pig.uuid());
                long goneMs = waitClient("the proximity sound to end after the mob left", 4_000, () -> !playing(AcousticMixer.get().nowPlaying(), "E2E Proximity"));
                info("mob discarded while inside: sound gone after " + goneMs + " ms");
            } finally {
                discardMob(pig.uuid());
                deleteBinding(id);
            }
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            checkLogClean("the proximity binding");
        }

        // ---- step 6f: analog redstone ---------------------------------------------------------------------------------------

        private void fillBarrel(BlockPos pos, int fullSlots) throws Exception {
            onServer(sv -> {
                Container c = (Container) sv.overworld().getBlockEntity(pos);
                check(c != null, "no barrel at " + pos);
                for (int i = 0; i < c.getContainerSize(); i++) {
                    c.setItem(i, i < fullSlots ? new net.minecraft.world.item.ItemStack(Items.DIRT, 64)
                            : net.minecraft.world.item.ItemStack.EMPTY);
                }
                return null;
            });
        }

        private void stepAnalog() throws Exception {
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            BlockPos barrel = home.offset(-8, 0, -12);
            BlockPos comparator = barrel.east();
            BlockPos target = comparator.east();
            onServer(sv -> {
                ServerLevel level = sv.overworld();
                level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), 3);
                level.setBlock(comparator, Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.WEST), 3);
                level.setBlock(target, Blocks.STONE.defaultBlockState(), 3);
                return null;
            });
            AcousticBinding pitchB = binding("E2E AnalogPitch", new BindingTarget.Block(target.asLong()),
                    BindingTrigger.REDSTONE_ANALOG.bit(), PlaybackMode.LOOP, MUSIC, ClipRange.FULL, 0, AnalogMapping.PITCH)
                    .withSpatial(SpatialMode.UI_2D, 16f);
            AcousticBinding volumeB = binding("E2E AnalogVolume", new BindingTarget.Block(target.asLong()),
                    BindingTrigger.REDSTONE_ANALOG.bit(), PlaybackMode.LOOP, MUSIC, ClipRange.FULL, 0, AnalogMapping.VOLUME)
                    .withSpatial(SpatialMode.UI_2D, 16f);
            upsert(pitchB);
            upsert(volumeB);
            waitClient("both bindings in the client cache", 5_000, () -> {
                AcousticBinding[] on = ClientZoneCache.get().bindings().at(target.asLong());
                return on != null && on.length == 2;
            });
            float master = onClient(() -> AAConfig.CLIENT.masterVolume.get().floatValue());
            try {
                // barrel fill (full stacks of 27 slots) -> comparator signal: floor(k / 27 * 14) + 1
                int[] slots = {1, 27, 14, 7};
                int[] power = {1, 15, 8, 4};
                int firstPitchIdentity = 0;
                int firstVolumeIdentity = 0;
                for (int step = 0; step < slots.length; step++) {
                    int want = power[step];
                    fillBarrel(barrel, slots[step]);
                    final int idx = step;
                    waitCueFor(pitchB.id(), BindingTrigger.REDSTONE_ANALOG, idx + 1, "analog power " + want + " (pitch)", 4_000);
                    waitCueFor(volumeB.id(), BindingTrigger.REDSTONE_ANALOG, idx + 1, "analog power " + want + " (volume)", 4_000);
                    Thread.sleep(300);
                    List<CountingSink.Ev> pe = sink.eventsOf(pitchB.id(), BindingTrigger.REDSTONE_ANALOG);
                    List<CountingSink.Ev> ve = sink.eventsOf(volumeB.id(), BindingTrigger.REDSTONE_ANALOG);
                    check(pe.size() == idx + 1 && ve.size() == idx + 1, "extra analog cues: pitch " + pe.size() + ", volume " + ve.size() + " after step " + idx);
                    check(pe.get(idx).analog() == want, "pitch binding got analog power " + pe.get(idx).analog() + ", expected " + want);
                    check(ve.get(idx).analog() == want, "volume binding got analog power " + ve.get(idx).analog() + ", expected " + want);
                    List<Inst> pi = liveFor(pitchB.id());
                    List<Inst> vi = liveFor(volumeB.id());
                    check(pi.size() == 1 && vi.size() == 1, "expected one sound per binding, got " + pi.size() + " and " + vi.size());
                    float expPitch = AnalogMap.pitch(want);
                    float expVol = AnalogMap.volume(want, 1f) * master;
                    info(String.format("power %d: pitch binding pitch=%.3f (want %.3f) vol=%.3f; volume binding pitch=%.3f vol=%.3f (want %.3f)",
                            want, pi.get(0).pitch(), expPitch, pi.get(0).volume(), vi.get(0).pitch(), vi.get(0).volume(), expVol));
                    check(Math.abs(pi.get(0).pitch() - expPitch) < 0.01f, "pitch " + pi.get(0).pitch() + " for power " + want + ", expected " + expPitch);
                    check(Math.abs(pi.get(0).volume() - master) < 0.02f, "the PITCH mapping changed the volume: " + pi.get(0).volume());
                    check(Math.abs(vi.get(0).volume() - expVol) < 0.02f, "volume " + vi.get(0).volume() + " for power " + want + ", expected " + expVol);
                    check(Math.abs(vi.get(0).pitch() - 1f) < 0.01f, "the VOLUME mapping changed the pitch: " + vi.get(0).pitch());
                    if (step == 0) {
                        firstPitchIdentity = pi.get(0).identity();
                        firstVolumeIdentity = vi.get(0).identity();
                    }
                    check(pi.get(0).identity() == firstPitchIdentity && vi.get(0).identity() == firstVolumeIdentity,
                            "the sound restarted instead of being updated at power " + want);
                    check(!pi.get(0).fading() && !vi.get(0).fading(), "a sound is fading at power " + want);
                }
                // power back to 0: the cue says 0 and the sounds fade out
                fillBarrel(barrel, 0);
                waitCueFor(pitchB.id(), BindingTrigger.REDSTONE_ANALOG, 5, "analog power 0 (pitch)", 4_000);
                waitCueFor(volumeB.id(), BindingTrigger.REDSTONE_ANALOG, 5, "analog power 0 (volume)", 4_000);
                check(sink.eventsOf(pitchB.id(), BindingTrigger.REDSTONE_ANALOG).get(4).analog() == 0, "last pitch cue is not power 0");
                waitClient("both analog sounds to stop", 4_000, () -> snapshotLive(pitchB.id()).isEmpty() && snapshotLive(volumeB.id()).isEmpty());
                info("power 0: both sounds stopped; analog sequence received 1, 15, 8, 4, 0 by both bindings, one sound each, updated in place");
            } finally {
                deleteBinding(pitchB.id());
                deleteBinding(volumeB.id());
                onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    level.setBlock(target, Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(comparator, Blocks.AIR.defaultBlockState(), 3);
                    level.removeBlockEntity(barrel);
                    level.setBlock(barrel, Blocks.AIR.defaultBlockState(), 3);
                    return null;
                });
            }
            checkLogClean("the analog bindings");
        }

        // ---- step 6g: proximity through ENTITY_RULE bindings (type, name) ---------------------------------------------------

        private void stepProximityRules() throws Exception {
            double qx = homeX + 10;
            double qz = homeZ + 12;
            String bossName = "E2E ProxBoss";
            teleport(qx + 15, homeY, qz - 25, 0f, 0f);
            AcousticBinding byType = binding("E2E ProxType", new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:pig"), null),
                    BindingTrigger.ENTITY_PROXIMITY.bit(), PlaybackMode.LOOP, MUSIC, ClipRange.FULL, 0, AnalogMapping.NONE)
                    .withProximityRadius(6f);
            AcousticBinding byName = binding("E2E ProxName", new BindingTarget.EntityRule(null, bossName),
                    BindingTrigger.ENTITY_PROXIMITY.bit(), PlaybackMode.LOOP, MUSIC, ClipRange.FULL, 0, AnalogMapping.NONE)
                    .withProximityRadius(6f);
            upsert(byType);
            upsert(byName);
            Spawned pig = null;
            Spawned cow = null;
            Spawned plainCow = null;
            try {
                waitClient("both rules in the client cache", 5_000,
                        () -> ClientZoneCache.get().bindings().entityRules().size() >= 2);
                pig = spawn(EntityType.PIG, qx, homeY, qz, null, true);
                cow = spawn(EntityType.COW, qx + 30, homeY, qz, bossName, true);
                // An unnamed cow near where the player will stand next to the pig: the name rule must ignore it.
                plainCow = spawn(EntityType.COW, qx + 1, homeY, qz - 5, null, true);
                final int pigId = pig.id();
                final int cowId = cow.id();
                Thread.sleep(1_500);
                check(liveFor(byType.id()).isEmpty() && liveFor(byName.id()).isEmpty(),
                        "a proximity sound is playing with every matching mob about 29 blocks away");
                info("far from every mob: no proximity sound");
                // 5.5 blocks from the pig (and about 4 blocks from the unnamed cow): only the type rule
                teleport(qx, homeY, qz - 5.5, 0f, 0f);
                long typeMs = waitClient("the type rule's sound", 4_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E ProxType"));
                check(liveFor(byType.id()).get(0).distanceTo(onClient(() -> clientEntityPos(pigId))) < 1.5, "the type rule's sound is not at the pig");
                Thread.sleep(1_500);
                check(liveFor(byName.id()).isEmpty(),
                        "the name rule fired for an unnamed cow or a pig");
                check(liveFor(byType.id()).size() == 1,
                        "type rule: " + liveFor(byType.id()).size() + " sounds");
                info("5.5 blocks from a pig: type rule plays " + typeMs + " ms after arrival; name rule silent (unnamed cow nearby)");
                // outside the radius from the pig: the type rule ends
                teleport(qx, homeY, qz - 7.5, 0f, 0f);
                waitClient("the type rule's sound to end", 4_000, () -> !playing(AcousticMixer.get().nowPlaying(), "E2E ProxType"));
                info("7.5 blocks from the pig: type rule's sound gone");
                // next to the named cow, far from the pig: only the name rule
                teleport(qx + 30, homeY, qz - 5.5, 0f, 0f);
                long nameMs = waitClient("the name rule's sound", 4_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E ProxName"));
                check(liveFor(byName.id()).get(0).distanceTo(onClient(() -> clientEntityPos(cowId))) < 1.5, "the name rule's sound is not at the named cow");
                Thread.sleep(1_000);
                check(liveFor(byType.id()).isEmpty(),
                        "the type rule fired for a cow");
                check(liveFor(byName.id()).size() == 1, "name rule: " + liveFor(byName.id()).size() + " sounds");
                info("5.5 blocks from the named cow: name rule plays " + nameMs + " ms after arrival; type rule silent");
                teleport(qx + 15, homeY, qz - 25, 0f, 0f);
                waitClient("every proximity sound to end", 4_000, () -> liveEmpty(byType.id(), byName.id()));
                info("back far away: both sounds gone");
            } finally {
                for (Spawned s : new Spawned[]{pig, cow, plainCow}) {
                    if (s != null) {
                        discardMob(s.uuid());
                    }
                }
                deleteBinding(byType.id());
                deleteBinding(byName.id());
            }
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            checkLogClean("the proximity rules");
        }

        /** Client thread only. */
        private boolean liveEmpty(UUID a, UUID b) {
            return snapshotLive(a).isEmpty() && snapshotLive(b).isEmpty();
        }

        // ---- step 6h: analog power from a lever through redstone dust ---------------------------------------------------

        private void stepAnalogDust() throws Exception {
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            BlockPos x0 = home.offset(-8, 0, -6);
            int dust = 5;
            BlockPos stone = x0.east(dust + 1);
            AcousticBinding pitchB = binding("E2E DustPitch", new BindingTarget.Block(stone.asLong()),
                    BindingTrigger.REDSTONE_ANALOG.bit(), PlaybackMode.LOOP, MUSIC, ClipRange.FULL, 0, AnalogMapping.PITCH)
                    .withSpatial(SpatialMode.UI_2D, 16f);
            BlockState floorLever = Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
            try {
                onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    level.setBlock(x0, floorLever, 3);
                    for (int i = 1; i <= dust; i++) {
                        level.setBlock(x0.east(i), Blocks.REDSTONE_WIRE.defaultBlockState(), 3);
                    }
                    level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
                    return null;
                });
                upsert(pitchB);
                waitClient("the binding in the client cache", 5_000, () -> ClientZoneCache.get().bindings().at(stone.asLong()) != null);
                Thread.sleep(500);
                check(cues(pitchB.id(), BindingTrigger.REDSTONE_ANALOG) == 0, "analog cue before the lever was pulled");
                // Lever beside dust #1 (power 15): dust #k has 16-k, so the stone beside dust #5 reads 11.
                int want1 = 16 - dust;
                pullAt(x0);
                waitCueFor(pitchB.id(), BindingTrigger.REDSTONE_ANALOG, 1, "lever " + dust + " dust blocks away", 4_000);
                Thread.sleep(500);
                List<CountingSink.Ev> ev = sink.eventsOf(pitchB.id(), BindingTrigger.REDSTONE_ANALOG);
                int dustReading = onServer(sv -> sv.overworld().getBlockState(x0.east(dust)).getValue(RedStoneWireBlock.POWER));
                check(dustReading == want1, "the last dust block reads " + dustReading + ", expected " + want1);
                check(ev.size() == 1, "expected exactly one analog cue for the lever, got " + ev.size());
                check(ev.get(0).analog() == want1, "reported analog power " + ev.get(0).analog() + ", expected " + want1);
                List<Inst> live = liveFor(pitchB.id());
                check(live.size() == 1, "expected one sound, got " + live.size());
                check(Math.abs(live.get(0).pitch() - AnalogMap.pitch(want1)) < 0.01f,
                        "pitch " + live.get(0).pitch() + " for power " + want1 + ", expected " + AnalogMap.pitch(want1));
                info("lever " + dust + " blocks of dust away: reported analog power " + ev.get(0).analog() + " (dust reads " + dustReading
                        + ", expected " + want1 + "), pitch " + live.get(0).pitch());
                // lever off: the dust decays step by step (vanilla), so the cues step down 10, 9, ... and end at 0
                pullAt(x0);
                waitClient("the analog sequence to end at power 0", 4_000, () -> {
                    List<CountingSink.Ev> l = sink.eventsOf(pitchB.id(), BindingTrigger.REDSTONE_ANALOG);
                    return l.size() >= 2 && l.get(l.size() - 1).analog() == 0;
                });
                Thread.sleep(300);
                List<CountingSink.Ev> off = sink.eventsOf(pitchB.id(), BindingTrigger.REDSTONE_ANALOG);
                StringBuilder seq = new StringBuilder();
                for (int i = 1; i < off.size(); i++) {
                    seq.append(off.get(i).analog()).append(' ');
                    check(off.get(i).analog() < (i == 1 ? want1 : off.get(i - 1).analog()), "power did not step down on switching off: " + seq);
                }
                check(off.get(off.size() - 1).analog() == 0, "lever off did not end at power 0: " + seq);
                info("lever off: the cues stepped down as the dust decayed: " + seq + "(" + (off.size() - 1) + " cues)");
                waitClient("the analog sound to stop", 4_000, () -> snapshotLive(pitchB.id()).isEmpty());
                // Move the lever to dust #3's place: dust #4 gets 15, dust #5 gets 14.
                onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    level.setBlock(x0, Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(x0.east(3), floorLever, 3);
                    return null;
                });
                Thread.sleep(500);
                final int before = cues(pitchB.id(), BindingTrigger.REDSTONE_ANALOG);
                check(before == off.size(), "an analog cue fired while the unpowered lever was moved");
                int want2 = 14;
                pullAt(x0.east(3));
                waitCueFor(pitchB.id(), BindingTrigger.REDSTONE_ANALOG, before + 1, "lever 2 dust blocks away", 4_000);
                Thread.sleep(500);
                List<CountingSink.Ev> ev2 = sink.eventsOf(pitchB.id(), BindingTrigger.REDSTONE_ANALOG);
                check(ev2.size() == before + 1, "expected one analog cue for the lever, got " + (ev2.size() - before));
                check(ev2.get(before).analog() == want2, "reported analog power " + ev2.get(before).analog() + ", expected " + want2);
                List<Inst> live2 = liveFor(pitchB.id());
                check(live2.size() == 1 && Math.abs(live2.get(0).pitch() - AnalogMap.pitch(want2)) < 0.01f,
                        "pitch " + (live2.isEmpty() ? "none" : String.valueOf(live2.get(0).pitch())) + " for power " + want2);
                info("lever beside dust #4, stone beside dust #5: reported analog power " + ev2.get(before).analog() + " (expected " + want2 + ")");
            } finally {
                deleteBinding(pitchB.id());
                onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    for (int i = 0; i <= dust + 1; i++) {
                        level.setBlock(x0.east(i), Blocks.AIR.defaultBlockState(), 3);
                    }
                    return null;
                });
            }
            checkLogClean("the dust analog binding");
        }

        private void pullAt(BlockPos pos) throws Exception {
            onServer(sv -> {
                ServerLevel level = sv.overworld();
                BlockState state = level.getBlockState(pos);
                check(state.getBlock() instanceof LeverBlock, "no lever at " + pos);
                ((LeverBlock) state.getBlock()).pull(state, level, pos);
                return null;
            });
        }

        // ---- step 6i: aggro timing --------------------------------------------------------------------------------------

        /** Server-thread observer: the first end-of-tick a mob targets the player / the aggro tracker holds it. */
        private static final class AggroWatch {
            final UUID mob;
            volatile long targetTick = -1;
            volatile long trackedTick = -1;
            volatile long targetNanos;
            volatile boolean trackedWithoutTarget;

            AggroWatch(UUID mob) {
                this.mob = mob;
            }

            void onTick(TickEvent.ServerTickEvent event) {
                if (event.phase != TickEvent.Phase.END) {
                    return;
                }
                ServerLevel level = event.getServer().overworld();
                if (!(level.getEntity(mob) instanceof Mob m)) {
                    return;
                }
                boolean targeting = m.getTarget() instanceof ServerPlayer;
                boolean tracked = TriggerRegistry.aggro().contains(mob);
                long now = level.getGameTime();
                if (tracked && !targeting && targetTick < 0) {
                    trackedWithoutTarget = true;
                }
                if (targeting && targetTick < 0) {
                    targetTick = now;
                    targetNanos = System.nanoTime();
                }
                if (tracked && trackedTick < 0) {
                    trackedTick = now;
                }
            }
        }

        private void stepAggroTiming() throws Exception {
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            AcousticBinding aggroB = binding("E2E AggroTiming", new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:zombie"), null),
                    BindingTrigger.ENTITY_AGGRO.bit(), PlaybackMode.ONE_SHOT, BELL, ClipRange.FULL, 0, AnalogMapping.NONE);
            upsert(aggroB);
            UUID id = aggroB.id();
            Spawned zombie = null;
            java.util.function.Consumer<TickEvent.ServerTickEvent> listener = null;
            try {
                waitClient("the rule in the client cache", 5_000, () -> ClientZoneCache.get().bindings().entityRules().size() >= 1);
                onServer(sv -> {
                    sv.setDifficulty(Difficulty.NORMAL, true);
                    ServerPlayer p = player(sv);
                    p.setGameMode(GameType.SURVIVAL);
                    p.setHealth(20f);
                    return null;
                });
                // Normal AI (follow range 35), an iron helmet against the noon sun, 45 blocks away: out of range.
                zombie = spawn(EntityType.ZOMBIE, homeX - 35, homeY, homeZ, null, false);
                final UUID zombieUuid = zombie.uuid();
                onServer(sv -> {
                    ((Mob) sv.overworld().getEntity(zombieUuid)).setItemSlot(EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(Items.IRON_HELMET));
                    return null;
                });
                final AggroWatch w = new AggroWatch(zombieUuid);
                listener = w::onTick;
                MinecraftForge.EVENT_BUS.addListener(listener);
                Thread.sleep(2_500);
                check(w.targetTick < 0, "the zombie targeted the player from 45 blocks away");
                check(!aggroTracked(zombieUuid) && cues(id, BindingTrigger.ENTITY_AGGRO) == 0,
                        "an aggro episode or cue exists before the zombie had a target");
                info("zombie 45 blocks away with AI on: no target, no tracker entry, no cue after 2.5 s");
                // Into range of the player: its own target goal has to find them.
                long moveNanos = System.nanoTime();
                moveMob(zombieUuid, homeX - 3, homeY, homeZ - 5);
                waitServer("the zombie to target the player", 15_000, sv -> w.targetTick >= 0);
                Thread.sleep(150);
                long gap = w.trackedTick - w.targetTick;
                info("the zombie targeted the player " + (w.targetNanos - moveNanos) / 1_000_000L + " ms after it came into range (server tick " + w.targetTick + ")");
                check(!w.trackedWithoutTarget, "the aggro tracker held the zombie on a tick before it had the player as target");
                check(w.trackedTick >= 0, "the aggro tracker never took the zombie although it targets the player");
                check(gap >= 0 && gap <= 1, "the aggro episode began " + gap + " ticks after the target was set (allowed 0 or 1)");
                waitCueFor(id, BindingTrigger.ENTITY_AGGRO, 1, "zombie targets the player", 3_000);
                CountingSink.Ev cue = sink.eventsOf(id, BindingTrigger.ENTITY_AGGRO).get(0);
                long cueDelayMs = (cue.nanos() - w.targetNanos) / 1_000_000L;
                info("AGGRO cue reached the client " + cueDelayMs + " ms after the end of the tick the player was targeted (tracker gap " + gap + " ticks)");
                check(cueDelayMs <= 250, "the AGGRO cue arrived " + cueDelayMs + " ms after the zombie targeted the player (limit 250 ms, 5 ticks)");
                check(cue.nanos() >= moveNanos, "the AGGRO cue arrived before the zombie was in range");
                check(cue.entityId() == zombie.id(), "the AGGRO cue has the wrong entity id");
                Thread.sleep(1_000);
                check(cues(id, BindingTrigger.ENTITY_AGGRO) == 1, "AGGRO fired " + cues(id, BindingTrigger.ENTITY_AGGRO) + " times for one episode");
            } finally {
                if (listener != null) {
                    MinecraftForge.EVENT_BUS.unregister(listener);
                }
                if (zombie != null) {
                    discardMob(zombie.uuid());
                }
                onServer(sv -> {
                    sv.setDifficulty(Difficulty.PEACEFUL, true);
                    ServerPlayer p = player(sv);
                    p.setGameMode(GameType.CREATIVE);
                    p.setHealth(20f);
                    return null;
                });
                deleteBinding(id);
            }
            checkLogClean("the aggro timing binding");
        }

        // ---- step 8b: Studio entity mode ---------------------------------------------------------------------------------

        private void stepStudioEntity() throws Exception {
            teleport(homeX + 10, homeY, homeZ, -90f, 12f);
            Spawned pig = spawn(EntityType.PIG, homeX + 12, homeY, homeZ, null, true);
            check(onClient(() -> mc.player.getMainHandItem().is(AAItems.TUNING_BATON.get())), "Baton not held");
            UUID[] created = new UUID[1];
            try {
                // The real path: shift + right-click a mob with the Baton (client MultiPlayerGameMode.interact).
                InteractionResult result = onClient(() -> {
                    mc.player.setShiftKeyDown(true);
                    mc.player.input.shiftKeyDown = true; // LocalPlayer reads the key state from its input
                    try {
                        return mc.gameMode.interact(mc.player, mc.level.getEntity(pig.id()), InteractionHand.MAIN_HAND);
                    } finally {
                        mc.player.input.shiftKeyDown = false;
                        mc.player.setShiftKeyDown(false);
                    }
                });
                info("Baton interact result: " + result);
                check(onClient(() -> mc.screen instanceof AcousticStudioScreen), "the Studio did not open on the mob");
                waitTicks(10);
                onClientRun(() -> {
                    AATextField field = find(mc.screen.children(), AATextField.class, f -> f.getX() < mc.screen.width / 3);
                    check(field != null, "no search box");
                    field.setValue("music_disc.cat");
                });
                waitTicks(12);
                onClientRun(this::clickFirstBrowserRow);
                waitTicks(25);
                shot("studio_entity");
                onClientRun(() -> {
                    var button = find(mc.screen.children(), AAButton.class, btn -> btn.getMessage().getContents()
                            instanceof TranslatableContents c && c.getKey().equals("screen.acoustic_architect.inspector.create"));
                    check(button != null, "no Create button in entity mode");
                    click(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
                });
                long ms = waitServer("the Studio-created entity binding on the server", 8_000,
                        sv -> AcousticSavedData.get(sv.overworld()).bindings().forEntity(pig.uuid()) != null);
                AcousticBinding saved = onServer(sv -> AcousticSavedData.get(sv.overworld()).bindings().forEntity(pig.uuid())[0]);
                created[0] = saved.id();
                info("Studio Create: entity binding on the server after " + ms + " ms: " + saved.label() + ", target "
                        + saved.target() + ", triggers mask " + saved.triggersMask());
                check(saved.target() instanceof BindingTarget.Entity e && e.uuid().equals(pig.uuid()), "binding does not target the pig");
                check(saved.hasTrigger(BindingTrigger.ENTITY_HURT), "a pig binding should default to ENTITY_HURT");
                check(saved.cue().clips().get(0).source() instanceof AudioSourceRef.Vanilla, "the chosen sound did not reach the server");
                waitClient("the binding in the client cache", 5_000, () -> ClientZoneCache.get().bindings().forEntity(pig.uuid()) != null);
                // The saved binding plays when the pig is hurt.
                onClientRun(() -> mc.setScreen(null));
                int before = cues(saved.id(), BindingTrigger.ENTITY_HURT);
                check(hurtMob(pig.uuid(), 1f), "pig not hurt");
                waitCueFor(saved.id(), BindingTrigger.ENTITY_HURT, before + 1, "the Studio-made binding", 3_000);
            } finally {
                onClientRun(() -> mc.setScreen(null));
                discardMob(pig.uuid());
                if (created[0] != null && onServer(sv -> AcousticSavedData.get(sv.overworld()).getBinding(created[0]) != null)) {
                    deleteBinding(created[0]);
                }
            }
            checkLogClean("the Studio entity mode");
        }

        // ---- step 7: custom upload ---------------------------------------------------------------------------------------

        private void stepUpload() throws Exception {
            // Uploads are off by default: the importer must say so.
            check(!onClient(() -> ClipEditors.importer().uploadsAllowed()), "uploads should start disabled");
            AAConfig.SERVER.allowCustomUploads.set(true);
            onServer(sv -> {
                ServerPlayer p = player(sv);
                AANetwork.sendTo(p, AudioService.settingsFor(p));
                return null;
            });
            waitClient("uploads to be allowed", 5_000, () -> ClipEditors.importer().uploadsAllowed());
            Path fixture = Path.of(FIXTURES).resolve("long_mono_8s.ogg");
            check(Files.isRegularFile(fixture), "missing fixture " + fixture);
            long originalBytes = Files.size(fixture);
            List<AudioImporter.Progress> progress = new ArrayList<>();
            long t0 = System.nanoTime();
            onClientRun(() -> ClipEditors.importer().importFiles(List.of(fixture), progress::add));
            long deadline = System.nanoTime() + 30_000_000_000L;
            AudioImporter.Progress last = null;
            while (System.nanoTime() < deadline) {
                last = onClient(() -> progress.isEmpty() ? null : progress.get(progress.size() - 1));
                if (last != null && (last.stage() == AudioImporter.Stage.DONE || last.stage() == AudioImporter.Stage.FAILED)) {
                    break;
                }
                Thread.sleep(20);
            }
            check(last != null && last.stage() == AudioImporter.Stage.DONE, "import did not finish: " + last);
            long importMs = (System.nanoTime() - t0) / 1_000_000L;
            AudioSourceRef.Custom custom = last.result();
            uploadedSha = custom.sha256();
            uploadedCustom = custom;
            info("import DONE in " + importMs + " ms: " + custom);
            Path stored = audioDir().resolve(uploadedSha + ".ogg");
            check(Files.isRegularFile(stored), "server file missing: " + stored);
            check(Files.size(stored) == originalBytes, "stored size " + Files.size(stored) + " != " + originalBytes);
            String shaFinal = uploadedSha;
            waitClient("the library to list the clip", 8_000, () -> libraryHas(shaFinal));
            info("server stored " + stored.getFileName() + " (" + originalBytes + " bytes), library lists it");
            // Open in the editor.
            ClipEditor editor = onClient(() -> ClipEditors.open(custom, ClipRange.FULL));
            try {
                long readyMs = waitClient("the editor to be READY", 15_000, () -> editor.state() == ClipEditor.LoadState.READY);
                check(editor.totalFrames() > 0, "no frames");
                long total = editor.totalFrames();
                onClientRun(() -> editor.requestPeaks(0, editor.totalFrames(), 256));
                long peaksMs = waitClient("peaks", 10_000, () -> editor.peaks() != null);
                float[] peaks = onClient(editor::peaks);
                check(peaks.length == 512, "peaks length " + peaks.length);
                float max = 0f;
                for (float v : peaks) {
                    max = Math.max(max, Math.abs(v));
                }
                check(max > 0.01f, "all peaks are silent");
                info("editor READY after " + readyMs + " ms, " + total + " frames @" + editor.sampleRate() + " Hz, peaks after "
                        + peaksMs + " ms, max |peak| " + max);
                onClientRun(editor::normalize);
                Thread.sleep(2_000);
                float gain = onClient(editor::normalizeGainDb);
                info("normalize(): gain " + gain + " dB");
                // 2 s slice in the middle.
                long rate = editor.sampleRate();
                onClientRun(() -> {
                    editor.setStartFrame(2 * rate);
                    editor.setEndFrame(4 * rate);
                    editor.setLoopFrame(2 * rate);
                });
                CompletableFuture<ClipEditor.Baked> baked = onClient(editor::bakeSlice);
                ClipEditor.Baked b = baked.get(60, TimeUnit.SECONDS);
                bakedSha = b.source().sha256();
                info("bake: " + b.source() + " range " + b.range());
                check(!bakedSha.equals(uploadedSha), "baked clip has the same hash as the original");
                Path bakedFile = audioDir().resolve(bakedSha + "." + (b.source().format().name().equalsIgnoreCase("WAV") ? "wav" : "ogg"));
                waitServer("the baked file on the server", 10_000, sv -> Files.isRegularFile(bakedFile));
                long bakedBytes = Files.size(bakedFile);
                info("baked file " + bakedFile.getFileName() + ": " + bakedBytes + " bytes vs original " + originalBytes);
                check(bakedBytes < originalBytes, "baked clip is not smaller (" + bakedBytes + " >= " + originalBytes + ")");
                check(b.source().totalSamples() < custom.totalSamples(), "baked sample count not smaller: " + b.source().totalSamples());
                String bakedFinal = bakedSha;
                onClientRun(() -> net.acousticarchitect.network.AANetwork.sendToServer(new net.acousticarchitect.network.c2s.RequestLibrary()));
                waitClient("the library to list the baked clip", 8_000, () -> libraryHas(bakedFinal));
            } finally {
                onClientRun(editor::close);
            }
            checkLogClean("custom upload and editor");
        }

        private static boolean libraryHas(String sha) {
            for (LibraryList.Entry e : ClientNetState.library()) {
                if (e.sha256().equals(sha)) {
                    return true;
                }
            }
            return false;
        }

        // ---- step 8: Studio ---------------------------------------------------------------------------------------------

        private void stepStudio() throws Exception {
            logLinesSeen = readLog().size();
            onClientRun(() -> {
                ClientSelection.clearAll();
                ClientSelection.selectZone(zoneId);
                StudioOpener.openFromAir();
            });
            check(onClient(() -> mc.screen instanceof AcousticStudioScreen), "zone Studio did not open");
            waitTicks(25);
            shot("studio_zone");
            onClientRun(() -> mc.setScreen(null));
            waitTicks(5);
            onClientRun(() -> StudioOpener.openForBlock(doorPos));
            check(onClient(() -> mc.screen instanceof AcousticStudioScreen), "block-binding Studio did not open");
            waitTicks(25);
            shot("studio_binding");
            onClientRun(() -> mc.setScreen(null));
            waitTicks(5);
            onClientRun(() -> {
                ClientSelection.clearAll();
                StudioOpener.openFromAir();
            });
            check(onClient(() -> mc.screen instanceof AcousticStudioScreen), "library Studio did not open");
            waitTicks(25);
            shot("studio_library");
            onClientRun(() -> mc.setScreen(null));
            checkLogClean("the three Studio screens");
        }

        // ---- step 19: tutorial --------------------------------------------------------------------------------------------

        private TutorialScreen tutorialScreen() {
            return mc.screen instanceof TutorialScreen t ? t : null;
        }

        private void stepTutorial() throws Exception {
            logLinesSeen = readLog().size();
            onClientRun(() -> mc.setScreen(null));
            waitTicks(5);
            List<String> unknown = runCommand("acousticarchitect tutorial no_such_chapter");
            check(!unknown.isEmpty() && onClient(() -> mc.screen == null),
                    "an unknown chapter should fail with a message and open nothing, got " + unknown);
            info("unknown chapter: " + unknown.get(0));

            runCommand("acoustic tutorial door_binding");
            waitClient("tutorial screen at door_binding (alias)", 10_000, () -> tutorialScreen() != null);
            check("door_binding".equals(onClient(() -> tutorialScreen().chapterId())),
                    "/acoustic tutorial door_binding opened at " + onClient(() -> tutorialScreen().chapterId()));
            onClientRun(() -> mc.setScreen(null));
            waitTicks(5);

            runCommand("acousticarchitect tutorial");
            waitClient("tutorial screen", 10_000, () -> tutorialScreen() != null);
            int chapters = onClient(() -> tutorialScreen().chapterCount());
            check(chapters >= 3, "expected at least the three model chapters, loaded " + chapters);
            int steps = 0;
            for (int c = 0; c < chapters; c++) {
                int index = c;
                onClientRun(() -> tutorialScreen().showChapter(index));
                String id = onClient(() -> tutorialScreen().chapterId());
                int count = onClient(() -> tutorialScreen().stepCount());
                check(count > 0, id + " has no steps");
                if (progress.resumed() && progress.chapterDone(id)) {
                    info("chapter " + id + " was walked in the interrupted run (" + count + " steps): skipped");
                    steps += count;
                    continue;
                }
                for (int s = 0; s < count; s++) {
                    int stepIndex = s;
                    onClientRun(() -> tutorialScreen().showStep(stepIndex));
                    waitTicks(3);
                    check(onClient(() -> tutorialScreen() != null && tutorialScreen().stepIndex() == stepIndex),
                            id + " step " + s + " did not show");
                    // Let the step play out so the picture shows its visuals in place.
                    waitTicks(Math.max(10, onClient(() -> tutorialScreen().stepDuration()) - 6));
                    shot("tutorial_" + id + "_" + (s + 1));
                    steps++;
                }
                progress.recordChapter(id);
            }
            List<String> problems = onClient(() -> tutorialScreen().problems());
            for (String p : problems) {
                info("problem: " + p);
            }
            check(problems.isEmpty(), problems.size() + " tutorial problem(s): unknown ids or files that did not load");
            info("walked " + chapters + " chapters, " + steps + " steps");

            // The two ends of the supported range: GUI scale 1 (the whole window in GUI pixels) and one step
            // smaller than the default. A step with a Studio mock is the tightest layout.
            int oldScale = onClient(() -> mc.options.guiScale().get());
            for (int scale : new int[] {1, 3}) {
                onClientRun(() -> {
                    mc.options.guiScale().set(scale);
                    mc.resizeDisplay();
                    tutorialScreen().showChapter(1);
                    tutorialScreen().showStep(4);
                });
                waitTicks(60);
                info("GUI scale " + scale + ": " + onClient(() -> mc.getWindow().getGuiScaledWidth() + "x"
                        + mc.getWindow().getGuiScaledHeight()));
                shot("tutorial_scale" + scale);
                if (onClient(() -> tutorialScreen().layout().compact)) {
                    tutorialCompactChecks(scale);
                }
            }
            onClientRun(() -> {
                mc.options.guiScale().set(oldScale);
                mc.resizeDisplay();
            });
            waitTicks(5);

            tutorialAnimationChecks();

            // Keyboard: Right goes on, Left goes back, Esc closes.

            onClientRun(() -> {
                tutorialScreen().showChapter(0);
                tutorialScreen().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT, 0, 0);
            });
            check(onClient(() -> tutorialScreen().stepIndex()) == 1, "Right did not go to step 2");
            onClientRun(() -> tutorialScreen().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT, 0, 0));
            check(onClient(() -> tutorialScreen().stepIndex()) == 0, "Left did not go back to step 1");
            onClientRun(() -> tutorialScreen().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0));
            waitTicks(3);
            check(onClient(() -> mc.screen == null), "Esc did not close the tutorial");

            tutorialFromStudioChecks();
            checkLogClean("the tutorial");
        }

        /** Shows the chapter with this id in the open tutorial; fails when the tutorial has no such chapter. */
        private void showTutorialChapter(String id) throws Exception {
            int chapters = onClient(() -> tutorialScreen().chapterCount());
            for (int c = 0; c < chapters; c++) {
                int index = c;
                onClientRun(() -> tutorialScreen().showChapter(index));
                if (id.equals(onClient(() -> tutorialScreen().chapterId()))) {
                    return;
                }
            }
            throw new AssertionError("the tutorial has no chapter '" + id + "'");
        }

        /**
         * The compact layout (small GUI-scaled sizes): everything is where {@code TutorialLayout} says without
         * overlapping, and the chapter list is a drawer that the Chapters button opens and Esc or a pick closes.
         */
        private void tutorialCompactChecks(int scale) throws Exception {
            String at = " at GUI scale " + scale;
            check(onClient(() -> {
                var l = tutorialScreen().layout();
                return l.mainX == 4 && l.mainW == tutorialScreen().width - 8 && l.sceneH >= 96
                        && l.barY + l.barH <= tutorialScreen().height && l.chaptersW > 0;
            }), "compact layout is off" + at);
            check(onClient(() -> find(mc.screen.children(), AAScrollList.class, list -> true) == null),
                    "the chapter list is showing with the drawer closed" + at);
            onClientRun(() -> {
                var l = tutorialScreen().layout();
                click(l.chaptersX + 3.0, l.controlY + 3.0);
            });
            waitTicks(3);
            check(onClient(() -> tutorialScreen().drawerOpen()), "the Chapters button did not open the drawer" + at);
            check(onClient(() -> {
                var list = find(mc.screen.children(), AAScrollList.class, any -> true);
                var l = tutorialScreen().layout();
                return list != null && list.getX() >= l.listX && list.getY() + list.getHeight() <= l.barY
                        && list.getX() + list.getWidth() <= l.listX + l.listW;
            }), "the drawer's list is not inside the drawer" + at);
            shot("tutorial_scale" + scale + "_drawer");
            onClientRun(() -> tutorialScreen().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0));
            waitTicks(3);
            check(onClient(() -> tutorialScreen() != null && !tutorialScreen().drawerOpen()),
                    "Esc with the drawer open should close the drawer and keep the tutorial" + at);
            // A click on the scene with the drawer open only closes the drawer.
            onClientRun(() -> {
                var l = tutorialScreen().layout();
                click(l.chaptersX + 3.0, l.controlY + 3.0);
            });
            waitTicks(3);
            onClientRun(() -> {
                var l = tutorialScreen().layout();
                click(l.sceneX + l.sceneW - 10.0, l.sceneY + l.sceneH / 2.0);
            });
            waitTicks(3);
            check(onClient(() -> tutorialScreen() != null && !tutorialScreen().drawerOpen()),
                    "a click beside the open drawer should close it" + at);
        }

        /**
         * What the scene draws, read back from the renderer: a scripted walker's limbs swing while it moves and rest
         * when it stops, a standing mob never swings, and redstone dust is drawn with the power the step scripts,
         * including a change in the middle of a step.
         */
        private void tutorialAnimationChecks() throws Exception {
            // entity_binding step 3: a zombie walks for 75 ticks from tick 0 while the player stands.
            showTutorialChapter("entity_binding");
            onClientRun(() -> tutorialScreen().showStep(0));
            waitTicks(12);
            check(onClient(() -> tutorialScreen().limbSpeedNow() == 0f && tutorialScreen().limbPositionNow() == 0f),
                    "a mob that stands still is animating: swing " + onClient(() -> tutorialScreen().limbSpeedNow()));
            onClientRun(() -> tutorialScreen().showStep(2));
            waitTicks(20);
            float swing = onClient(() -> tutorialScreen().limbSpeedNow());
            float phase1 = onClient(() -> tutorialScreen().limbPositionNow());
            waitTicks(20);
            float phase2 = onClient(() -> tutorialScreen().limbPositionNow());
            info("walking zombie: limb swing " + swing + ", phase " + phase1 + " -> " + phase2 + " over 20 ticks");
            check(swing > 0.05f, "the walking zombie glides: limb swing " + swing);
            check(phase2 > phase1 + 0.5f, "the walk cycle is not advancing: phase " + phase1 + " -> " + phase2);
            shot("tutorial_walk_cycle");
            waitTicks(60);
            check(onClient(() -> tutorialScreen().limbSpeedNow() == 0f),
                    "the zombie has arrived but still swings: " + onClient(() -> tutorialScreen().limbSpeedNow()));

            // redstone_binding: unpowered in step 2; step 3 flips the lever at tick 20 and the dust follows.
            showTutorialChapter("redstone_binding");
            onClientRun(() -> tutorialScreen().showStep(1));
            waitTicks(8);
            int resting = onClient(() -> tutorialScreen().drawnDustPower(2, 1, 4));
            check(resting == 0, "the dust at [2,1,4] should be drawn unpowered in step 2, got power " + resting);
            onClientRun(() -> tutorialScreen().showStep(2));
            waitTicks(6);
            int before = onClient(() -> tutorialScreen().drawnDustPower(2, 1, 4));
            waitTicks(60);
            int near = onClient(() -> tutorialScreen().drawnDustPower(2, 1, 4));
            int far = onClient(() -> tutorialScreen().drawnDustPower(6, 1, 4));
            info("redstone dust drawn with power " + before + " before the lever, then " + near + " (near) and " + far
                    + " (far)");
            check(before == 0, "the dust is powered before the lever flips: " + before);
            check(near == 15 && far == 11, "the dust is not drawn with its scripted power: near " + near + " (want 15), "
                    + "far " + far + " (want 11)");
            check(onClient(() -> tutorialScreen().drawnDustPower(7, 1, 4)) == -1, "the lamp is not dust");
            shot("tutorial_dust_powered");
        }

        /**
         * Opened from the Studio's Tutorial button, the tutorial shows the way back and closing it (Esc, then the
         * button) returns to the very same Studio screen. Opened by command it closes to the game (checked above).
         */
        private void tutorialFromStudioChecks() throws Exception {
            onClientRun(() -> {
                ClientSelection.clearAll();
                StudioOpener.openFromAir();
            });
            waitTicks(5);
            check(onClient(() -> mc.screen instanceof AcousticStudioScreen), "the Studio did not open");
            Screen studio = onClient(() -> mc.screen);
            for (int round = 0; round < 2; round++) {
                boolean byEscape = round == 0;
                onClientRun(() -> {
                    var button = find(mc.screen.children(), AAButton.class, btn -> btn.getMessage().getContents()
                            instanceof TranslatableContents c
                            && c.getKey().equals("tooltip.acoustic_architect.tutorial.open"));
                    check(button != null, "the Studio has no Tutorial button");
                    click(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
                });
                waitClient("the tutorial opened from the Studio", 5_000, () -> tutorialScreen() != null);
                check(onClient(() -> tutorialScreen().parentScreen()) == studio,
                        "the tutorial does not remember the Studio it was opened from");
                AAButton way = onClient(() -> find(mc.screen.children(), AAButton.class, btn -> btn.getMessage()
                        .getContents() instanceof TranslatableContents c
                        && c.getKey().equals("screen.acoustic_architect.tutorial.back_to_studio") && btn.getWidth() > 16));
                check(way != null, "no Back to Studio button in a tutorial opened from the Studio");
                if (byEscape) {
                    waitTicks(10);
                    shot("tutorial_from_studio");
                    onClientRun(() -> tutorialScreen().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0));
                } else {
                    onClientRun(() -> click(way.getX() + way.getWidth() / 2.0, way.getY() + way.getHeight() / 2.0));
                }
                waitTicks(5);
                check(onClient(() -> mc.screen) == studio, (byEscape ? "Esc" : "Back to Studio")
                        + " did not return to the same Studio screen, got " + onClient(() -> mc.screen));
            }
            onClientRun(() -> mc.setScreen(null));
            waitTicks(3);
        }

        // ---- steps 20-23: datapack zones, vanilla preload, the Studio's Muted list, the Studio playhead -------------------

        private static void deleteTree(Path root) throws IOException {
            if (!Files.exists(root)) {
                return;
            }
            List<Path> all;
            try (java.util.stream.Stream<Path> walk = Files.walk(root)) {
                all = new ArrayList<>(walk.toList());
            }
            for (int i = all.size() - 1; i >= 0; i--) {
                Files.deleteIfExists(all.get(i));
            }
        }

        /** Writes the e2e datapack: one {@code acoustic_zones} file holding {@code relative} placed at {@code origin}. */
        private static void writeZoneDatapack(Path packDir, BlockPos origin, AcousticZone relative) throws IOException {
            Path zones = packDir.resolve("data").resolve("e2e_acoustic").resolve(
                    net.acousticarchitect.server.pack.DatapackZones.DIRECTORY);
            Files.createDirectories(zones);
            Files.writeString(packDir.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":15,\"description\":\"Acoustic Architect e2e zones\"}}");
            net.acousticarchitect.pack.ZonePack pack = new net.acousticarchitect.pack.ZonePack(
                    net.acousticarchitect.pack.ZonePack.VERSION, origin, null, List.of(relative), List.of(), List.of());
            Files.writeString(zones.resolve("hall.json"), pack.toJson().toString());
        }

        // ---- step 20: datapack zones ----------------------------------------------------------------------------------

        private void stepDatapackZones() throws Exception {
            BlockPos origin = home.offset(0, 0, -40);
            // DatapackPlan: ids are nameUUIDFromBytes("<namespace>:<file path>#<index>").
            UUID id = UUID.nameUUIDFromBytes("e2e_acoustic:hall#0".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ZoneShape expected = new ZoneShape.Box(origin.offset(-3, -1, -3), origin.offset(3, 4, 3));
            AcousticZone relative = AcousticZone.create(new UUID(7L, 7L), "e2e",
                            new ZoneShape.Box(new BlockPos(-3, -1, -3), new BlockPos(3, 4, 3)))
                    .withLabel("E2E Datapack").withChannel(Channel.AMBIENT).withFades(500, 500)
                    .withCue(loopCue("E2E datapack loop", List.of(musicClip(
                            net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP));
            Path packDir = onServer(sv -> sv.getWorldPath(LevelResource.DATAPACK_DIR)).resolve("e2e_acoustic_zones");
            try {
                deleteTree(packDir);
                check(onServer(sv -> AcousticSavedData.get(sv.overworld()).getZone(id)) == null,
                        "the datapack zone exists before its datapack does");
                int zonesBefore = onServer(sv -> AcousticSavedData.get(sv.overworld()).zones().size());
                writeZoneDatapack(packDir, origin, relative);
                info("reload> " + runCommand("reload")); // /reload finds and enables new folders in datapacks/
                long serverMs = waitServer("the datapack zone on the server", 30_000,
                        sv -> AcousticSavedData.get(sv.overworld()).getZone(id) != null);
                AcousticZone saved = onServer(sv -> AcousticSavedData.get(sv.overworld()).getZone(id));
                check(net.acousticarchitect.server.ZoneRules.DATAPACK_OWNER.equals(saved.ownerUuid()),
                        "datapack zone owner is " + saved.ownerUuid() + ", not the datapack owner");
                check(saved.shape().equals(expected), "datapack zone is at " + saved.shape() + ", wanted " + expected);
                long clientMs = waitClient("the datapack zone in ClientZoneCache", 10_000,
                        () -> ClientZoneCache.get().zone(id) != null);
                AcousticZone cached = onClient(() -> ClientZoneCache.get().zone(id));
                check(cached.shape().equals(expected), "client has the zone at " + cached.shape() + ", wanted " + expected);
                check(cached.label().equals("E2E Datapack") && cached.channel() == Channel.AMBIENT
                        && cached.cue().mode() == PlaybackMode.LOOP, "client copy differs: " + cached);
                check(onServer(sv -> AcousticSavedData.get(sv.overworld()).zones().size()) == zonesBefore + 1,
                        "the datapack added more than one zone");
                info("datapack zone " + id + " on the server " + serverMs + " ms after /reload, on the client " + clientMs
                        + " ms later, at " + cached.shape());
                // It is a real zone at that place: standing in it plays it.
                enter(origin);
                long playMs = waitClient("the datapack zone to play", 8_000,
                        () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Datapack"));
                info("standing at the datapack origin: zone audible after " + playMs + " ms");
                leaveToHome();
                waitClient("the datapack zone to stop", 8_000, () -> !playing(AcousticMixer.get().nowPlaying(), "E2E Datapack"));

                // A changed file updates the same zone in place on the next reload.
                writeZoneDatapack(packDir, origin, relative.withLabel("E2E Datapack 2"));
                runCommand("reload");
                waitClient("the relabelled datapack zone on the client", 30_000, () -> {
                    AcousticZone z = ClientZoneCache.get().zone(id);
                    return z != null && z.label().equals("E2E Datapack 2");
                });
                check(onServer(sv -> AcousticSavedData.get(sv.overworld()).zones().size()) == zonesBefore + 1,
                        "editing the datapack file added a second zone instead of updating the first");
                check(onClient(() -> ClientZoneCache.get().zone(id)).shape().equals(expected),
                        "the zone moved when only its label changed");

                // Removing the datapack removes the zone.
                waitTicks(20); // let the reload above finish swapping its resources in
                deleteTree(packDir);
                runCommand("reload");
                long goneServer = waitServer("the datapack zone to leave the server", 30_000,
                        sv -> AcousticSavedData.get(sv.overworld()).getZone(id) == null);
                long goneClient = waitClient("the datapack zone to leave ClientZoneCache", 10_000,
                        () -> ClientZoneCache.get().zone(id) == null);
                check(onServer(sv -> AcousticSavedData.get(sv.overworld()).zones().size()) == zonesBefore,
                        "zone count did not return to " + zonesBefore + " after the datapack was removed");
                info("datapack removed: zone gone from the server after " + goneServer + " ms, from the client " + goneClient
                        + " ms later");
                checkLogClean("datapack zones");
            } finally {
                quietly("leave the datapack zone", this::leaveToHome);
                quietly("delete the e2e datapack", () -> deleteTree(packDir));
                quietly("drop a left-over datapack zone", () -> {
                    if (onServer(sv -> AcousticSavedData.get(sv.overworld()).getZone(id)) != null) {
                        runCommand("reload");
                        waitServer("the left-over datapack zone to go", 30_000,
                                sv -> AcousticSavedData.get(sv.overworld()).getZone(id) == null);
                    }
                });
            }
        }

        // ---- step 21: vanilla static-clip preload -------------------------------------------------------------------

        private void stepPreload() throws Exception {
            BlockPos center = home.offset(40, 0, -40);
            // One file behind the event (no random variant) and a range no other step uses, so the decoded buffer for
            // this clip cannot be in the static cache yet: a new decode can only be this zone's preload.
            ClipRange range = new ClipRange(0L, 9_999L, 0L, 0f, 0);
            SoundCueProfile cue = new SoundCueProfile("E2E preload sting", List.of(new CueClip(
                    new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:block.note_block.pling")), range)),
                    PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            AcousticZone z = AcousticZone.create(owner, name,
                            new ZoneShape.Box(center.offset(-3, -1, -3), center.offset(3, 4, 3)))
                    .withLabel("E2E Preload").withChannel(Channel.SFX).withFades(0, 0).withCue(cue);
            UUID id = z.id();
            try {
                leaveToHome(); // about 50 blocks from the zone: outside it, inside syncPreloadRadius (default 96)
                net.acousticarchitect.client.audio.StaticPcmCache cache = net.acousticarchitect.client.audio.StaticPcmCache.get();
                long prepared0 = onClient(cache::preparedCount);
                int clips0 = onClient(cache::cachedClips);
                putZone(z);
                // The preload pass runs every 40 ticks; the first one only probes the file's header, the next decodes.
                long ms = waitClient("the preload to decode the zone's vanilla clip", 30_000,
                        () -> cache.preparedCount() > prepared0);
                long prepared1 = onClient(cache::preparedCount);
                int clips1 = onClient(cache::cachedClips);
                check(clips1 > 0, "a clip was decoded but the static cache holds none");
                check(onClient(() -> instancesFor(id).isEmpty())
                        && !playing(nowPlaying(), "E2E Preload"), "the zone played although the player never entered it");
                info("preloaded " + (prepared1 - prepared0) + " static clip(s) " + ms + " ms after the zone synced, without "
                        + "entering it (cache: " + clips0 + " -> " + clips1 + " clips, " + onClient(cache::cachedBytes)
                        + " bytes)");
                // Entering plays the sting from the preloaded buffer: the engine is served from the cache and nothing
                // is decoded again.
                long served0 = onClient(cache::servedCount);
                enter(center);
                long playMs = waitClient("the sting to be served from the static cache", 8_000,
                        () -> cache.servedCount() > served0);
                waitTicks(10);
                long prepared2 = onClient(cache::preparedCount);
                info("entered the zone: sting served from the static cache after " + playMs + " ms; decodes since the "
                        + "preload: " + (prepared2 - prepared1));
                check(prepared2 == prepared1, "entering the zone decoded the clip again (" + (prepared2 - prepared1)
                        + " new decode(s)): the preloaded buffer was not the one played");
                checkLogClean("vanilla preload");
            } finally {
                quietly("leave the preload zone", this::leaveToHome);
                quietly("delete the preload zone", () -> removeZone(id));
            }
        }

        // ---- step 22: the Studio's Muted list ---------------------------------------------------------------------------

        private static boolean messageIs(net.minecraft.client.gui.components.AbstractWidget widget, String key) {
            return widget.getMessage().getContents() instanceof TranslatableContents c && c.getKey().equals(key);
        }

        /** The Studio drawer's Muted list, or null while the drawer is collapsed. Client thread. */
        @Nullable
        @SuppressWarnings({"rawtypes", "unchecked"})
        private AAScrollList mutedList() {
            if (!(mc.screen instanceof AcousticStudioScreen)) {
                return null;
            }
            return find(mc.screen.children(), AAScrollList.class,
                    l -> messageIs(l, "screen.acoustic_architect.drawer.muted.list"));
        }

        private static boolean listed(List<? extends String> strings, UUID id) {
            for (String s : strings) {
                if (id.equals(net.acousticarchitect.client.audio.Mutes.parse(s))) {
                    return true;
                }
            }
            return false;
        }

        private void stepUnmute() throws Exception {
            BlockPos center = home.offset(40, 0, 40);
            List<String> creatorsWas = onClient(() -> new ArrayList<String>(AAConfig.CLIENT.mutedCreators.get()));
            List<String> zonesWas = onClient(() -> new ArrayList<String>(AAConfig.CLIENT.mutedZones.get()));
            UUID[] made = new UUID[1];
            try {
                // An empty blocklist, so the zone muted here is the list's only row.
                onClientRun(() -> {
                    AAConfig.CLIENT.mutedCreators.set(List.<String>of());
                    AAConfig.CLIENT.mutedZones.set(List.<String>of());
                });
                waitTicks(25); // the mixer re-reads the config lists every 20 ticks
                AcousticZone z = makeZone("E2E Mute", center, loopCue("E2E mute loop", List.of(musicClip(
                        net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP),
                        net.acousticarchitect.core.zone.ZoneAcoustics.NONE);
                UUID id = z.id();
                made[0] = id;
                enter(center);
                waitClient("the zone to play", 8_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Mute"));
                // Mute it the way the drawer's Now Playing row does.
                onClientRun(() -> AcousticMixer.get().muteZone(id));
                long mutedMs = waitClient("the muted zone to stop", 8_000,
                        () -> !playing(AcousticMixer.get().nowPlaying(), "E2E Mute"));
                check(onClient(() -> listed(AAConfig.CLIENT.mutedZones.get(), id)), "the mute was not saved to the config list");
                waitTicks(30);
                check(!playing(nowPlaying(), "E2E Mute"), "the muted zone started again while the player stood inside it");
                info("zone muted: silent after " + mutedMs + " ms and still silent 30 ticks later");

                onClientRun(() -> {
                    ClientSelection.clearAll();
                    StudioOpener.openFromAir();
                });
                check(onClient(() -> mc.screen instanceof AcousticStudioScreen), "the Studio did not open");
                waitTicks(5);
                if (onClient(() -> mutedList() == null)) {
                    // Narrow window: the drawer starts as a rail. Open it with its own button.
                    onClientRun(() -> {
                        AAButton show = find(mc.screen.children(), AAButton.class,
                                b -> messageIs(b, "screen.acoustic_architect.drawer.show"));
                        check(show != null, "no Muted list and no button to open the drawer");
                        click(show.getX() + show.getWidth() / 2.0, show.getY() + show.getHeight() / 2.0);
                    });
                }
                waitClient("the Muted list with the zone's row", 5_000, () -> {
                    var list = mutedList();
                    return list != null && list.rowCount() == 1;
                });
                waitTicks(5);
                shot("studio_muted");
                // Click the speaker at the right end of the row (the 14 px unmute area).
                onClientRun(() -> {
                    var list = mutedList();
                    check(list != null && list.rowCount() == 1, "the Muted list changed before the click");
                    click(list.getX() + list.getWidth() - 1 - 7.0, list.getY() + 1 + 8.0);
                });
                check(onClient(() -> !listed(AAConfig.CLIENT.mutedZones.get(), id)),
                        "clicking the row's speaker left the zone in the config list");
                waitClient("the Muted list to be empty", 5_000, () -> {
                    var list = mutedList();
                    return list != null && list.rowCount() == 0;
                });
                long backMs = waitClient("the unmuted zone to play again", 8_000,
                        () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Mute"));
                info("unmuted from the Studio's Muted list: row gone, zone audible again after " + backMs + " ms");
                onClientRun(() -> mc.setScreen(null));
                checkLogClean("the Studio's Muted list");
            } finally {
                quietly("close the Studio", () -> onClientRun(() -> {
                    if (mc.screen instanceof AcousticStudioScreen) {
                        mc.setScreen(null);
                    }
                }));
                quietly("restore the mute lists", () -> onClientRun(() -> {
                    AAConfig.CLIENT.mutedCreators.set(creatorsWas);
                    AAConfig.CLIENT.mutedZones.set(zonesWas);
                    AAConfig.CLIENT.mutedZones.save();
                }));
                quietly("leave the mute zone", this::leaveToHome);
                if (made[0] != null) {
                    quietly("delete the mute zone", () -> removeZone(made[0]));
                }
            }
        }

        // ---- step 23: Studio playhead ------------------------------------------------------------------------------------

        /** {@code [System.nanoTime(), playhead frame, playing ? 1 : 0]} from one moment on the client thread. */
        private long[] playheadSample(ClipEditor editor) throws Exception {
            return onClient(() -> {
                long frame = editor.playheadFrame(); // also keeps the probe measuring, as a rendered frame would
                return new long[] {System.nanoTime(), frame, editor.isPlaying() ? 1L : 0L};
            });
        }

        /** Uploads a fixture clip through the Studio's importer and returns its source. Uploads must be allowed. */
        private AudioSourceRef.Custom importFixture(String fileName) throws Exception {
            Path fixture = Path.of(FIXTURES).resolve(fileName);
            check(Files.isRegularFile(fixture), "missing fixture " + fixture);
            List<AudioImporter.Progress> progress = java.util.Collections.synchronizedList(new ArrayList<>());
            onClientRun(() -> ClipEditors.importer().importFiles(List.of(fixture), progress::add));
            long deadline = System.nanoTime() + 30_000_000_000L;
            AudioImporter.Progress last = null;
            while (System.nanoTime() < deadline) {
                last = progress.isEmpty() ? null : progress.get(progress.size() - 1);
                if (last != null && (last.stage() == AudioImporter.Stage.DONE || last.stage() == AudioImporter.Stage.FAILED)) {
                    break;
                }
                Thread.sleep(20);
            }
            check(last != null && last.stage() == AudioImporter.Stage.DONE, "import did not finish: " + last);
            return last.result();
        }

        private void stepPlayhead() throws Exception {
            // The playhead must follow what is heard. The preview stream is decoded up to four seconds ahead of the
            // speakers, so a playhead that counted decoded audio would sit seconds ahead of real time; the probe reads
            // the OpenAL source instead. Tolerance: 150 ms. A reading is at most one 50 ms measurement interval old and
            // is carried forward by the clock, the sample is taken a client frame after it was asked for, and OpenAL
            // reports its position in mixer blocks of about 20 ms; 150 ms covers those with room to spare and is far
            // below the error this guards against.
            final long toleranceMs = 150L;
            boolean uploadsWas = AAConfig.SERVER.allowCustomUploads.get();
            int logBefore = readLog().size();
            AAConfig.SERVER.allowCustomUploads.set(true);
            onServer(sv -> {
                ServerPlayer p = player(sv);
                AANetwork.sendTo(p, AudioService.settingsFor(p));
                return null;
            });
            ClipEditor[] opened = new ClipEditor[1];
            try {
                waitClient("uploads to be allowed", 5_000, () -> ClipEditors.importer().uploadsAllowed());
                // The 8 s fixture: the copy step 7 uploaded when it ran in this session, otherwise uploaded here.
                AudioSourceRef.Custom custom = uploadedCustom != null ? uploadedCustom : importFixture("long_mono_8s.ogg");
                ClipEditor editor = onClient(() -> ClipEditors.open(custom, ClipRange.FULL));
                opened[0] = editor;
                waitClient("the editor to be READY", 15_000, () -> editor.state() == ClipEditor.LoadState.READY);
                long rate = editor.sampleRate();
                long total = editor.totalFrames();
                check(rate > 0 && total >= 6 * rate, "the fixture should be about 8 s long, got " + total + " frames @" + rate);
                onClientRun(() -> {
                    editor.setStartFrame(0L);
                    editor.setEndFrame(editor.totalFrames());
                    editor.seek(0L);
                });
                long[] idle = playheadSample(editor);
                check(idle[1] == 0L && idle[2] == 0L, "the playhead is not parked at 0 before playing: frame " + idle[1]);
                long asked = onClient(() -> {
                    long t = System.nanoTime();
                    editor.playSelection();
                    return t;
                });
                check(onClient(editor::isPlaying), "playSelection() did not start the preview");

                // Wait until something is heard, then let 0.4 s pass so the first measurements have settled.
                long[] first = null;
                long startDeadline = System.nanoTime() + 5_000_000_000L;
                while (System.nanoTime() < startDeadline) {
                    long[] s = playheadSample(editor);
                    if (s[1] >= 2 * rate / 5) {
                        first = s;
                        break;
                    }
                    Thread.sleep(15);
                }
                check(first != null, "the playhead did not reach 0.4 s within 5 s of playSelection()");
                double startLagMs = (first[0] - asked) / 1.0e6 - first[1] * 1000.0 / rate;
                // From here, about 2 s of samples: the playhead never runs backwards, is never ahead of the time since
                // play was asked for (a decoded-bytes playhead would be), and advances as fast as the clock.
                long prev = first[1];
                double worstMs = 0.0;
                int samples = 0;
                long[] s = first;
                while ((s[0] - first[0]) < 2_000_000_000L) {
                    Thread.sleep(25);
                    s = playheadSample(editor);
                    check(s[2] == 1L, "the preview stopped after " + (s[0] - first[0]) / 1_000_000L + " ms");
                    check(s[1] >= prev, "the playhead ran backwards: " + prev + " -> " + s[1]);
                    prev = s[1];
                    double playheadMs = s[1] * 1000.0 / rate;
                    double sinceAskedMs = (s[0] - asked) / 1.0e6;
                    check(playheadMs <= sinceAskedMs + toleranceMs, "the playhead is at " + Math.round(playheadMs)
                            + " ms only " + Math.round(sinceAskedMs) + " ms after play was asked for: it is ahead of what "
                            + "can have been heard");
                    double driftMs = (s[1] - first[1]) * 1000.0 / rate - (s[0] - first[0]) / 1.0e6;
                    worstMs = Math.max(worstMs, Math.abs(driftMs));
                    samples++;
                }
                double elapsedMs = (s[0] - first[0]) / 1.0e6;
                double advancedMs = (s[1] - first[1]) * 1000.0 / rate;
                info("playhead: start lag " + Math.round(startLagMs) + " ms; over " + Math.round(elapsedMs) + " ms of real time it "
                        + "advanced " + Math.round(advancedMs) + " ms (" + samples + " samples, worst drift "
                        + Math.round(worstMs) + " ms, tolerance " + toleranceMs + " ms)");
                check(Math.abs(advancedMs - elapsedMs) <= toleranceMs, "after " + Math.round(elapsedMs) + " ms the playhead "
                        + "had advanced " + Math.round(advancedMs) + " ms (tolerance " + toleranceMs + " ms)");
                check(worstMs <= toleranceMs, "the playhead drifted " + Math.round(worstMs) + " ms from real time on the way "
                        + "(tolerance " + toleranceMs + " ms)");
                check(startLagMs >= -toleranceMs && startLagMs < 1_500.0, "the playhead started " + Math.round(startLagMs)
                        + " ms behind the play request (expected 0 to 1500 ms of start-up)");
                // Stop parks it where it was heard.
                onClientRun(editor::stop);
                long[] parked = playheadSample(editor);
                check(parked[2] == 0L, "still playing after stop()");
                check(parked[1] >= s[1] && parked[1] <= s[1] + rate / 2, "stop() parked the playhead at frame " + parked[1]
                        + ", it was last heard at " + s[1]);
                waitTicks(5);
                check(playheadSample(editor)[1] == parked[1], "the parked playhead moved");
                // The probe must have measured the source itself, not fallen back to the decoded-bytes estimate.
                List<String> log = readLog();
                for (int i = Math.min(logBefore, log.size()); i < log.size(); i++) {
                    check(!log.get(i).contains("Studio playhead falls back"), "the playhead probe gave up: " + log.get(i));
                }
                checkLogClean("the Studio playhead");
            } finally {
                ClipEditor editor = opened[0];
                if (editor != null) {
                    quietly("close the editor", () -> onClientRun(editor::close));
                }
                quietly("restore allowCustomUploads", () -> {
                    AAConfig.SERVER.allowCustomUploads.set(uploadsWas);
                    onServer(sv -> {
                        ServerPlayer p = player(sv);
                        AANetwork.sendTo(p, AudioService.settingsFor(p));
                        return null;
                    });
                });
            }
        }

        // ---- step 9: commands ---------------------------------------------------------------------------------------------

        private void stepCommands() throws Exception {
            List<String> list = runCommand("acoustic list 64");
            check(!list.isEmpty(), "/acoustic list 64 printed nothing");
            for (String line : list) {
                info("list> " + line);
            }
            String name = onClient(() -> mc.player.getGameProfile().getName());
            List<String> quota = runCommand("acoustic quota " + name);
            check(!quota.isEmpty(), "/acoustic quota printed nothing");
            for (String line : quota) {
                info("quota> " + line);
            }
            boolean mentionsZone = false;
            for (String line : list) {
                mentionsZone |= line.contains("E2E Music") || line.contains(zoneId.toString().substring(0, 8));
            }
            check(mentionsZone, "the zone is missing from /acoustic list 64");
        }

        /** Spells out translation key and arguments (the dev run shows raw keys when the lang file lacks them). */
        private static String flatten(Component c) {
            StringBuilder sb = new StringBuilder();
            if (c.getContents() instanceof TranslatableContents t) {
                sb.append(t.getKey()).append('(');
                for (Object arg : t.getArgs()) {
                    sb.append(arg instanceof Component ac ? flatten(ac) : String.valueOf(arg)).append(", ");
                }
                sb.append(')');
            } else {
                sb.append(c.plainCopy().getString());
            }
            for (Component sibling : c.getSiblings()) {
                sb.append(flatten(sibling));
            }
            return sb.toString();
        }

        private List<String> runCommand(String command) throws Exception {
            List<String> lines = new ArrayList<>();
            onServer(sv -> {
                ServerPlayer p = player(sv);
                CommandSource capture = new CommandSource() {
                    @Override
                    public void sendSystemMessage(Component message) {
                        synchronized (lines) {
                            lines.add(flatten(message));
                        }
                    }

                    @Override
                    public boolean acceptsSuccess() {
                        return true;
                    }

                    @Override
                    public boolean acceptsFailure() {
                        return true;
                    }

                    @Override
                    public boolean shouldInformAdmins() {
                        return false;
                    }
                };
                CommandSourceStack stack = new CommandSourceStack(capture, p.position(), p.getRotationVector(), p.serverLevel(), 4,
                        p.getName().getString(), p.getDisplayName(), sv, p);
                sv.getCommands().performPrefixedCommand(stack, command);
                return null;
            });
            synchronized (lines) {
                return new ArrayList<>(lines);
            }
        }

        // ---- step 10: persistence ------------------------------------------------------------------------------------------

        private void stepPersistence() throws Exception {
            onClientRun(() -> mc.setScreen(null));
            onServer(sv -> {
                sv.saveAllChunks(false, true, false);
                return null;
            });
            info("saved; quitting to title");
            // dropAllTasks() inside the disconnect throws away queued client tasks, so nothing is submitted meanwhile.
            mc.execute(() -> {
                mc.level.disconnect();
                mc.clearLevel(new GenericDirtMessageScreen(Component.translatable("menu.savingLevel")));
                mc.setScreen(new TitleScreen());
            });
            long t0 = System.nanoTime();
            while (inWorld || mc.getSingleplayerServer() != null) {
                if ((System.nanoTime() - t0) > 60_000_000_000L) {
                    throw new AssertionError("did not reach the title screen");
                }
                Thread.sleep(50);
            }
            info("on the title screen after " + (System.nanoTime() - t0) / 1_000_000L + " ms; clearing client mirror state is checked next");
            Thread.sleep(1_500);
            check(onClient(() -> ClientZoneCache.get().zones().size() == 0 && ClientZoneCache.get().bindings().size() == 0),
                    "the client cache still holds zones/bindings on the title screen");
            long t1 = System.nanoTime();
            mc.execute(() -> mc.createWorldOpenFlows().loadLevel(new TitleScreen(), WORLD));
            long deadline = System.nanoTime() + 120_000_000_000L;
            while (!(inWorld && mc.player != null && mc.level != null && mc.getSingleplayerServer() != null)) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("the world did not reload");
                }
                Thread.sleep(100);
            }
            info("world reloaded after " + (System.nanoTime() - t1) / 1_000_000L + " ms");
            waitClient("the player to be in the world", 30_000, () -> mc.player != null && mc.player.onGround() && mc.screen == null);
            waitServer("the zone in saved data", 10_000, sv -> AcousticSavedData.get(sv.overworld()).getZone(zoneId) != null);
            check(onServer(sv -> AcousticSavedData.get(sv.overworld()).getBinding(doorBindingId) != null), "door binding lost on the server");
            check(onServer(sv -> AcousticSavedData.get(sv.overworld()).getBinding(redstoneBindingId) != null), "redstone binding lost on the server");
            info("server: zone + 2 bindings back");
            long zms = waitClient("the zone in the client cache", 15_000, () -> ClientZoneCache.get().zone(zoneId) != null);
            waitClient("the door binding in the client cache", 15_000, () -> ClientZoneCache.get().bindings().at(doorPos.asLong()) != null);
            waitClient("the redstone binding in the client cache", 15_000, () -> ClientZoneCache.get().bindings().at(stonePos.asLong()) != null);
            info("client: zone back after " + zms + " ms, both bindings back");
            // The uploaded file survives too.
            check(Files.isRegularFile(audioDir().resolve(uploadedSha + ".ogg")), "uploaded audio missing after reload");
            // The new session still plays things: walk into the zone again.
            double cx = (zoneA.getX() + zoneB.getX() + 1) / 2.0;
            Vec3 now = onClient(() -> mc.player.position());
            homeX = now.x;
            homeY = now.y;
            homeZ = now.z;
            teleport(cx, homeY, homeZ + 0.5, -90f, 0f);
            long playMs = waitClient("the zone to play after reload", 8_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Music"));
            info("zone plays again " + playMs + " ms after re-entering");
            checkLogClean("save/quit/reload");
        }

        // ---- steps 12-18: reverb, layered music, play/stop, audio gc, packs, debug HUD, subtitles --------------------------

        private static final String ZONE_EDIT_FAILED = "server refused the zone: ";

        private SoundCueProfile loopCue(String name, List<CueClip> clips, PlaybackMode mode) {
            return new SoundCueProfile(name, clips, mode, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
        }

        private CueClip musicClip(net.acousticarchitect.core.cue.LayerRule rule) {
            return new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId(MUSIC)), MUSIC_4S, rule);
        }

        /** A 7x6x7 MUSIC zone around {@code center} with fades of 500 ms, uploaded as the Studio would. */
        private AcousticZone makeZone(String label, BlockPos center, SoundCueProfile cue,
                                      net.acousticarchitect.core.zone.ZoneAcoustics acoustics) throws Exception {
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            AcousticZone z = AcousticZone.create(owner, name,
                            new ZoneShape.Box(center.offset(-3, -1, -3), center.offset(3, 4, 3)))
                    .withLabel(label).withChannel(Channel.MUSIC).withFades(500, 500).withCue(cue).withAcoustics(acoustics);
            putZone(z);
            return z;
        }

        private void putZone(AcousticZone z) throws Exception {
            EditResult result = sendEdit(id -> new UpsertZone(id, z));
            check(result.success(), ZONE_EDIT_FAILED + result.translationKey() + " " + result.args());
            waitClient("zone '" + z.label() + "' in the client cache", 5_000, () -> {
                AcousticZone c = ClientZoneCache.get().zone(z.id());
                return c != null && c.acoustics().equals(z.acoustics()) && c.cue().mode() == z.cue().mode();
            });
        }

        private void removeZone(UUID id) throws Exception {
            EditResult result = sendEdit(req -> new net.acousticarchitect.network.c2s.DeleteZone(req, id));
            check(result.success(), "server refused to delete zone " + id + ": " + result.translationKey());
        }

        private void quietly(String what, ThrowingRunnable r) {
            try {
                r.run();
            } catch (Exception | AssertionError e) {
                // a failed cleanup is logged, never allowed to replace the result of the step
                info("cleanup (" + what + ") failed: " + e);
            }
        }

        private interface ThrowingRunnable {
            void run() throws Exception;
        }

        private void enter(BlockPos center) throws Exception {
            teleport(center.getX() + 0.5, homeY, center.getZ() + 0.5, -90f, 0f);
        }

        private void leaveToHome() throws Exception {
            teleport(zoneA.getX() - 10.0, homeY, homeZ, -90f, 12f); // clear of every zone (homeX drifts after step 10)
        }

        /** Client thread only. */
        @SuppressWarnings("unchecked")
        private List<AcousticSoundInstance> instancesFor(UUID sourceId) {
            try {
                if (liveField == null) {
                    liveField = AcousticMixer.class.getDeclaredField("live");
                    liveField.setAccessible(true);
                }
                ObjectArrayList<AcousticSoundInstance> live = (ObjectArrayList<AcousticSoundInstance>) liveField.get(AcousticMixer.get());
                List<AcousticSoundInstance> out = new ArrayList<>();
                for (int i = 0; i < live.size(); i++) {
                    if (live.get(i).source().id().equals(sourceId)) {
                        out.add(live.get(i));
                    }
                }
                return out;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        // ---- step 12: reverb ------------------------------------------------------------------------------------------

        private void stepReverb() throws Exception {
            BlockPos center = home.offset(-40, 0, 0);
            net.acousticarchitect.core.zone.ZoneAcoustics cave =
                    new net.acousticarchitect.core.zone.ZoneAcoustics(net.acousticarchitect.core.zone.ReverbPreset.CAVE, 0.5f);
            AcousticZone z = makeZone("E2E Reverb", center, loopCue("E2E reverb loop", List.of(musicClip(
                    net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP), cave);
            UUID id = z.id();
            try {
                int expect = net.acousticarchitect.client.audio.ReverbRouting.key(
                        net.acousticarchitect.core.zone.ReverbPreset.CAVE, 0.5f);
                check(expect != net.acousticarchitect.client.audio.ReverbRouting.DRY, "CAVE at 0.5 packs to DRY");
                info("expected routing key " + Integer.toHexString(expect) + " (CAVE, send 0.5)");
                check(onClient(() -> instancesFor(id).isEmpty()), "reverb zone sound before entering");
                enter(center);
                waitClient("the reverb zone to play", 8_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Reverb"));
                long routedMs = waitClient("the sound to be routed to the CAVE reverb", 8_000, () -> {
                    for (AcousticSoundInstance i : instancesFor(id)) {
                        if (i.reverbKey() == expect) {
                            return true;
                        }
                    }
                    return false;
                });
                info("reverbKey() == CAVE/0.5 " + routedMs + " ms after the zone played");
                // The sound thread applies the send asynchronously; its result string says what the device did.
                waitClient("an EFX result", 5_000, () -> {
                    String s = AcousticSoundInstance.reverbStatus();
                    return s.contains("send applied") || s.contains("zone reverb is off");
                });
                String status = onClient(AcousticSoundInstance::reverbStatus);
                boolean efx = status.contains("send applied");
                info("reverbStatus(): \"" + status + "\" -> " + (efx ? "device has EFX, the source is routed to an auxiliary slot"
                        : "no usable EFX on this device: clean fallback (sound stays dry, still playing)"));
                check(playingAndAudible(nowPlaying(), "E2E Reverb"), "the sound stopped playing under reverb routing");
                if (efx) {
                    check(!status.contains("AL error"), "EFX reported an error: " + status);
                }
                // Same zone, no reverb: the live sound is un-routed.
                int identityBefore = onClient(() -> System.identityHashCode(instancesFor(id).get(0)));
                putZone(z.withAcoustics(net.acousticarchitect.core.zone.ZoneAcoustics.NONE));
                long dryMs = waitClient("the sound to go dry", 6_000, () -> {
                    List<AcousticSoundInstance> list = instancesFor(id);
                    for (AcousticSoundInstance i : list) {
                        if (i.reverbKey() != net.acousticarchitect.client.audio.ReverbRouting.DRY) {
                            return false;
                        }
                    }
                    return !list.isEmpty();
                });
                int identityAfter = onClient(() -> System.identityHashCode(instancesFor(id).get(0)));
                info("preset NONE: reverbKey() == DRY after " + dryMs + " ms ("
                        + (identityBefore == identityAfter ? "same sound instance un-routed" : "sound was restarted by the edit") + ")");
                check(identityBefore == identityAfter, "changing only the reverb restarted the sound");
                if (efx) {
                    waitClient("the send to be cleared", 5_000, () -> AcousticSoundInstance.reverbStatus().contains("cleared"));
                }
                // And back on.
                putZone(z);
                waitClient("the sound to be routed again", 6_000, () -> {
                    for (AcousticSoundInstance i : instancesFor(id)) {
                        if (i.reverbKey() == expect) {
                            return true;
                        }
                    }
                    return false;
                });
                check(onClient(() -> System.identityHashCode(instancesFor(id).get(0))) == identityBefore,
                        "turning the reverb back on restarted the sound");
                info("preset CAVE again: the same sound is routed again, no restart");
                checkLogClean("zone reverb");
            } finally {
                quietly("leave reverb zone", this::leaveToHome);
                quietly("delete reverb zone", () -> removeZone(id));
            }
        }

        // ---- step 13: layered music -----------------------------------------------------------------------------------

        private void setDayTime(long time) throws Exception {
            onServer(sv -> {
                sv.overworld().setDayTime(time);
                return null;
            });
        }

        private AcousticSoundInstance stem(UUID zoneId, net.acousticarchitect.core.cue.LayerRule rule) {
            for (AcousticSoundInstance i : instancesFor(zoneId)) {
                if (i.clip().layer() == rule) {
                    return i;
                }
            }
            return null;
        }

        private void stepLayered() throws Exception {
            BlockPos center = home.offset(-40, 0, 20);
            net.acousticarchitect.core.cue.LayerRule always = net.acousticarchitect.core.cue.LayerRule.ALWAYS;
            net.acousticarchitect.core.cue.LayerRule night = net.acousticarchitect.core.cue.LayerRule.NIGHT;
            AcousticZone z = makeZone("E2E Layers", center, loopCue("E2E layers", List.of(musicClip(always), musicClip(night)),
                    PlaybackMode.LAYERED), net.acousticarchitect.core.zone.ZoneAcoustics.NONE);
            UUID id = z.id();
            try {
                setDayTime(6000L);
                waitClient("the client to see day", 5_000, () -> !(Math.floorMod(mc.level.getDayTime(), 24000L) >= 13000L
                        && Math.floorMod(mc.level.getDayTime(), 24000L) < 22000L));
                enter(center);
                waitClient("both stems", 10_000, () -> instancesFor(id).size() == 2 && stem(id, always) != null && stem(id, night) != null);
                int soundA = onClient(() -> stem(id, always).soundId());
                int soundB = onClient(() -> stem(id, night).soundId());
                check(soundA == soundB, "stems have different sound ids: " + soundA + " vs " + soundB);
                info("2 sounds share sound id " + soundA);
                waitTicks(25);
                float gainAlways = onClient(() -> stem(id, always).layerGain());
                float gainNight = onClient(() -> stem(id, night).layerGain());
                check(onClient(() -> stem(id, always).layerTargetOn()) && gainAlways > 0.99f, "ALWAYS stem is not at full layer gain: " + gainAlways);
                check(!onClient(() -> stem(id, night).layerTargetOn()) && gainNight < 0.01f, "NIGHT stem is audible by day: " + gainNight);
                info("day: ALWAYS layer gain " + gainAlways + " (target on), NIGHT layer gain " + gainNight + " (target off)");
                // Night: the NIGHT stem's target flips and its gain ramps up (1.5 s).
                setDayTime(18000L);
                long t0 = System.nanoTime();
                waitClient("the NIGHT stem's target to turn on", 8_000, () -> stem(id, night).layerTargetOn());
                info("night: NIGHT stem target on after " + (System.nanoTime() - t0) / 1_000_000L + " ms (time packet <= 1 s, rule check every 10 ticks)");
                float mid = 0f;
                long deadline = System.nanoTime() + 6_000_000_000L;
                float g = 0f;
                while (System.nanoTime() < deadline) {
                    g = onClient(() -> stem(id, night).layerGain());
                    if (g > 0.05f && g < 0.95f) {
                        mid = g;
                    }
                    if (g >= 0.99f) {
                        break;
                    }
                    Thread.sleep(20);
                }
                check(g >= 0.99f, "NIGHT stem gain did not ramp to 1 (stuck at " + g + ")");
                info("NIGHT stem ramped to " + g + (mid > 0f ? " (saw an intermediate gain " + mid + ")" : " (no intermediate sample caught)"));
                check(onClient(() -> stem(id, always).layerGain()) > 0.99f, "ALWAYS stem dipped at night");
                // Day again: ramps back to 0.
                setDayTime(6000L);
                waitClient("the NIGHT stem's target to turn off", 8_000, () -> !stem(id, night).layerTargetOn());
                waitClient("the NIGHT stem to fade to 0", 6_000, () -> stem(id, night).layerGain() < 0.01f);
                info("day again: NIGHT stem faded back to 0");
                check(playingAndAudible(nowPlaying(), "E2E Layers"), "layered zone stopped playing");
                // Leaving fades both stems out.
                leaveToHome();
                waitClient("both stems to fade out", 8_000, () -> {
                    List<AcousticSoundInstance> list = instancesFor(id);
                    for (AcousticSoundInstance i : list) {
                        if (!i.isFadingOut()) {
                            return false;
                        }
                    }
                    return true;
                });
                waitClient("both stems to be gone", 8_000, () -> instancesFor(id).isEmpty());
                info("left the zone: both stems faded out and stopped");
                checkLogClean("layered music");
            } finally {
                quietly("time of day", () -> setDayTime(6000L));
                quietly("leave layered zone", this::leaveToHome);
                quietly("delete layered zone", () -> removeZone(id));
            }
        }

        // ---- step 14: /acoustic play and stop ------------------------------------------------------------------------

        private void stepPlayStop() throws Exception {
            BlockPos pos = home.offset(0, 0, -6);
            onServer(sv -> {
                sv.overworld().setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
                return null;
            });
            AcousticBinding b = binding("E2E Play", new BindingTarget.Block(pos.asLong()), BindingTrigger.BLOCK_INTERACT.bit(),
                    PlaybackMode.LOOP, MUSIC, MUSIC_4S, 2400, AnalogMapping.NONE);
            UUID id = b.id();
            try {
                upsert(b);
                waitClient("the binding in the client cache", 5_000, () -> ClientZoneCache.get().bindings().at(pos.asLong()) != null);
                check(cues(id, BindingTrigger.BLOCK_INTERACT) == 0, "cue before /acoustic play");
                List<String> out = runCommand("acoustic play " + id);
                info("play> " + out);
                check(out.toString().contains("play.done"), "no success message from /acoustic play: " + out);
                waitCueFor(id, BindingTrigger.BLOCK_INTERACT, 1, "/acoustic play", 5_000);
                long liveMs = waitClient("the cue to be playing", 6_000, () -> !instancesFor(id).isEmpty());
                info("binding cue playing " + liveMs + " ms after the cue arrived (LOOP, cooldown is 2400 ticks)");
                // Within the cooldown: the command still plays it.
                out = runCommand("acoustic play " + id);
                check(out.toString().contains("play.done"), "second /acoustic play failed: " + out);
                waitCueFor(id, BindingTrigger.BLOCK_INTERACT, 2, "/acoustic play within the cooldown", 5_000);
                int stopsBefore = sink.stopsOf(id);
                out = runCommand("acoustic stop " + id);
                info("stop> " + out);
                check(out.toString().contains("stop.done"), "no success message from /acoustic stop: " + out);
                long t0 = System.nanoTime();
                while (sink.stopsOf(id) <= stopsBefore) {
                    check((System.nanoTime() - t0) < 5_000_000_000L, "the client never got StopBindingCue");
                    Thread.sleep(10);
                }
                long goneMs = waitClient("the cue to stop", 8_000, () -> instancesFor(id).isEmpty());
                info("StopBindingCue received; sound gone " + goneMs + " ms after the stop was seen");
                out = runCommand("acoustic play 00000000-0000-0000-0000-00000000e2e1");
                check(out.toString().contains("play.unknown"), "unknown id did not fail cleanly: " + out);
                info("unknown id> " + out);
                checkLogClean("/acoustic play and stop");
            } finally {
                quietly("delete play binding", () -> deleteBinding(id));
                quietly("remove stone", () -> onServer(sv -> {
                    sv.overworld().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                    return null;
                }));
            }
        }

        // ---- step 15: /acoustic audio gc (preview only) --------------------------------------------------------------

        private void stepAudioGc() throws Exception {
            check(uploadedSha != null && bakedSha != null, "step 7 did not leave an uploaded and a baked clip");
            Object[] expected = onServer(sv -> {
                AudioService audio = AudioService.current();
                List<net.acousticarchitect.core.cue.SoundCueProfile> cues = new ArrayList<>();
                for (ServerLevel level : sv.getAllLevels()) {
                    AcousticSavedData data = AcousticSavedData.get(level);
                    for (AcousticZone zone : data.zones().values()) {
                        cues.add(zone.cue());
                    }
                    for (AcousticBinding binding : data.bindings().values()) {
                        cues.add(binding.cue());
                    }
                }
                java.util.Set<String> referenced = net.acousticarchitect.server.audio.AudioGc.referencedHashes(cues);
                List<String> doomed = net.acousticarchitect.server.audio.AudioGc.unreferenced(audio.storedHashes(), referenced,
                        audio.activeUploadHashes());
                return new Object[] {doomed, referenced};
            });
            @SuppressWarnings("unchecked")
            List<String> doomed = (List<String>) expected[0];
            @SuppressWarnings("unchecked")
            java.util.Set<String> referenced = (java.util.Set<String>) expected[1];
            info("independent count: " + doomed.size() + " unreferenced stored file(s); referenced hashes: " + referenced.size());
            check(doomed.contains(uploadedSha) == !referenced.contains(uploadedSha), "uploaded clip bookkeeping inconsistent");
            check(doomed.contains(bakedSha) == !referenced.contains(bakedSha), "baked clip bookkeeping inconsistent");
            List<String> out = runCommand("acoustic audio gc");
            for (String line : out) {
                info("gc> " + line);
            }
            String all = String.join("\n", out);
            if (doomed.isEmpty()) {
                check(all.contains("audio.gc.none"), "expected the 'none' message: " + all);
            } else {
                check(all.contains("audio.gc.preview(" + doomed.size() + ","), "preview does not report " + doomed.size() + " file(s): " + all);
                check(all.contains("audio.gc.confirm"), "preview has no confirm hint: " + all);
                check(all.contains(doomed.get(0).substring(0, 8)), "preview does not list " + doomed.get(0).substring(0, 8));
                for (String sha : doomed) {
                    boolean exists = Files.isRegularFile(audioDir().resolve(sha + ".ogg")) || Files.isRegularFile(audioDir().resolve(sha + ".wav"));
                    check(exists, "the preview deleted " + sha);
                }
            }
            checkLogClean("/acoustic audio gc");
        }

        // ---- step 16: zone packs --------------------------------------------------------------------------------------

        private void stepPack() throws Exception {
            BlockPos center = home.offset(0, 0, 40);
            AcousticZone z = makeZone("E2E Pack", center, loopCue("E2E pack loop", List.of(musicClip(
                    net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP),
                    new net.acousticarchitect.core.zone.ZoneAcoustics(net.acousticarchitect.core.zone.ReverbPreset.HALL, 0.3f));
            UUID origId = z.id();
            Path zip = onServer(sv -> sv.getWorldPath(LevelResource.ROOT).resolve("acoustic_architect").resolve("packs")
                    .resolve("e2e_pack.zip"));
            java.util.Set<UUID> zonesBefore = new java.util.HashSet<>();
            java.util.Set<UUID> bindingsBefore = new java.util.HashSet<>();
            try {
                Files.deleteIfExists(zip);
                enter(center);
                BlockPos origin = onServer(sv -> player(sv).blockPosition());
                List<String> out = runCommand("acoustic export e2e_pack 16");
                info("export> " + out);
                waitServer("the pack zip", 15_000, sv -> Files.isRegularFile(zip));
                long size = Files.size(zip);
                check(size > 0, "empty pack file");
                info("pack written: " + zip.getFileName() + ", " + size + " bytes, origin " + origin);
                onServer(sv -> {
                    AcousticSavedData d = AcousticSavedData.get(sv.overworld());
                    for (AcousticZone q : d.zones().values()) {
                        zonesBefore.add(q.id());
                    }
                    for (AcousticBinding q : d.bindings().values()) {
                        bindingsBefore.add(q.id());
                    }
                    return null;
                });
                BlockPos dest = origin.offset(30, 0, 0);
                out = runCommand("acoustic import e2e_pack " + dest.getX() + " " + dest.getY() + " " + dest.getZ());
                info("import> " + out);
                waitServer("an imported copy of the zone", 15_000, sv -> {
                    for (AcousticZone q : AcousticSavedData.get(sv.overworld()).zones().values()) {
                        if (!zonesBefore.contains(q.id()) && q.label().equals("E2E Pack")) {
                            return true;
                        }
                    }
                    return false;
                });
                AcousticZone copy = onServer(sv -> {
                    for (AcousticZone q : AcousticSavedData.get(sv.overworld()).zones().values()) {
                        if (!zonesBefore.contains(q.id()) && q.label().equals("E2E Pack")) {
                            return q;
                        }
                    }
                    return null;
                });
                check(!copy.id().equals(origId), "the copy kept the original id");
                ZoneShape.Box ob = (ZoneShape.Box) z.shape();
                check(copy.shape() instanceof ZoneShape.Box, "the copy is not a box: " + copy.shape());
                ZoneShape.Box cb = (ZoneShape.Box) copy.shape();
                check(cb.min().equals(ob.min().offset(30, 0, 0)) && cb.max().equals(ob.max().offset(30, 0, 0)),
                        "copy at " + cb.min() + ".." + cb.max() + ", wanted " + ob.min().offset(30, 0, 0) + ".." + ob.max().offset(30, 0, 0));
                check(copy.acoustics().equals(z.acoustics()) && copy.cue().mode() == PlaybackMode.LOOP && copy.channel() == Channel.MUSIC,
                        "the copy lost its settings: " + copy);
                info("copy " + copy.id() + " at " + cb.min() + ".." + cb.max() + " (original " + ob.min() + ".." + ob.max() + "), same cue and reverb");
                long clientMs = waitClient("both zones in the client cache", 8_000, () -> ClientZoneCache.get().zone(copy.id()) != null
                        && ClientZoneCache.get().zone(origId) != null);
                info("client cache has both after " + clientMs + " ms");
                int newBindings = onServer(sv -> {
                    int n = 0;
                    for (AcousticBinding q : AcousticSavedData.get(sv.overworld()).bindings().values()) {
                        n += bindingsBefore.contains(q.id()) ? 0 : 1;
                    }
                    return n;
                });
                info("import also placed " + newBindings + " binding(s) (entity-rule bindings of the dimension travel with a pack)");
                checkLogClean("zone pack export/import");
            } finally {
                quietly("leave pack zone", this::leaveToHome);
                quietly("delete imported zones and bindings", () -> {
                    List<UUID> newZones = new ArrayList<>();
                    List<UUID> newBindings = new ArrayList<>();
                    onServer(sv -> {
                        AcousticSavedData d = AcousticSavedData.get(sv.overworld());
                        for (AcousticZone q : d.zones().values()) {
                            if (!zonesBefore.contains(q.id()) && q.label().equals("E2E Pack")) {
                                newZones.add(q.id());
                            }
                        }
                        if (!zonesBefore.isEmpty()) {
                            for (AcousticBinding q : d.bindings().values()) {
                                if (!bindingsBefore.contains(q.id())) {
                                    newBindings.add(q.id());
                                }
                            }
                        }
                        return null;
                    });
                    for (UUID n : newZones) {
                        removeZone(n);
                    }
                    for (UUID n : newBindings) {
                        deleteBinding(n);
                    }
                });
                quietly("delete the original pack zone", () -> removeZone(origId));
                quietly("delete the pack file", () -> Files.deleteIfExists(zip));
            }
            check(onServer(sv -> AcousticSavedData.get(sv.overworld()).getZone(origId) == null), "the pack test zone is still on the server");
        }

        // ---- step 17: debug HUD ---------------------------------------------------------------------------------------

        private void stepHud() throws Exception {
            boolean was = onClient(() -> AAConfig.CLIENT.debugHud.get());
            try {
                double cx = (zoneA.getX() + zoneB.getX() + 1) / 2.0;
                teleport(cx, homeY, homeZ + 0.5, -90f, 0f);
                waitClient("the zone to play", 8_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Music"));
                onClientRun(() -> AAConfig.CLIENT.debugHud.set(false));
                waitTicks(4);
                check(!onClient(net.acousticarchitect.client.hud.AcousticDebugHud::isVisible), "HUD visible with debugHud off");
                onClientRun(() -> AAConfig.CLIENT.debugHud.set(true));
                waitClient("the HUD to become visible", 5_000, net.acousticarchitect.client.hud.AcousticDebugHud::isVisible);
                String[] lines = onClient(net.acousticarchitect.client.hud.AcousticDebugHud::currentLines);
                for (String line : lines) {
                    info("hud> " + line);
                }
                check(lines.length >= 4, "HUD built only " + lines.length + " line(s)");
                boolean zoneListed = false;
                boolean playingListed = false;
                for (String line : lines) {
                    zoneListed |= line.contains("E2E Music");
                    playingListed |= line.contains("E2E loop");
                }
                check(zoneListed, "the HUD lines do not list the zone 'E2E Music'");
                check(playingListed, "the HUD lines do not list the playing cue 'E2E loop'");
                for (String line : lines) {
                    check(!line.contains("hud.acoustic_architect"), "an untranslated key in the HUD: " + line);
                }
                // Away from every zone the zone row is gone.
                leaveToHome();
                try {
                    waitClient("the zone to stop", 8_000, () -> !playing(AcousticMixer.get().nowPlaying(), "E2E Music"));
                } catch (AssertionError e) {
                    info("diag: player " + onClient(() -> mc.player.position()) + " home " + homeX + "," + homeZ
                            + " nowPlaying " + onClient(() -> AcousticMixer.get().nowPlaying()) + " inside "
                            + onClient(() -> AcousticMixer.get().insideCount()));
                    throw e;
                }
                String[] away = onClient(net.acousticarchitect.client.hud.AcousticDebugHud::currentLines);
                for (String line : away) {
                    check(!line.contains("E2E Music"), "the HUD still lists the zone after leaving: " + line);
                }
                info("after leaving, the HUD has " + away.length + " lines and no 'E2E Music'");
                checkLogClean("debug HUD");
            } finally {
                quietly("restore debugHud", () -> onClientRun(() -> AAConfig.CLIENT.debugHud.set(was)));
            }
        }

        // ---- step 18: subtitles ---------------------------------------------------------------------------------------

        private void stepSubtitles() throws Exception {
            check(uploadedCustom != null, "no custom clip from step 7");
            BlockPos center = home.offset(-40, 0, -20);
            String cueName = "E2E subs cue";
            AcousticZone z = makeZone("E2E Subs", center, loopCue(cueName, List.of(new CueClip(uploadedCustom, ClipRange.FULL)),
                    PlaybackMode.LOOP), net.acousticarchitect.core.zone.ZoneAcoustics.NONE);
            UUID id = z.id();
            boolean subsWas = onClient(() -> mc.options.showSubtitles().get());
            boolean customWas = onClient(() -> AAConfig.CLIENT.customSubtitles.get());
            try {
                enter(center);
                waitClient("the custom clip to play", 15_000, () -> !instancesFor(id).isEmpty());
                String expected = net.acousticarchitect.client.audio.SubtitleText.choose(uploadedCustom.displayName(), cueName);
                check(expected != null, "no subtitle text for the clip");
                info("clip display name '" + uploadedCustom.displayName() + "' -> expected subtitle '" + expected + "'");
                onClientRun(() -> {
                    mc.options.showSubtitles().set(true);
                    AAConfig.CLIENT.customSubtitles.set(true);
                });
                String shown = onClient(() -> {
                    var events = instancesFor(id).get(0).resolve(mc.getSoundManager());
                    return events == null || events.getSubtitle() == null ? null : events.getSubtitle().getString();
                });
                check(expected.equals(shown), "subtitle with Subtitles on is '" + shown + "', wanted '" + expected + "'");
                info("Subtitles on: resolve() subtitle '" + shown + "'");
                onClientRun(() -> AAConfig.CLIENT.customSubtitles.set(false));
                String modOff = onClient(() -> {
                    var events = instancesFor(id).get(0).resolve(mc.getSoundManager());
                    return events == null || events.getSubtitle() == null ? null : events.getSubtitle().getString();
                });
                check(modOff == null, "subtitle still shown with customSubtitles off: " + modOff);
                onClientRun(() -> {
                    AAConfig.CLIENT.customSubtitles.set(true);
                    mc.options.showSubtitles().set(false);
                });
                String gameOff = onClient(() -> {
                    var events = instancesFor(id).get(0).resolve(mc.getSoundManager());
                    return events == null || events.getSubtitle() == null ? null : events.getSubtitle().getString();
                });
                check(gameOff == null, "subtitle still shown with Subtitles off: " + gameOff);
                info("customSubtitles off and game Subtitles off: no subtitle");
                checkLogClean("subtitles");
            } finally {
                quietly("restore subtitle options", () -> onClientRun(() -> {
                    mc.options.showSubtitles().set(subsWas);
                    AAConfig.CLIENT.customSubtitles.set(customWas);
                }));
                quietly("leave subtitle zone", this::leaveToHome);
                quietly("delete subtitle zone", () -> removeZone(id));
            }
        }

        // ---- step 20: Acoustic Speaker block --------------------------------------------------------------------------

        /**
         * Places a speaker through the item (so the real placement path runs: facing, setPlacedBy, the binding), next to
         * a lever. The lever fires the binding's redstone trigger; breaking the block removes the binding on the server
         * and on the client.
         */
        private void stepSpeaker() throws Exception {
            BlockPos floor = home.offset(-12, -1, 8);
            BlockPos spk = floor.above();
            BlockPos lever = spk.east();
            BlockPos support = spk.east(2);
            long key = spk.asLong();
            teleport(spk.getX() - 1.5, homeY, spk.getZ() + 0.5, -90f, 12f);
            try {
                onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
                    level.setBlock(support, Blocks.STONE.defaultBlockState(), 3);
                    level.setBlock(spk, Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST)
                            .setValue(BlockStateProperties.POWERED, false), 3);
                    ServerPlayer p = player(sv);
                    // the client may have re-sent its old rotation since the teleport: look east right before placing
                    p.setYRot(-90f);
                    p.setXRot(12f);
                    p.getInventory().setItem(p.getInventory().selected,
                            new net.minecraft.world.item.ItemStack(AAItems.SPEAKER.get()));
                    BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
                    InteractionResult placed = p.getMainHandItem().useOn(
                            new net.minecraft.world.item.context.UseOnContext(p, InteractionHand.MAIN_HAND, hit));
                    check(placed.consumesAction(), "placing the speaker returned " + placed);
                    return null;
                });
                // Placed facing the player (who looks east, so the speaker faces west), unpowered, with its binding.
                BlockState placedState = onServer(sv -> sv.overworld().getBlockState(spk));
                check(placedState.is(net.acousticarchitect.block.AABlocks.SPEAKER.get()), "no speaker at " + spk);
                check(placedState.getValue(net.acousticarchitect.block.SpeakerBlock.FACING) == Direction.WEST,
                        "speaker faces " + placedState.getValue(net.acousticarchitect.block.SpeakerBlock.FACING));
                check(!placedState.getValue(net.acousticarchitect.block.SpeakerBlock.POWERED), "speaker starts powered");
                AcousticBinding[] bound = onServer(sv -> AcousticSavedData.get(sv.overworld()).bindings().at(key));
                check(bound != null && bound.length == 1, "expected one binding on the speaker, got "
                        + (bound == null ? 0 : bound.length));
                AcousticBinding binding = bound[0];
                check("Speaker".equals(binding.label()), "binding label " + binding.label());
                check(binding.hasTrigger(BindingTrigger.REDSTONE_RISING), "no REDSTONE_RISING trigger");
                check(binding.directivity().enabled() && binding.directivity().followFacing(), "cone does not follow facing");
                check(binding.spatialMode() == SpatialMode.POSITIONAL_3D, "binding is not 3D");
                waitClient("the speaker binding in ClientZoneCache", 5_000, () -> ClientZoneCache.get().bindings().at(key) != null);
                info("speaker placed at " + spk + " facing WEST with binding " + binding.id());
                // Flick the lever: the binding fires and the block lights up.
                int before = cues(binding.id(), BindingTrigger.REDSTONE_RISING);
                onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    BlockState l = level.getBlockState(lever);
                    ((LeverBlock) l.getBlock()).pull(l, level, lever);
                    return null;
                });
                waitCueFor(binding.id(), BindingTrigger.REDSTONE_RISING, before + 1, "lever beside the speaker", 3_000);
                waitServer("the speaker to light up", 3_000, sv -> sv.overworld().getBlockState(spk)
                        .getValue(net.acousticarchitect.block.SpeakerBlock.POWERED));
                // Break it: the binding goes on both sides.
                onServer(sv -> {
                    sv.overworld().destroyBlock(spk, false);
                    return null;
                });
                check(onServer(sv -> AcousticSavedData.get(sv.overworld()).bindings().at(key)) == null,
                        "the binding survived the speaker");
                check(onServer(sv -> AcousticSavedData.get(sv.overworld()).getBinding(binding.id())) == null,
                        "the binding id survived the speaker");
                waitClient("the speaker binding to leave ClientZoneCache", 5_000,
                        () -> ClientZoneCache.get().bindings().at(key) == null);
                info("breaking the speaker removed its binding on server and client");
                checkLogClean("the speaker");
            } finally {
                quietly("clean up the speaker", () -> onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    level.setBlock(spk, Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(lever, Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(support, Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(floor, Blocks.AIR.defaultBlockState(), 3);
                    ServerPlayer p = player(sv);
                    p.getInventory().setItem(p.getInventory().selected,
                            new net.minecraft.world.item.ItemStack(AAItems.TUNING_BATON.get()));
                    return null;
                }));
                quietly("leave the speaker", this::leaveToHome);
            }
        }

        // ---- step 31: custom music disc in a vanilla jukebox -------------------------------------------------------------

        private void stepDisc() throws Exception {
            check(uploadedSha != null, "step 7 (custom upload) must run before the disc step");
            BlockPos floor = home.offset(-12, -1, 16);
            BlockPos jukebox = floor.above();
            long key = jukebox.asLong();
            UUID bindingId = net.acousticarchitect.disc.DiscIds.bindingId(key);
            teleport(jukebox.getX() - 1.5, homeY, jukebox.getZ() + 0.5, -90f, 12f);
            BlockHitResult onTop = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
            try {
                onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    level.setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
                    level.setBlock(jukebox, Blocks.JUKEBOX.defaultBlockState(), 3);
                    ServerPlayer p = player(sv);
                    p.getInventory().clearContent();
                    p.getInventory().setItem(p.getInventory().selected,
                            new net.minecraft.world.item.ItemStack(AAItems.BLANK_DISC.get(), 2));
                    return null;
                });
                AAConfig.SERVER.allowCustomUploads.set(true);
                // A track the server does not have is refused and costs no disc.
                List<EditResult> replies = new ArrayList<>();
                String missing = "f".repeat(64);
                onClientRun(() -> net.acousticarchitect.network.client.DiscBurner.burn(missing, replies::add));
                waitClient("the refusal of an unknown track", 5_000, () -> !replies.isEmpty());
                EditResult refused = onClient(() -> replies.get(0));
                check(!refused.success() && refused.translationKey().equals("error.acoustic_architect.custom_audio_missing"),
                        "burning an unknown track gave " + refused);
                check(onServer(sv -> player(sv).getMainHandItem().getCount()) == 2, "a refused burn used up a blank disc");
                // Burn the uploaded track onto one of the two blank discs.
                replies.clear();
                String sha = uploadedSha;
                onClientRun(() -> net.acousticarchitect.network.client.DiscBurner.burn(sha, replies::add));
                waitClient("the burn reply", 5_000, () -> !replies.isEmpty());
                EditResult burned = onClient(() -> replies.get(0));
                check(burned.success() && burned.translationKey().equals("message.acoustic_architect.disc_burned"),
                        "burn gave " + burned);
                net.minecraft.world.item.ItemStack disc = onServer(sv -> {
                    ServerPlayer p = player(sv);
                    check(p.getMainHandItem().is(AAItems.BLANK_DISC.get()) && p.getMainHandItem().getCount() == 1,
                            "the burn should leave one blank disc, hand holds " + p.getMainHandItem());
                    for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                        if (p.getInventory().getItem(i).is(AAItems.CUSTOM_DISC.get())) {
                            return p.getInventory().getItem(i).copy();
                        }
                    }
                    return net.minecraft.world.item.ItemStack.EMPTY;
                });
                check(!disc.isEmpty(), "no custom disc after the burn");
                net.acousticarchitect.disc.DiscData data = net.acousticarchitect.disc.DiscData.read(disc);
                check(data != null && data.source().sha256().equals(sha), "disc data " + data);
                check(data.lengthTicks() > 0 && data.comparatorLevel() >= 1, "disc length/comparator " + data);
                info("burned a disc of " + data.trackName() + ", " + net.acousticarchitect.disc.DiscData.formatLength(data.lengthTicks())
                        + ", comparator " + data.comparatorLevel() + ", burner " + data.burnerName());
                // The burned track is on a disc somewhere, so gc must not offer it for deletion, even unreferenced.
                check(onServer(sv -> net.acousticarchitect.server.disc.DiscHashes.get(sv).contains(sha)),
                        "the burn did not record the track hash for audio gc");
                List<String> gcPreview = runCommand("acoustic audio gc");
                String gcText = String.join("\n", gcPreview);
                check(!gcText.contains("audio.gc.entry(" + sha.substring(0, 8)),
                        "audio gc offers the burned disc track for deletion: " + gcText);
                java.util.Set<String> keptByDiscs = onServer(sv -> net.acousticarchitect.server.disc.DiscHashes.get(sv).snapshot());
                List<String> doomedWithDiscs = onServer(sv -> net.acousticarchitect.server.audio.AudioGc.unreferenced(
                        List.of(sha), keptByDiscs, java.util.Set.of()));
                check(doomedWithDiscs.isEmpty(), "AudioGc lists the burned track as unreferenced");
                info("audio gc keeps the burned track");
                // Put it in the jukebox the vanilla way (right-click with the disc).
                onServer(sv -> {
                    ServerPlayer p = player(sv);
                    p.getInventory().clearContent();
                    p.setItemInHand(InteractionHand.MAIN_HAND, disc.copy());
                    InteractionResult used = p.getMainHandItem().useOn(
                            new net.minecraft.world.item.context.UseOnContext(p, InteractionHand.MAIN_HAND,
                                    new BlockHitResult(Vec3.atCenterOf(jukebox), Direction.UP, jukebox, false)));
                    check(used.consumesAction(), "inserting the disc returned " + used);
                    return null;
                });
                waitServer("the jukebox to play the custom disc", 3_000, sv ->
                        net.acousticarchitect.server.disc.JukeboxDiscs.isPlaying(sv.overworld(), jukebox));
                int level = onServer(sv -> sv.overworld().getBlockState(jukebox).getAnalogOutputSignal(sv.overworld(), jukebox));
                check(level == data.comparatorLevel() && level > 0, "comparator reads " + level + ", expected " + data.comparatorLevel());
                long ms = waitClient("the custom audio to play at the jukebox", 15_000, () -> !instancesFor(bindingId).isEmpty());
                AcousticSoundInstance heard = onClient(() -> instancesFor(bindingId).get(0));
                check(heard.source().cue().clips().get(0).source() instanceof AudioSourceRef.Custom c && c.sha256().equals(sha),
                        "the jukebox plays something other than the burned track");
                check(Math.abs(heard.getX() - (jukebox.getX() + 0.5)) < 0.01 && Math.abs(heard.getZ() - (jukebox.getZ() + 0.5)) < 0.01,
                        "the sound is not at the jukebox: " + heard.getX() + ", " + heard.getZ());
                info("custom disc audible " + ms + " ms after insertion, comparator " + level);
                // Eject (empty-handed right-click): the sound stops, the comparator drops to 0.
                onServer(sv -> {
                    ServerPlayer p = player(sv);
                    p.getInventory().clearContent();
                    BlockState state = sv.overworld().getBlockState(jukebox);
                    InteractionResult ejected = state.use(sv.overworld(), p, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(jukebox), Direction.UP, jukebox, false));
                    check(ejected.consumesAction(), "ejecting returned " + ejected);
                    return null;
                });
                check(!onServer(sv -> net.acousticarchitect.server.disc.JukeboxDiscs.isPlaying(sv.overworld(), jukebox)),
                        "the jukebox still counts as playing after the eject");
                check(onServer(sv -> sv.overworld().getBlockState(jukebox).getAnalogOutputSignal(sv.overworld(), jukebox)) == 0,
                        "comparator not 0 after the eject");
                waitClient("the custom audio to stop after the eject", 5_000, () -> instancesFor(bindingId).isEmpty());
                // Breaking a playing jukebox stops it too.
                onServer(sv -> {
                    ServerPlayer p = player(sv);
                    p.getInventory().clearContent();
                    p.setItemInHand(InteractionHand.MAIN_HAND, disc.copy());
                    p.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(p, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(jukebox), Direction.UP, jukebox, false)));
                    return null;
                });
                waitClient("the custom audio to play again", 15_000, () -> !instancesFor(bindingId).isEmpty());
                onServer(sv -> {
                    sv.overworld().destroyBlock(jukebox, false);
                    return null;
                });
                waitClient("the custom audio to stop when the jukebox breaks", 5_000, () -> instancesFor(bindingId).isEmpty());
                check(!onServer(sv -> net.acousticarchitect.server.disc.JukeboxDiscs.isPlaying(sv.overworld(), jukebox)),
                        "the jukebox is still known after it broke");
                info("eject and break both stopped the custom disc");
                checkLogClean("custom disc");
            } finally {
                quietly("clean up the disc step", () -> onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    level.setBlock(jukebox, Blocks.AIR.defaultBlockState(), 3);
                    level.setBlock(floor, Blocks.AIR.defaultBlockState(), 3);
                    for (net.minecraft.world.entity.item.ItemEntity item : level.getEntitiesOfClass(
                            net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(jukebox).inflate(8))) {
                        item.discard();
                    }
                    ServerPlayer p = player(sv);
                    p.getInventory().clearContent();
                    p.getInventory().setItem(p.getInventory().selected,
                            new net.minecraft.world.item.ItemStack(AAItems.TUNING_BATON.get()));
                    return null;
                }));
                quietly("leave the disc step", this::leaveToHome);
            }
        }

        // ---- step 11: mandate verify ------------------------------------------------------------------------------------

        // ---- step 20: score and advancement conditions ------------------------------------------------------------------

        private void stepServerConditions() throws Exception {
            net.acousticarchitect.core.predicate.ScoreCondition score =
                    new net.acousticarchitect.core.predicate.ScoreCondition("e2e_phase", "", 1, 3);
            net.acousticarchitect.core.cue.Conditions scoreConditions = net.acousticarchitect.core.cue.Conditions.ALWAYS.withScore(score);
            net.minecraft.resources.ResourceLocation adv = CoreCodec.parseId("minecraft:story/mine_stone");
            net.acousticarchitect.core.cue.Conditions advConditions =
                    net.acousticarchitect.core.cue.Conditions.ALWAYS.withAdvancement(adv, false);
            String player = onClient(() -> mc.player.getGameProfile().getName());
            BlockPos center = home.offset(-40, 0, 44);
            BlockPos pos = home.offset(0, 0, -9);
            UUID zoneId = null;
            UUID bindingId = null;
            runCommand("scoreboard objectives add e2e_phase dummy");
            runCommand("scoreboard players reset " + player + " e2e_phase");
            runCommand("advancement revoke @s only minecraft:story/mine_stone");
            try {
                // A zone that only plays while the player's e2e_phase score is 1..3.
                AcousticZone z = makeZone("E2E Score", center, loopCue("E2E score", List.of(musicClip(net.acousticarchitect.core.cue.LayerRule.ALWAYS)),
                        PlaybackMode.LOOP), net.acousticarchitect.core.zone.ZoneAcoustics.NONE);
                zoneId = z.id();
                UUID zid = zoneId;
                putZone(z.withConditions(scoreConditions));
                waitClient("the score table entry on the client", 5_000, () ->
                        ClientZoneCache.get().zone(zid) != null && ClientZoneCache.get().zone(zid).conditions().score() != null);
                enter(center);
                waitTicks(40);
                check(onClient(() -> instancesFor(zid).isEmpty()), "the score zone plays with no score set");
                check(!onClient(() -> net.acousticarchitect.client.ClientPredicates.get().score(score)), "score predicate true with no score");
                info("no score: zone silent");
                runCommand("scoreboard players set " + player + " e2e_phase 2");
                long ms = waitClient("the score zone to play after the score was set", 10_000, () -> !instancesFor(zid).isEmpty());
                info("score 2: zone playing " + ms + " ms after the command (pass every 10 ticks)");
                runCommand("scoreboard players set " + player + " e2e_phase 9");
                waitClient("the score zone to stop when the score leaves 1..3", 12_000, () -> instancesFor(zid).isEmpty());
                info("score 9: zone faded out and stopped");
                runCommand("scoreboard players set " + player + " e2e_phase 1");
                waitClient("the score zone to play again", 10_000, () -> !instancesFor(zid).isEmpty());
                info("score 1: zone playing again");
                List<String> listed = runCommand("acoustic list 8");
                check(listed.toString().contains("list.conditions") && listed.toString().contains("e2e_phase"),
                        "/acoustic list does not show the score condition: " + listed);
                leaveToHome();
                waitClient("the score zone to be gone", 8_000, () -> instancesFor(zid).isEmpty());
                checkLogClean("score condition");

                // A binding that fires only while the advancement is NOT completed.
                onServer(sv -> {
                    sv.overworld().setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
                    return null;
                });
                AcousticBinding b = binding("E2E Advancement", new BindingTarget.Block(pos.asLong()), BindingTrigger.BLOCK_INTERACT.bit(),
                        PlaybackMode.LOOP, MUSIC, MUSIC_4S, 0, AnalogMapping.NONE).withConditions(advConditions);
                bindingId = b.id();
                UUID bid = bindingId;
                upsert(b);
                waitClient("the binding in the client cache", 5_000, () -> ClientZoneCache.get().bindings().at(pos.asLong()) != null);
                waitClient("the not-done advancement predicate to be true", 8_000,
                        () -> net.acousticarchitect.client.ClientPredicates.get().advancement(adv, false));
                List<String> out = runCommand("acoustic play " + bid);
                check(out.toString().contains("play.done"), "no success message from /acoustic play: " + out);
                waitCueFor(bid, BindingTrigger.BLOCK_INTERACT, 1, "advancement not done", 5_000);
                waitClient("the binding to play while the advancement is not done", 6_000, () -> !instancesFor(bid).isEmpty());
                runCommand("acoustic stop " + bid);
                waitClient("the binding to stop", 8_000, () -> instancesFor(bid).isEmpty());
                // Granting the advancement turns the condition off: the server no longer sends the cue.
                out = runCommand("advancement grant @s only minecraft:story/mine_stone");
                info("grant> " + out);
                waitClient("the not-done predicate to turn false", 8_000,
                        () -> !net.acousticarchitect.client.ClientPredicates.get().advancement(adv, false));
                int cuesBefore = cues(bid, BindingTrigger.BLOCK_INTERACT);
                runCommand("acoustic play " + bid);
                waitTicks(30);
                check(cues(bid, BindingTrigger.BLOCK_INTERACT) == cuesBefore, "the cue was still sent after the advancement was granted");
                check(onClient(() -> instancesFor(bid).isEmpty()), "the binding played after the advancement was granted");
                info("advancement granted: the binding no longer fires");
                // Revoking brings it back.
                runCommand("advancement revoke @s only minecraft:story/mine_stone");
                waitClient("the not-done predicate to turn true again", 8_000,
                        () -> net.acousticarchitect.client.ClientPredicates.get().advancement(adv, false));
                runCommand("acoustic play " + bid);
                waitCueFor(bid, BindingTrigger.BLOCK_INTERACT, cuesBefore + 1, "advancement revoked", 5_000);
                runCommand("acoustic stop " + bid);
                checkLogClean("advancement condition");
            } finally {
                UUID zid = zoneId;
                UUID bid = bindingId;
                quietly("leave score zone", this::leaveToHome);
                if (zid != null) {
                    quietly("delete score zone", () -> removeZone(zid));
                }
                if (bid != null) {
                    quietly("delete advancement binding", () -> deleteBinding(bid));
                }
                quietly("remove stone", () -> onServer(sv -> {
                    sv.overworld().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                    return null;
                }));
                quietly("revoke advancement", () -> runCommand("advancement revoke @s only minecraft:story/mine_stone"));
                quietly("remove objective", () -> runCommand("scoreboard objectives remove e2e_phase"));
            }
        }

        /**
         * 32: sound around corners. A positional zone with occlusion sits behind a wall that has a doorway filled by two
         * fence gates. Heard from the other side, the sound is muffled less with the gates open (it finds the doorway)
         * than with them shut (it goes through the wall), and the debug HUD names the route.
         */
        private void stepSoundAroundCorners() throws Exception {
            BlockPos c = home.offset(-40, 0, 80);
            int wallZ = c.getZ() + 3;
            int doorX = c.getX() + 2;
            net.minecraft.world.level.block.state.BlockState stone = Blocks.STONE.defaultBlockState();
            java.util.function.Consumer<Boolean> gates = open -> {
                try {
                    onServer(sv -> {
                        for (int dy = 0; dy < 2; dy++) {
                            sv.overworld().setBlock(new BlockPos(doorX, c.getY() + dy, wallZ), Blocks.OAK_FENCE_GATE.defaultBlockState()
                                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                                    .setValue(BlockStateProperties.OPEN, open), 3);
                        }
                        return null;
                    });
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            };
            onServer(sv -> {
                ServerLevel level = sv.overworld();
                for (int x = c.getX() - 10; x <= c.getX() + 10; x++) {
                    for (int y = c.getY(); y <= c.getY() + 8; y++) {
                        level.setBlock(new BlockPos(x, y, wallZ), stone, 3);
                    }
                }
                return null;
            });
            gates.accept(true);
            teleport(c.getX() + 0.5, homeY, c.getZ() + 0.5, 180f, 0f); // within edit reach
            AcousticZone zone = makeZone("E2E Corners", c, loopCue("E2E corners loop", List.of(musicClip(
                    net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP),
                    net.acousticarchitect.core.zone.ZoneAcoustics.NONE)
                    .withShape(new ZoneShape.Box(c.offset(-8, -1, -8), c.offset(7, 5, 7)))
                    .withSpatial(SpatialMode.POSITIONAL_3D, 24f, true);
            UUID id = zone.id();
            try {
                putZone(zone);
                teleport(c.getX() + 0.5, homeY, c.getZ() + 6.5, 0f, 0f); // behind the wall, inside the zone
                waitClient("the corner sound", 8_000, () -> !instancesFor(id).isEmpty()
                        && instancesFor(id).get(0).isOcclusionEnabled());
                waitClient("the sound to be occluded through the open doorway", 8_000, () -> {
                    AcousticSoundInstance i = instancesFor(id).get(0);
                    return i.occlusionRoute() > 0 && Math.abs(i.occlusionAmount() - i.occlusionTargetAmount()) < 0.001f;
                });
                float open = onClient(() -> instancesFor(id).get(0).occlusionAmount());
                int route = onClient(() -> instancesFor(id).get(0).occlusionRoute());
                String hud = String.join("|", onClient(() -> net.acousticarchitect.client.hud.AcousticDebugHud.currentLines()));
                info("gates open: occlusion " + open + ", path " + route + " blocks");
                check(open > 0f && open < 0.5f, "a path around the wall should give light occlusion, got " + open);
                check(hud.contains("path " + route + " blocks"), "the debug HUD does not show the path: " + hud);
                gates.accept(false);
                waitClient("the sound to go through the wall with the gates shut", 8_000, () -> {
                    AcousticSoundInstance i = instancesFor(id).get(0);
                    return i.occlusionRoute() == 0 && Math.abs(i.occlusionAmount() - i.occlusionTargetAmount()) < 0.001f;
                });
                float shut = onClient(() -> instancesFor(id).get(0).occlusionAmount());
                info("gates shut: occlusion " + shut + ", direct");
                check(shut >= 0.59f, "through the wall should be fully muffled, got " + shut);
                check(open < shut - 0.1f, "open doorway (" + open + ") is not lighter than shut (" + shut + ")");
                check(onClient(() -> net.acousticarchitect.client.hud.AcousticDebugHud.currentLines()).length > 0, "no HUD lines");
                checkLogClean("sound around corners");
            } finally {
                quietly("delete corners zone", () -> removeZone(id));
                quietly("leave corners", this::leaveToHome);
                quietly("remove corner wall", () -> onServer(sv -> {
                    for (int x = c.getX() - 10; x <= c.getX() + 10; x++) {
                        for (int y = c.getY(); y <= c.getY() + 8; y++) {
                            sv.overworld().setBlock(new BlockPos(x, y, wallZ), Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                    return null;
                }));
            }
        }

        // ---- step 35: echo and tone filter ---------------------------------------------------------------------------

        /** The first live sound of the zone, or null (client thread). */
        private AcousticSoundInstance firstOf(UUID zoneId) {
            List<AcousticSoundInstance> list = instancesFor(zoneId);
            return list.isEmpty() ? null : list.get(0);
        }

        /** Waits until the sound thread put this filter on the zone's sound (gains within 0.001). */
        private long waitFilter(UUID id, net.acousticarchitect.core.zone.ToneFilter.EfxType type, float lf, float hf)
                throws Exception {
            return waitClient("direct filter " + type + " lf=" + lf + " hf=" + hf, 6_000, () -> {
                AcousticSoundInstance i = firstOf(id);
                return i != null && i.zoneFx().appliedFilterType() == type
                        && Math.abs(i.zoneFx().appliedGainLf() - lf) < 0.001f
                        && Math.abs(i.zoneFx().appliedGainHf() - hf) < 0.001f;
            });
        }

        private void stepEchoFilter() throws Exception {
            BlockPos center = home.offset(-40, 0, -40);
            net.acousticarchitect.core.zone.Echo echo = new net.acousticarchitect.core.zone.Echo(0.15f, 0.1f, 0.5f,
                    0.4f, -1f, 0.5f);
            net.acousticarchitect.core.zone.ToneFilter muffled = net.acousticarchitect.core.zone.ToneFilter.MUFFLED;
            net.acousticarchitect.core.zone.ZoneAcoustics fx = net.acousticarchitect.core.zone.ZoneAcoustics.NONE
                    .withEcho(echo).withFilter(muffled, 0.8f);
            AcousticZone z = makeZone("E2E Echo", center, loopCue("E2E echo loop", List.of(musicClip(
                    net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP), fx);
            UUID id = z.id();
            try {
                long echoKey = net.acousticarchitect.client.audio.ZoneFxRouting.echoKey(echo);
                int toneKey = net.acousticarchitect.client.audio.ZoneFxRouting.toneKey(muffled, 0.8f);
                check(echoKey != net.acousticarchitect.client.audio.ZoneFxRouting.NO_ECHO, "echo at mix 0.5 packs to none");
                enter(center);
                waitClient("the echo zone to play", 8_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Echo"));
                long routedMs = waitClient("the sound to be routed to the zone's echo and filter", 8_000, () -> {
                    AcousticSoundInstance i = firstOf(id);
                    return i != null && i.zoneFx().echoKey() == echoKey && i.zoneFx().toneKey() == toneKey;
                });
                info("routed to echo " + Long.toHexString(echoKey) + " and MUFFLED 0.8 " + routedMs + " ms after the zone played");
                int identity = onClient(() -> System.identityHashCode(firstOf(id)));

                // echo: the sound thread puts send 1 on an echo slot, or reports that the device cannot
                waitClient("an EFX echo result", 5_000, () -> AcousticSoundInstance.echoUnavailable()
                        || AcousticSoundInstance.echoStatus().contains("send applied"));
                boolean echoEfx = !onClient(AcousticSoundInstance::echoUnavailable);
                info("echoStatus(): \"" + onClient(AcousticSoundInstance::echoStatus) + "\"");
                if (echoEfx) {
                    waitClient("the echo send to be applied", 5_000, () -> {
                        AcousticSoundInstance i = firstOf(id);
                        return i != null && i.zoneFx().appliedEchoKey() == echoKey && i.zoneFx().appliedEchoSlot() != 0;
                    });
                    info("echo slot " + onClient(() -> firstOf(id).zoneFx().appliedEchoSlot()) + ", delay "
                            + net.acousticarchitect.client.audio.ZoneFxRouting.echoDelay(echoKey) + " s, mix "
                            + net.acousticarchitect.client.audio.ZoneFxRouting.echoMix(echoKey));
                } else {
                    info("SKIPPED echo checks: no usable EFX echo on this device (sounds play without echo)");
                }

                // filter: a 2D music sound is not occluded, so the direct filter is the tone filter alone
                waitClient("an EFX filter result", 5_000, () -> AcousticSoundInstance.occlusionFilterStatus().contains("filter")
                        || AcousticSoundInstance.occlusionFilterStatus().contains("tone filters are off"));
                boolean filterEfx = !onClient(AcousticSoundInstance::occlusionFilterStatus).contains("tone filters are off");
                if (filterEfx) {
                    float occlusion = onClient(() -> firstOf(id).occlusionAmount());
                    check(occlusion == 0f, "a 2D music sound is occluded: " + occlusion);
                    long ms = waitFilter(id, net.acousticarchitect.core.zone.ToneFilter.EfxType.LOWPASS, 1f,
                            muffled.gainHf(0.8f));
                    info("MUFFLED 0.8: low-pass gainHF " + muffled.gainHf(0.8f) + " applied after " + ms + " ms");
                } else {
                    info("SKIPPED filter checks: no usable EFX filters on this device ("
                            + onClient(AcousticSoundInstance::occlusionFilterStatus) + ")");
                }
                check(playingAndAudible(nowPlaying(), "E2E Echo"), "the sound stopped playing under echo/filter routing");

                // edit: echo off, RADIO 0.5; the same sound is re-routed, not restarted
                net.acousticarchitect.core.zone.ToneFilter radio = net.acousticarchitect.core.zone.ToneFilter.RADIO;
                putZone(z.withAcoustics(net.acousticarchitect.core.zone.ZoneAcoustics.NONE.withFilter(radio, 0.5f)));
                int radioKey = net.acousticarchitect.client.audio.ZoneFxRouting.toneKey(radio, 0.5f);
                waitClient("the sound to be re-routed (no echo, RADIO 0.5)", 6_000, () -> {
                    AcousticSoundInstance i = firstOf(id);
                    return i != null && i.zoneFx().toneKey() == radioKey
                            && i.zoneFx().echoKey() == net.acousticarchitect.client.audio.ZoneFxRouting.NO_ECHO;
                });
                check(onClient(() -> System.identityHashCode(firstOf(id))) == identity,
                        "changing the echo and filter restarted the sound");
                if (echoEfx) {
                    waitClient("the echo send to be cleared", 5_000, () -> {
                        AcousticSoundInstance i = firstOf(id);
                        return i != null && i.zoneFx().appliedEchoKey() == net.acousticarchitect.client.audio.ZoneFxRouting.NO_ECHO
                                && i.zoneFx().appliedEchoSlot() == 0;
                    });
                    info("echo off: send 1 cleared on the same sound");
                }
                if (filterEfx) {
                    waitFilter(id, net.acousticarchitect.core.zone.ToneFilter.EfxType.BANDPASS, radio.gainLf(0.5f),
                            radio.gainHf(0.5f));
                    info("RADIO 0.5: band-pass gainLF " + radio.gainLf(0.5f) + ", gainHF " + radio.gainHf(0.5f));
                    // and no filter at all detaches it
                    putZone(z.withAcoustics(net.acousticarchitect.core.zone.ZoneAcoustics.NONE));
                    waitFilter(id, net.acousticarchitect.core.zone.ToneFilter.EfxType.NONE, 1f, 1f);
                    info("filter NONE: the direct filter is detached");
                }
                checkLogClean("echo and tone filter");
            } finally {
                quietly("leave echo zone", this::leaveToHome);
                quietly("delete echo zone", () -> removeZone(id));
            }
        }

        // ---- steps 36-38: trigger chance, groups, world events (wave J) ------------------------------------------------

        /** A one-shot bell on every redstone edge of the step-1 stone block, with a trigger chance. */
        private AcousticBinding edgeBinding(String label, float chance, String group) throws Exception {
            AcousticBinding b = binding(label, new BindingTarget.Block(stonePos.asLong()),
                    BindingTrigger.REDSTONE_RISING.bit() | BindingTrigger.REDSTONE_FALLING.bit(), PlaybackMode.ONE_SHOT,
                    BELL, ClipRange.FULL, 0, AnalogMapping.NONE);
            return b.withCue(b.cue().withChance(chance)).withGroup(group);
        }

        private int edgeCues(UUID binding) {
            return cues(binding, BindingTrigger.REDSTONE_RISING) + cues(binding, BindingTrigger.REDSTONE_FALLING);
        }

        /** Pulls the step-1 lever {@code n} times, 250 ms apart: every pull is one rising or falling edge. */
        private void pullEdges(int n) throws Exception {
            for (int i = 0; i < n; i++) {
                pull();
                Thread.sleep(250);
            }
        }

        /**
         * 36: the server rolls a binding's chance once per fire. Two bindings on the same block: chance 0 never sends a
         * cue, chance 1 sends one for every edge. Then a zone sting, rolled by the client: an ON_ENTER zone at chance 0
         * stays silent on every entry while one at chance 1 plays each time.
         */
        private void stepTriggerChance() throws Exception {
            teleport(stonePos.getX() + 0.5, homeY, stonePos.getZ() + 3.5, 180f, 0f); // within edit reach
            AcousticBinding never = edgeBinding("E2E Chance 0", 0f, "");
            AcousticBinding always = edgeBinding("E2E Chance 1", 1f, "");
            BlockPos center = home.offset(-60, 0, 100);
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            SoundCueProfile sting = new SoundCueProfile("E2E sting", List.of(new CueClip(
                    new AudioSourceRef.Vanilla(CoreCodec.parseId(BELL)), ClipRange.FULL)),
                    PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
            ZoneShape box = new ZoneShape.Box(center.offset(-3, -1, -3), center.offset(3, 4, 3));
            AcousticZone silent = AcousticZone.create(owner, name, box).withLabel("E2E Sting 0").withChannel(Channel.SFX)
                    .withTriggersMask(net.acousticarchitect.core.zone.ZoneTrigger.ON_ENTER.bit())
                    .withCue(sting.withChance(0f));
            AcousticZone loud = AcousticZone.create(owner, name, box).withLabel("E2E Sting 1").withChannel(Channel.SFX)
                    .withTriggersMask(silent.triggersMask()).withCue(sting.withChance(1f));
            UUID silentId = silent.id();
            UUID loudId = loud.id();
            try {
                upsert(never);
                upsert(always);
                waitClient("both chance bindings in the client cache", 5_000, () -> {
                    AcousticBinding[] at = ClientZoneCache.get().bindings().at(stonePos.asLong());
                    return at != null && java.util.Arrays.stream(at).filter(b -> b.id().equals(never.id())
                            || b.id().equals(always.id())).count() == 2;
                });
                pullEdges(10);
                long t0 = System.nanoTime();
                while (edgeCues(always.id()) < 10 && System.nanoTime() - t0 < 5_000_000_000L) {
                    Thread.sleep(20);
                }
                Thread.sleep(500);
                info("10 lever edges: chance 1 got " + edgeCues(always.id()) + " cues, chance 0 got " + edgeCues(never.id()));
                check(edgeCues(always.id()) == 10, "chance 1 should fire on every edge, got " + edgeCues(always.id()));
                check(edgeCues(never.id()) == 0, "chance 0 fired " + edgeCues(never.id()) + " times");

                teleport(center.getX() + 0.5, homeY, center.getZ() + 8.5, 180f, 0f); // within reach, outside
                putZone(silent);
                putZone(loud);
                for (int visit = 1; visit <= 3; visit++) {
                    enter(center);
                    waitClient("the chance-1 sting on entry " + visit, 6_000, () -> !instancesFor(loudId).isEmpty());
                    check(onClient(() -> instancesFor(silentId).isEmpty()), "the chance-0 sting played on entry " + visit);
                    teleport(center.getX() + 0.5, homeY, center.getZ() + 8.5, 180f, 0f);
                    waitClient("the sting to end", 10_000, () -> instancesFor(loudId).isEmpty());
                    check(onClient(() -> instancesFor(silentId).isEmpty()), "the chance-0 sting played after entry " + visit);
                }
                info("3 entries: the chance-1 sting played each time, the chance-0 sting never");
                checkLogClean("trigger chance");
            } finally {
                quietly("back to the lever", () -> teleport(stonePos.getX() + 0.5, homeY, stonePos.getZ() + 3.5, 180f, 0f));
                quietly("delete chance 0 binding", () -> deleteBinding(never.id()));
                quietly("delete chance 1 binding", () -> deleteBinding(always.id()));
                quietly("back to the sting zones", () -> teleport(center.getX() + 0.5, homeY, center.getZ() + 8.5, 180f, 0f));
                quietly("delete sting 0 zone", () -> removeZone(silentId));
                quietly("delete sting 1 zone", () -> removeZone(loudId));
                quietly("leave sting zones", this::leaveToHome);
            }
        }

        /**
         * 37: {@code /acoustic group e2e_grp off} fades out a playing zone of the group and stops the server firing a
         * binding of the group; {@code on} brings both back. {@code /acoustic group list} shows the group.
         */
        private void stepGroups() throws Exception {
            String group = "e2e_grp";
            BlockPos center = home.offset(-60, 0, 120);
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            teleport(stonePos.getX() + 0.5, homeY, stonePos.getZ() + 3.5, 180f, 0f);
            AcousticBinding bell = edgeBinding("E2E Group bell", 1f, group);
            teleport(center.getX() + 0.5, homeY, center.getZ() + 8.5, 180f, 0f);
            AcousticZone zone = AcousticZone.create(owner, name, new ZoneShape.Box(center.offset(-3, -1, -3), center.offset(3, 4, 3)))
                    .withLabel("E2E Group zone").withChannel(Channel.MUSIC).withFades(500, 500)
                    .withCue(loopCue("E2E group loop", List.of(musicClip(net.acousticarchitect.core.cue.LayerRule.ALWAYS)),
                            PlaybackMode.LOOP))
                    .withGroup(group);
            UUID id = zone.id();
            try {
                putZone(zone);
                enter(center);
                waitClient("the group's zone to play", 8_000, () -> !instancesFor(id).isEmpty());
                List<String> out = runCommand("acoustic group " + group + " off");
                info("off> " + out);
                check(out.toString().contains("group.off"), "no success message from group off: " + out);
                waitClient("the client to know the group is off", 5_000, () -> !ClientZoneCache.get().groups().isEnabled(group));
                long gone = waitClient("the zone to fade out", 8_000, () -> instancesFor(id).isEmpty());
                info("zone silent " + gone + " ms after the client saw the group switched off");
                Thread.sleep(1_000);
                check(onClient(() -> instancesFor(id).isEmpty()), "the zone came back while its group is off");
                out = runCommand("acoustic group list");
                info("list> " + out);
                check(out.toString().contains(group) && out.toString().contains("group.state.off"),
                        "group list does not show " + group + " as off: " + out);

                teleport(stonePos.getX() + 0.5, homeY, stonePos.getZ() + 3.5, 180f, 0f);
                upsert(bell);
                waitClient("the group bell in the client cache", 5_000, () -> ClientZoneCache.get().bindings().get(bell.id()) != null);
                pullEdges(2);
                Thread.sleep(500);
                check(edgeCues(bell.id()) == 0, "a binding of a disabled group fired " + edgeCues(bell.id()) + " times");

                out = runCommand("acoustic group " + group + " on");
                check(out.toString().contains("group.on"), "no success message from group on: " + out);
                waitClient("the client to know the group is on", 5_000, () -> ClientZoneCache.get().groups().isEnabled(group));
                pullEdges(2);
                waitCueFor(bell.id(), BindingTrigger.REDSTONE_RISING, 1, "group back on", 4_000);
                check(edgeCues(bell.id()) == 2, "the bell should fire on both edges once on, got " + edgeCues(bell.id()));
                enter(center);
                waitClient("the zone to play again", 8_000, () -> !instancesFor(id).isEmpty());
                info("group on: the zone plays again and the binding fires on both edges");
                checkLogClean("zone groups");
            } finally {
                quietly("switch the group back on", () -> runCommand("acoustic group " + group + " on"));
                quietly("delete group zone", () -> removeZone(id));
                quietly("back to the lever", () -> teleport(stonePos.getX() + 0.5, homeY, stonePos.getZ() + 3.5, 180f, 0f));
                quietly("delete group bell", () -> deleteBinding(bell.id()));
                quietly("leave group zone", this::leaveToHome);
            }
        }

        /** Sets the overworld's weather; thunder ramps over about 100 ticks, so wait for {@code isThundering}. */
        private void setThunder(boolean thunder) throws Exception {
            onServer(sv -> {
                if (thunder) {
                    sv.overworld().setWeatherParameters(0, 6000, true, true);
                } else {
                    sv.overworld().setWeatherParameters(6000, 0, false, false);
                }
                return null;
            });
        }

        /** 38: a dimension-wide world binding fires on the edges of thunder, started and stopped through the server. */
        private void stepWorldEvents() throws Exception {
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            SoundCueProfile cue = new SoundCueProfile("E2E thunder", List.of(new CueClip(
                    new AudioSourceRef.Vanilla(CoreCodec.parseId(BELL)), ClipRange.FULL)),
                    PlaybackMode.ONE_SHOT, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
            AcousticBinding storm = AcousticBinding.create(owner, name, BindingTarget.World.dimensionWide(),
                    BindingTrigger.THUNDER_START.bit() | BindingTrigger.THUNDER_END.bit())
                    .withLabel("E2E Thunder").withCue(cue).withSpatial(SpatialMode.UI_2D, 16f);
            UUID id = storm.id();
            try {
                setThunder(false);
                waitServer("clear weather", 15_000, sv -> !sv.overworld().isThundering());
                upsert(storm);
                waitClient("the world binding on the client", 5_000, () -> ClientZoneCache.get().worldBindings().stream()
                        .anyMatch(b -> b.id().equals(id)));
                Thread.sleep(300);
                check(cues(id, BindingTrigger.THUNDER_START) == 0 && cues(id, BindingTrigger.THUNDER_END) == 0,
                        "a thunder cue before any thunder");
                setThunder(true);
                waitCueFor(id, BindingTrigger.THUNDER_START, 1, "thunder started", 15_000);
                check(onServer(sv -> sv.overworld().isThundering()), "the cue came before the server was thundering");
                setThunder(false);
                waitCueFor(id, BindingTrigger.THUNDER_END, 1, "thunder ended", 15_000);
                Thread.sleep(300);
                check(cues(id, BindingTrigger.THUNDER_START) == 1, "THUNDER_START fired "
                        + cues(id, BindingTrigger.THUNDER_START) + " times for one storm");
                checkLogClean("world events");
            } finally {
                quietly("clear the weather", () -> setThunder(false));
                quietly("delete thunder binding", () -> deleteBinding(id));
            }
        }

        // ---- step 41: the Studio's wave J controls ---------------------------------------------------------------------

        /**
         * A control of the open Studio by the translation key of its label. The inspector's controls sit in a scroll
         * pane, so they are driven through their own key handlers rather than by clicking at screen positions that
         * depend on the scroll offset. Client thread.
         */
        private <T extends net.minecraft.client.gui.components.AbstractWidget> T studioControl(Class<T> type, String key) {
            T widget = find(mc.screen.children(), type, w -> messageIs(w, "screen.acoustic_architect." + key));
            check(widget != null, "the Studio has no " + type.getSimpleName() + " \"" + key + "\"");
            check(widget.active && widget.visible, "the Studio's \"" + key + "\" is greyed out");
            return widget;
        }

        private void pressStudioButton(String key) throws Exception {
            onClientRun(() -> studioControl(AAButton.class, key).keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0));
            waitTicks(4); // the inspector is rebuilt at the start of the next frame
        }

        private void stepStudioWaveJ() throws Exception {
            BlockPos center = home.offset(80, 0, 120);
            UUID[] zoneId = new UUID[1];
            try {
                // Outside the zone (nothing plays) and within edit reach.
                teleport(center.getX() + 0.5, homeY, center.getZ() + 6.5, 180f, 0f);
                UUID owner = onClient(() -> mc.player.getUUID());
                String name = onClient(() -> mc.player.getGameProfile().getName());
                AcousticZone zone = AcousticZone.create(owner, name,
                                new ZoneShape.Box(center.offset(-3, -1, -3), center.offset(3, 4, 3)))
                        .withLabel("E2E Wave J").withChannel(Channel.AMBIENT).withFades(0, 0)
                        .withCue(loopCue("E2E wave J", List.of(musicClip(net.acousticarchitect.core.cue.LayerRule.ALWAYS)),
                                PlaybackMode.LOOP))
                        .withSpatial(SpatialMode.POSITIONAL_3D, 16f, false);
                zoneId[0] = zone.id();
                UUID id = zone.id();
                putZone(zone);
                waitClient("the zone in the client cache", 5_000, () -> ClientZoneCache.get().zone(id) != null);
                onClientRun(() -> {
                    ClientSelection.clearAll();
                    ClientSelection.selectZone(id);
                    StudioOpener.openFromAir();
                });
                check(onClient(() -> mc.screen instanceof AcousticStudioScreen), "the Studio did not open on the zone");
                waitTicks(8);

                // Cue: chance below 100 %.
                float chance = onClient(() -> {
                    var slider = studioControl(net.acousticarchitect.client.ui.AASlider.class, "inspector.chance");
                    check(slider.value() == 1f, "a new cue's chance should start at 100 %, got " + slider.value());
                    slider.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT, 0, 0);
                    slider.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT, 0, 0);
                    return slider.value();
                });
                check(chance > 0f && chance < 1f, "the Chance slider did not move: " + chance);
                // Zone: synced start. Echo: full mix. Group: typed with a capital and a space.
                onClientRun(() -> {
                    studioControl(net.acousticarchitect.client.ui.AAToggle.class, "inspector.synced_start")
                            .keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                    studioControl(net.acousticarchitect.client.ui.AASlider.class, "inspector.echo_mix")
                            .keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_END, 0, 0);
                    studioControl(AATextField.class, "inspector.group").setValue("E2E Wave J");
                });
                // Motion: the player's position as the first point, a second point one block further along X.
                net.acousticarchitect.core.spatial.PathPoint here = onClient(() ->
                        net.acousticarchitect.client.screen.RouteEdits.relative(mc.player.getX(), mc.player.getY(),
                                mc.player.getZ(), zone.shape().minX(), zone.shape().minY(), zone.shape().minZ()));
                pressStudioButton("inspector.route_add_here");
                pressStudioButton("inspector.route_add");
                onClientRun(() -> studioControl(net.acousticarchitect.client.ui.AANumberField.class, "inspector.route_x")
                        .keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_UP, 0, 0));
                waitTicks(4);
                shot("studio_wave_j");

                onClientRun(() -> {
                    var apply = find(mc.screen.children(), AAButton.class,
                            b -> messageIs(b, "screen.acoustic_architect.inspector.apply"));
                    check(apply != null && apply.active, "no Apply button to press");
                    click(apply.getX() + apply.getWidth() / 2.0, apply.getY() + apply.getHeight() / 2.0);
                });
                long ms = waitServer("the applied zone on the server", 8_000, sv -> {
                    AcousticZone saved = AcousticSavedData.get(sv.overworld()).getZone(id);
                    return saved != null && !saved.group().isEmpty();
                });
                AcousticZone saved = onServer(sv -> AcousticSavedData.get(sv.overworld()).getZone(id));
                check(saved.group().equals("e2e_wave_j"), "group on the server: \"" + saved.group() + "\"");
                check(Math.abs(saved.cue().chance() - chance) < 1.0e-4f, "chance on the server " + saved.cue().chance()
                        + ", the slider showed " + chance);
                check(saved.syncedStart() && saved.syncAnchorTick() > 0L, "synced start did not reach the server: "
                        + saved.syncedStart() + ", anchor " + saved.syncAnchorTick());
                check(saved.acoustics().echo().isActive() && saved.acoustics().echo().mix() == 1f,
                        "echo on the server: " + saved.acoustics().echo());
                List<net.acousticarchitect.core.spatial.PathPoint> points = saved.motion().points();
                check(points.size() == 2, "the route on the server has " + points.size() + " points, expected 2");
                check(points.get(0).equals(here), "first route point " + points.get(0) + ", the player stood at " + here);
                check(points.get(1).x() > here.x() && points.get(1).y() == here.y() && points.get(1).z() == here.z(),
                        "second route point " + points.get(1) + " should be the first moved along X");
                check(saved.spatialMode() == SpatialMode.POSITIONAL_3D && saved.label().equals("E2E Wave J"),
                        "the rest of the zone changed: " + saved);
                info("Studio wave J controls applied after " + ms + " ms: chance " + Math.round(chance * 100f)
                        + " %, route " + points + ", echo mix 100 %, group " + saved.group() + ", synced from tick "
                        + saved.syncAnchorTick());
                waitClient("the applied zone back in the Studio", 5_000, () -> {
                    AcousticZone cached = ClientZoneCache.get().zone(id);
                    return cached != null && cached.group().equals("e2e_wave_j");
                });
                onClientRun(() -> mc.setScreen(null));
                checkLogClean("the Studio's wave J controls");
            } finally {
                quietly("close the Studio", () -> onClientRun(() -> {
                    if (mc.screen instanceof AcousticStudioScreen) {
                        mc.setScreen(null);
                    }
                    ClientSelection.clearAll();
                }));
                quietly("leave the wave J zone", this::leaveToHome);
                if (zoneId[0] != null) {
                    UUID id = zoneId[0];
                    // the player is home by now, out of edit reach: remove it on the server directly
                    quietly("delete the wave J zone", () -> onServer(sv -> {
                        ZoneService.removeZoneById(sv.overworld(), id);
                        return null;
                    }));
                }
            }
        }

        private void stepPerf() throws Exception {
            com.sun.management.ThreadMXBean tmx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            check(tmx.isThreadAllocatedMemorySupported(), "thread allocation measurement unsupported");
            tmx.setThreadAllocatedMemoryEnabled(true);
            double cx = (zoneA.getX() + zoneB.getX() + 1) / 2.0;
            teleport(cx, homeY, homeZ + 0.5, -90f, 0f);
            waitClient("the zone to play", 8_000, () -> playingAndAudible(AcousticMixer.get().nowPlaying(), "E2E Music"));
            waitTicks(60);
            int hcx = home.getX() >> 4;
            int hcz = home.getZ() >> 4;
            int burstX = (hcx - 5) * 16;
            int burstZ = (hcz - 1) * 16;
            int burstY = home.getY() + 1;
            int boundZones0 = onClient(() -> ClientZoneCache.get().zones().size());
            int bound0 = onClient(() -> ClientZoneCache.get().bindings().size());
            info("before load: client cache has " + boundZones0 + " zones, " + bound0 + " bindings");
            // --- baseline ---
            double mixerBase = mixerMicrobench(tmx, 4_000, "baseline");
            double msptBase = serverBurst(burstX, burstZ, burstY);
            double[] missBase = neighborMissBench(tmx, new BlockPos(burstX + 8, burstY, burstZ + 8), 300_000);
            // --- load: 200 zones and 200 block bindings around the player ---
            insertLoad(hcx, hcz);
            waitTicks(40);
            int zones1 = onClient(() -> ClientZoneCache.get().zones().size());
            int bind1 = onClient(() -> ClientZoneCache.get().bindings().size());
            info("after load: client cache has " + zones1 + " zones, " + bind1 + " bindings; server "
                    + onServer(sv -> AcousticSavedData.get(sv.overworld()).zones().size() + " zones, "
                    + AcousticSavedData.get(sv.overworld()).bindings().size() + " bindings"));
            check(zones1 - boundZones0 == 200 && bind1 - bound0 == 200, "load not inserted on the client");
            check(playingAndAudible(nowPlaying(), "E2E Music"), "zone stopped playing after the load was added");
            double mixerLoad = mixerMicrobench(tmx, 4_000, "with 200 zones + 200 bindings");
            double msptLoad = serverBurst(burstX, burstZ, burstY);
            double[] missLoad = neighborMissBench(tmx, new BlockPos(burstX + 8, burstY, burstZ + 8), 300_000);
            // A hit, for scale: the chunk of the redstone binding.
            double[] hit = neighborMissBench(tmx, stonePos, 100_000);
            info(String.format("RESULT mixer tick: %.2f us/tick baseline, %.2f us/tick with load (budget at 20 TPS = 50000 us)", mixerBase, mixerLoad));
            info(String.format("RESULT server MSPT during a 2304-block-update burst per tick (100 ticks): %.3f ms baseline, %.3f ms with 200 bindings (delta %+.3f ms)", msptBase, msptLoad, msptLoad - msptBase));
            info(String.format("RESULT NeighborNotify miss path: %.0f ns/event baseline, %.0f ns/event with load; handler allocation %.1f / %.1f bytes/event",
                    missBase[0], missLoad[0], missBase[1], missLoad[1]));
            info(String.format("RESULT NeighborNotify hit path (chunk with the lever binding): %.0f ns/event, %.1f bytes/event", hit[0], hit[1]));
            double[][] entityBench = entityHandlerBench(tmx);
            // Allocation on the client thread, idle in the zone, 10 s.
            long before = tmx.getThreadAllocatedBytes(clientThreadId);
            int ticks0 = clientTicks;
            long t0 = System.nanoTime();
            Thread.sleep(10_000);
            long after = tmx.getThreadAllocatedBytes(clientThreadId);
            double secs = (System.nanoTime() - t0) / 1.0e9;
            int ticks = clientTicks - ticks0;
            info(String.format("RESULT client thread allocation, idle in the zone with the load: %.2f MB over %.1f s = %.2f MB/s (%d ticks, %.0f KB/tick incl. rendering)",
                    (after - before) / 1048576.0, secs, (after - before) / 1048576.0 / secs, ticks, (after - before) / 1024.0 / Math.max(1, ticks)));
            check(playingAndAudible(nowPlaying(), "E2E Music"), "zone not playing at the end");
            check(missLoad[1] < 1.0, "the NeighborNotify miss path allocates " + missLoad[1] + " bytes/event");
            for (int i = 0; i < entityBench.length; i++) {
                check(entityBench[i][1] < 1.0, "entity hurt handler allocates " + entityBench[i][1] + " bytes/event in case " + i);
                check(entityBench[i][3] < 1.0, "entity death handler allocates " + entityBench[i][3] + " bytes/event in case " + i);
            }
            check(mixerLoad < 2_000.0, "AcousticMixer.tick costs " + mixerLoad + " us/tick");
            checkLogClean("the load test");
        }

        /** Times AcousticMixer.tick on the client thread; returns microseconds per call and logs bytes per call. */
        private double mixerMicrobench(com.sun.management.ThreadMXBean tmx, int calls, String label) throws Exception {
            double[] r = onClient(() -> {
                for (int i = 0; i < 500; i++) {
                    AcousticMixer.get().tick(mc); // warm
                }
                long a0 = tmx.getCurrentThreadAllocatedBytes();
                long t0 = System.nanoTime();
                for (int i = 0; i < calls; i++) {
                    AcousticMixer.get().tick(mc);
                }
                long t1 = System.nanoTime();
                long a1 = tmx.getCurrentThreadAllocatedBytes();
                return new double[] {(t1 - t0) / 1000.0 / calls, (a1 - a0) / (double) calls};
            });
            info(String.format("AcousticMixer.tick %s: %.2f us/call, %.1f bytes/call over %d calls", label, r[0], r[1], calls));
            return r[0];
        }

        private double serverBurst(int x0, int z0, int y) throws Exception {
            Burst burst = new Burst(100, x0, z0, y);
            ServerTiming.burst = burst;
            long t0 = System.nanoTime();
            while (burst.ticksDone < burst.ticks) {
                if ((System.nanoTime() - t0) > 120_000_000_000L) {
                    break;
                }
                Thread.sleep(50);
            }
            ServerTiming.burst = null;
            // Put the area back.
            onServer(sv -> {
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                for (int dx = 0; dx < 48; dx++) {
                    for (int dz = 0; dz < 48; dz++) {
                        sv.overworld().setBlock(p.set(x0 + dx, y, z0 + dz), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
                return null;
            });
            check(burst.ticksDone >= burst.ticks, "burst did not finish: " + burst.ticksDone);
            return burst.msPerTick();
        }

        /**
         * Calls the entity hurt/death handlers directly on the server thread for an entity with no binding, in three
         * situations: no entity bindings at all, entity bindings that do not match, and a matching rule that is cooling
         * down. Returns one {hurt ns, hurt bytes, death ns, death bytes} row per situation.
         */
        private double[][] entityHandlerBench(com.sun.management.ThreadMXBean tmx) throws Exception {
            Spawned pig = spawn(EntityType.PIG, homeX + 3, homeY, homeZ + 3, null, true);
            UUID owner = onClient(() -> mc.player.getUUID());
            List<AcousticBinding> inserted = new ArrayList<>();
            double[][] rows = new double[3][];
            try {
                check(!onServer(sv -> AcousticSavedData.get(sv.overworld()).bindings().hasEntityBindings()),
                        "entity bindings left over before the entity benchmark");
                rows[0] = entityEventBench(tmx, pig.uuid(), 200_000);
                // Entity bindings that do not match the pig: one husk rule and 20 bindings on other mobs.
                int entityMask = BindingTrigger.ENTITY_HURT.bit() | BindingTrigger.ENTITY_DEATH.bit()
                        | BindingTrigger.ENTITY_AGGRO.bit();
                inserted.add(AcousticBinding.create(owner, "e2e", new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:husk"), null), entityMask));
                for (int i = 0; i < 20; i++) {
                    inserted.add(AcousticBinding.create(owner, "e2e", new BindingTarget.Entity(UUID.randomUUID()), entityMask));
                }
                putBindings(inserted);
                rows[1] = entityEventBench(tmx, pig.uuid(), 200_000);
                // A rule that matches every pig but is cooling down for the whole run.
                SoundCueProfile cooling = new SoundCueProfile("cooling", List.of(new CueClip(
                        new AudioSourceRef.Vanilla(CoreCodec.parseId(BELL)), ClipRange.FULL)), PlaybackMode.ONE_SHOT, 1f, 1f,
                        0f, 0f, 72_000, 0, 0, AnalogMapping.NONE);
                AcousticBinding pigRule = AcousticBinding.create(owner, "e2e", new BindingTarget.EntityRule(CoreCodec.parseId("minecraft:pig"), null),
                        entityMask).withCue(cooling);
                inserted.add(pigRule);
                putBindings(List.of(pigRule));
                rows[2] = entityEventBench(tmx, pig.uuid(), 200_000);
            } finally {
                onServer(sv -> {
                    AcousticSavedData data = AcousticSavedData.get(sv.overworld());
                    for (AcousticBinding b : inserted) {
                        data.removeBinding(b.id());
                        TriggerRegistry.cooldowns().forget(b.id());
                    }
                    return null;
                });
                discardMob(pig.uuid());
            }
            onServer(sv -> {
                for (int round = 0; round < 2; round++) {
                    long a0 = tmx.getCurrentThreadAllocatedBytes();
                    for (int i = 0; i < 100_000; i++) {
                        net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(EntityType.PIG);
                    }
                    long a1 = tmx.getCurrentThreadAllocatedBytes();
                    for (int i = 0; i < 100_000; i++) {
                        net.acousticarchitect.core.EntityTypeIds.of(EntityType.PIG);
                    }
                    long a2 = tmx.getCurrentThreadAllocatedBytes();
                    if (round == 1) {
                        info(String.format("entity type id lookup: ForgeRegistries %.1f bytes/call, EntityTypeIds cache %.1f bytes/call",
                                (a1 - a0) / 100_000.0, (a2 - a1) / 100_000.0));
                    }
                }
                return null;
            });
            String[] names = {"no entity bindings in the dimension", "21 entity bindings, none match", "a matching rule cooling down"};
            for (int i = 0; i < rows.length; i++) {
                info(String.format("RESULT entity hurt handler, %s: %.0f ns/event, %.1f bytes/event; death handler: %.0f ns/event, %.1f bytes/event",
                        names[i], rows[i][0], rows[i][1], rows[i][2], rows[i][3]));
            }
            return rows;
        }

        private void putBindings(List<AcousticBinding> list) throws Exception {
            onServer(sv -> {
                AcousticSavedData data = AcousticSavedData.get(sv.overworld());
                for (AcousticBinding b : list) {
                    data.putBinding(b);
                }
                return null;
            });
        }

        private double[] entityEventBench(com.sun.management.ThreadMXBean tmx, UUID mobUuid, int count) throws Exception {
            return onServer(sv -> {
                Mob mob = (Mob) sv.overworld().getEntity(mobUuid);
                DamageSource source = mob.damageSources().generic();
                LivingHurtEvent hurt = new LivingHurtEvent(mob, source, 1f);
                LivingDeathEvent death = new LivingDeathEvent(mob, source);
                for (int i = 0; i < 20_000; i++) {
                    TriggerEvents.onHurt(hurt);
                    TriggerEvents.onDeath(death);
                }
                long a0 = tmx.getCurrentThreadAllocatedBytes();
                long t0 = System.nanoTime();
                for (int i = 0; i < count; i++) {
                    TriggerEvents.onHurt(hurt);
                }
                long t1 = System.nanoTime();
                long a1 = tmx.getCurrentThreadAllocatedBytes();
                for (int i = 0; i < count; i++) {
                    TriggerEvents.onDeath(death);
                }
                long t2 = System.nanoTime();
                long a2 = tmx.getCurrentThreadAllocatedBytes();
                return new double[] {(t1 - t0) / (double) count, (a1 - a0) / (double) count, (t2 - t1) / (double) count,
                        (a2 - a1) / (double) count};
            });
        }

        /** Posts NeighborNotifyEvents on the server thread; returns {ns/event, allocated bytes/event}. */
        private double[] neighborMissBench(com.sun.management.ThreadMXBean tmx, BlockPos pos, int count) throws Exception {
            return onServer(sv -> {
                ServerLevel level = sv.overworld();
                BlockState state = Blocks.STONE.defaultBlockState();
                BlockEvent.NeighborNotifyEvent event = new BlockEvent.NeighborNotifyEvent(level, pos, state,
                        EnumSet.allOf(Direction.class), false);
                for (int i = 0; i < 20_000; i++) {
                    net.acousticarchitect.server.trigger.TriggerEvents.onNeighborNotify(event);
                }
                long a0 = tmx.getCurrentThreadAllocatedBytes();
                long t0 = System.nanoTime();
                for (int i = 0; i < count; i++) {
                    net.acousticarchitect.server.trigger.TriggerEvents.onNeighborNotify(event);
                }
                long t1 = System.nanoTime();
                long a1 = tmx.getCurrentThreadAllocatedBytes();
                return new double[] {(t1 - t0) / (double) count, (a1 - a0) / (double) count};
            });
        }

        private void insertLoad(int hcx, int hcz) throws Exception {
            UUID owner = onClient(() -> mc.player.getUUID());
            List<AcousticZone> zones = new ArrayList<>();
            List<AcousticBinding> bindings = new ArrayList<>();
            int zy = home.getY() + 20;
            int by = home.getY() - 30;
            for (int i = 0; i < 200; i++) {
                int cx = hcx + 1 + (i / 2) % 10;
                int cz = hcz - 5 + (i / 2) / 10;
                int x = cx * 16 + (i % 2 == 0 ? 3 : 9);
                int z = cz * 16 + 3;
                zones.add(AcousticZone.create(owner, "e2e", new ZoneShape.Box(new BlockPos(x, zy, z), new BlockPos(x + 2, zy + 2, z + 2)))
                        .withLabel("load " + i).withChannel(Channel.AMBIENT));
                AcousticBinding b = AcousticBinding.create(owner, "e2e", new BindingTarget.Block(BlockPos.asLong(cx * 16 + (i % 2 == 0 ? 5 : 11), by, cz * 16 + 6)),
                        BindingTrigger.BLOCK_OPEN.bit() | BindingTrigger.REDSTONE_RISING.bit()).withLabel("load " + i)
                        .withMuteVanillaSound(i % 2 == 0);
                bindings.add(b);
            }
            onServer(sv -> {
                AcousticSavedData data = AcousticSavedData.get(sv.overworld());
                for (AcousticZone z : zones) {
                    data.putZone(z);
                }
                for (AcousticBinding b : bindings) {
                    data.putBinding(b);
                }
                return null;
            });
            onClientRun(() -> {
                for (AcousticZone z : zones) {
                    ClientZoneCache.get().putZone(z);
                }
                for (AcousticBinding b : bindings) {
                    ClientZoneCache.get().putBinding(b);
                }
            });
        }
        // ---- steps 20-21: wave I spatial: falloff curves and sound cones ---------------------------------------------------

        /** Client thread: distance from the camera (the OpenAL listener) to a sound instance. */
        private double listenerDistance(AcousticSoundInstance i) {
            net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            double dx = cam.x - i.getX();
            double dy = cam.y - i.getY();
            double dz = cam.z - i.getZ();
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** Client thread: the live (not fading out) instance of {@code id} playing with {@code curve}, or null. */
        private AcousticSoundInstance curveInstance(UUID id, net.acousticarchitect.core.zone.Falloff curve) {
            for (AcousticSoundInstance i : instancesFor(id)) {
                if (i.source().falloff() == curve && !i.isFadingOut()) {
                    return i;
                }
            }
            return null;
        }

        private void stepFalloff() throws Exception {
            BlockPos center = home.offset(-70, 0, 0);
            float range = 4f; // the server clamps attenuation distances to at least 4 blocks
            teleport(center.getX() + 0.5, homeY, center.getZ() + 0.5, -90f, 0f); // within edit reach
            AcousticZone base = makeZone("E2E Falloff", center, loopCue("E2E falloff loop", List.of(musicClip(
                    net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP), net.acousticarchitect.core.zone.ZoneAcoustics.NONE)
                    .withSpatial(SpatialMode.POSITIONAL_3D, range, false);
            UUID id = base.id();
            try {
                float[] heard = new float[2];
                net.acousticarchitect.core.zone.Falloff[] curves = {net.acousticarchitect.core.zone.Falloff.LINEAR,
                        net.acousticarchitect.core.zone.Falloff.SMOOTH};
                for (int c = 0; c < curves.length; c++) {
                    net.acousticarchitect.core.zone.Falloff curve = curves[c];
                    putZone(base.withFalloff(curve));
                    // 0.8 blocks from the zone centre: a bit under a third of the range
                    teleport(center.getX() + 1.3, homeY, center.getZ() + 0.5, -90f, 0f);
                    try {
                        waitClient("the " + curve + " zone sound", 8_000, () -> {
                            for (AcousticSoundInstance i : instancesFor(id)) {
                                if (i.source().falloff() == curve && i.getVolume() > 0.05f) {
                                    return true;
                                }
                            }
                            return false;
                        });
                    } catch (AssertionError timedOut) {
                        info("instances of the zone: " + onClient(() -> {
                            StringBuilder sb = new StringBuilder();
                            for (AcousticSoundInstance i : instancesFor(id)) {
                                sb.append("[falloff ").append(i.source().falloff()).append(", volume ").append(i.getVolume())
                                        .append(", curve gain ").append(i.falloffGain()).append(", fading out ").append(i.isFadingOut())
                                        .append(", distance ").append(String.format("%.2f", listenerDistance(i))).append("] ");
                            }
                            AcousticZone cached = ClientZoneCache.get().zone(id);
                            sb.append("client cache falloff ").append(cached == null ? "missing" : cached.falloff());
                            return sb.toString();
                        }) + ", server falloff " + onServer(sv -> {
                            AcousticZone z = AcousticSavedData.get(sv.overworld()).getZone(id);
                            return z == null ? "missing" : z.falloff().name();
                        }));
                        throw timedOut;
                    }
                    final int slot = c;
                    waitClient("the " + curve + " gain to settle", 5_000, () -> {
                        AcousticSoundInstance i = curveInstance(id, curve);
                        if (i == null) {
                            return false;
                        }
                        float expected = curve.gainAt((float) listenerDistance(i), range);
                        float applied = curve == net.acousticarchitect.core.zone.Falloff.LINEAR ? expected : i.falloffGain();
                        heard[slot] = expected;
                        return Math.abs(applied - expected) < 0.03f;
                    });
                    info(curve + " at mid range: heard gain " + heard[c]);
                    if (curve != net.acousticarchitect.core.zone.Falloff.LINEAR) {
                        check(onClient(() -> curveInstance(id, curve).falloffGain()) > 0f, "SMOOTH sound has no curve gain");
                        check(onClient(() -> curveInstance(id, curve).getVolume()) > 0f, "SMOOTH sound is silent at mid range");
                    } else {
                        check(onClient(() -> curveInstance(id, curve).falloffGain()) == 1f,
                                "LINEAR must leave the engine ramp alone (no curve gain)");
                    }
                }
                check(heard[1] > heard[0] + 0.03f, "SMOOTH (" + heard[1] + ") is not louder than LINEAR (" + heard[0] + ") at mid range");
                info("SMOOTH " + heard[1] + " > LINEAR " + heard[0] + " at the same listener distance");
                // Past the attenuation distance (far corner of the zone, over 5 blocks away): silent for both curves.
                for (net.acousticarchitect.core.zone.Falloff curve : curves) {
                    putZone(base.withFalloff(curve));
                    teleport(center.getX() + 3.9, homeY, center.getZ() + 3.9, -90f, 0f);
                    waitClient("the " + curve + " sound to exist", 8_000, () -> curveInstance(id, curve) != null);
                    waitClient("the " + curve + " sound to be silent past the range", 5_000, () -> {
                        AcousticSoundInstance i = curveInstance(id, curve);
                        // LINEAR is attenuated by OpenAL itself (its instance volume stays up): past the range it is silent
                        return i != null && listenerDistance(i) >= range
                                && (curve == net.acousticarchitect.core.zone.Falloff.LINEAR || i.getVolume() == 0f);
                    });
                    info(curve + " past " + range + " blocks: silent");
                }
                checkLogClean("falloff");
            } finally {
                quietly("delete falloff zone", () -> removeZone(id));
                quietly("leave falloff zone", this::leaveToHome);
            }
        }

        private void stepCone() throws Exception {
            BlockPos pos = home.offset(-100, 0, 0);
            onServer(sv -> {
                sv.overworld().setBlock(pos, Blocks.DISPENSER.defaultBlockState()
                        .setValue(BlockStateProperties.FACING, Direction.NORTH), 3);
                return null;
            });
            net.acousticarchitect.core.binding.Directivity cone =
                    new net.acousticarchitect.core.binding.Directivity(true, true, 0f, 0f, 60f, 120f, 0.2f);
            AcousticBinding b = binding("E2E Cone", new BindingTarget.Block(pos.asLong()), BindingTrigger.BLOCK_INTERACT.bit(),
                    PlaybackMode.LOOP, MUSIC, MUSIC_4S, 2400, AnalogMapping.NONE)
                    .withSpatial(SpatialMode.POSITIONAL_3D, 24f).withDirectivity(cone);
            UUID id = b.id();
            try {
                teleport(pos.getX() + 0.5, homeY, pos.getZ() - 4.5, 0f, 0f); // north of the block, within edit reach
                upsert(b);
                waitClient("the binding in the client cache", 5_000, () -> ClientZoneCache.get().bindings().at(pos.asLong()) != null);
                List<String> out = runCommand("acoustic play " + id);
                check(out.toString().contains("play.done"), "no success message from /acoustic play: " + out);
                waitClient("the cone sound", 8_000, () -> !instancesFor(id).isEmpty());
                waitClient("the cone gain toward the north", 5_000, () -> {
                    AcousticSoundInstance i = instancesFor(id).get(0);
                    return i.coneGain() > 0.99f;
                });
                String mode = onClient(() -> instancesFor(id).get(0).coneMode().name());
                info("listener north: cone gain 1.0, cone applied by " + mode + " (" + AcousticSoundInstance.coneStatus() + ")");
                check(!mode.equals("NONE"), "directivity is on but no cone mode is active");
                float vNorth = onClient(() -> instancesFor(id).get(0).getVolume());
                teleport(pos.getX() + 0.5, homeY, pos.getZ() + 5.5, 180f, 0f); // south of the block
                waitClient("the cone gain toward the south", 5_000, () -> {
                    AcousticSoundInstance i = instancesFor(id).get(0);
                    return Math.abs(i.coneGain() - 0.2f) < 0.02f;
                });
                float south = onClient(() -> instancesFor(id).get(0).coneGain());
                float vSouth = onClient(() -> instancesFor(id).get(0).getVolume());
                info("listener south: cone gain " + south + " (outer gain 0.2); instance volume north " + vNorth + ", south " + vSouth);
                check(south < 0.5f, "a listener behind the block still gets the full sound");
                if (mode.equals("SOFTWARE")) {
                    check(vSouth < vNorth * 0.5f, "software cone did not lower the volume behind the block");
                }
                // Turn the block around: the south side is now in front.
                onServer(sv -> {
                    sv.overworld().setBlock(pos, Blocks.DISPENSER.defaultBlockState()
                            .setValue(BlockStateProperties.FACING, Direction.SOUTH), 3);
                    return null;
                });
                long turnedMs = waitClient("the cone to follow the block turning south", 6_000,
                        () -> instancesFor(id).get(0).coneGain() > 0.99f);
                info("block turned to face south: cone gain 1.0 after " + turnedMs + " ms");
                checkLogClean("sound cone");
            } finally {
                quietly("delete cone binding", () -> deleteBinding(id));
                quietly("leave cone block", this::leaveToHome);
                quietly("remove dispenser", () -> onServer(sv -> {
                    sv.overworld().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                    return null;
                }));
            }
        }

        // ---- steps 28-30: SEQUENCE, SCATTER and tempo-quantized layers (wave I mixer) ---------------------------------

        private static final long SEQ_A_END = 44_100L;
        private static final long SEQ_B_END = 66_150L;

        /** 28: a SEQUENCE binding fired by redstone plays clip 0 then clip 1, each 1 s (20 ticks) after the last ended. */
        private void stepSequenceBinding() throws Exception {
            BlockPos stone = home.offset(-4, 0, 9);
            BlockPos lever = stone.east();
            onServer(sv -> {
                ServerLevel level = sv.overworld();
                level.setBlock(stone, Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), 3);
                return null;
            });
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            AudioSourceRef music = new AudioSourceRef.Vanilla(CoreCodec.parseId(MUSIC));
            SoundCueProfile cue = new SoundCueProfile("E2E sequence", List.of(
                    new CueClip(music, new ClipRange(0L, SEQ_A_END, 0L, 0f, 0), net.acousticarchitect.core.cue.LayerRule.ALWAYS, 20),
                    new CueClip(music, new ClipRange(0L, SEQ_B_END, 0L, 0f, 0), net.acousticarchitect.core.cue.LayerRule.ALWAYS, 20)),
                    PlaybackMode.SEQUENCE, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
            AcousticBinding binding = AcousticBinding.create(owner, name, new BindingTarget.Block(stone.asLong()),
                    BindingTrigger.REDSTONE_RISING.bit()).withLabel("E2E Sequence").withCue(cue);
            UUID id = binding.id();
            try {
                upsert(binding);
                waitClient("the sequence binding in the client cache", 5_000, () -> ClientZoneCache.get().bindings().at(stone.asLong()) != null);
                long[] firstSeen = {0L, 0L};
                long fired = System.nanoTime();
                pullAt(lever);
                long deadline = fired + 9_000_000_000L;
                while (System.nanoTime() < deadline && (firstSeen[0] == 0L || firstSeen[1] == 0L)) {
                    int mask = onClient(() -> {
                        int m = 0;
                        for (AcousticSoundInstance inst : instancesFor(id)) {
                            long end = inst.clip().range().endSample();
                            m |= end == SEQ_A_END ? 1 : end == SEQ_B_END ? 2 : 0;
                        }
                        return m;
                    });
                    long now = System.nanoTime();
                    if ((mask & 1) != 0 && firstSeen[0] == 0L) {
                        firstSeen[0] = now;
                    }
                    if ((mask & 2) != 0 && firstSeen[1] == 0L) {
                        firstSeen[1] = now;
                    }
                    Thread.sleep(5);
                }
                check(firstSeen[0] != 0L, "clip 0 of the sequence never played");
                check(firstSeen[1] != 0L, "clip 1 of the sequence never played");
                check(firstSeen[0] < firstSeen[1], "the clips played out of order");
                long startMs = (firstSeen[0] - fired) / 1_000_000L;
                long gapMs = (firstSeen[1] - firstSeen[0]) / 1_000_000L;
                info("clip 0 started " + startMs + " ms after the lever (delay 1000 ms); clip 1 started " + gapMs
                        + " ms after clip 0 (clip 0 lasts 1000 ms, delay 1000 ms)");
                check(startMs >= 800L && startMs <= 3_000L, "clip 0 should follow the fire by about its 1 s delay: " + startMs + " ms");
                check(gapMs >= 1_800L && gapMs <= 3_500L, "clip 1 should start 1 s after clip 0 ended: " + gapMs + " ms after it started");
                checkLogClean("the sequence binding");
            } finally {
                quietly("delete sequence binding", () -> deleteBinding(id));
                quietly("remove sequence blocks", () -> onServer(sv -> {
                    sv.overworld().setBlock(lever, Blocks.AIR.defaultBlockState(), 3);
                    sv.overworld().setBlock(stone, Blocks.AIR.defaultBlockState(), 3);
                    return null;
                }));
            }
        }

        /** 29: a SCATTER zone fires one-shots at fresh points inside its box every minGap..maxGap ticks. */
        private void stepScatterZone() throws Exception {
            BlockPos center = home.offset(-40, 0, 40);
            UUID owner = onClient(() -> mc.player.getUUID());
            String name = onClient(() -> mc.player.getGameProfile().getName());
            AudioSourceRef music = new AudioSourceRef.Vanilla(CoreCodec.parseId(MUSIC));
            SoundCueProfile cue = new SoundCueProfile("E2E scatter", List.of(
                    new CueClip(music, new ClipRange(0L, 22_050L, 0L, 0f, 0)),
                    new CueClip(music, new ClipRange(0L, 30_000L, 0L, 0f, 0))),
                    PlaybackMode.SCATTER, 1f, 1f, 0f, 0f, 0, 20, 30, AnalogMapping.NONE);
            AcousticZone zone = AcousticZone.create(owner, name, new ZoneShape.Box(center.offset(-3, -1, -3), center.offset(3, 4, 3)))
                    .withLabel("E2E Scatter").withChannel(Channel.SFX).withFades(0, 500).withCue(cue);
            UUID id = zone.id();
            try {
                putZone(zone);
                java.util.Set<AcousticSoundInstance> known = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                List<double[]> voices = new ArrayList<>(); // {x, y, z, seenNanos, positional(1)/not(0)}
                int[] maxLive = {0};
                enter(center);
                long deadline = System.nanoTime() + 12_000_000_000L;
                while (System.nanoTime() < deadline && voices.size() < 4) {
                    onClientRun(() -> {
                        int live = 0;
                        for (AcousticSoundInstance inst : instancesFor(id)) {
                            if (!inst.isFadingOut()) {
                                live++;
                            }
                            if (known.add(inst)) {
                                voices.add(new double[] {inst.getX(), inst.getY(), inst.getZ(), System.nanoTime(),
                                        inst.isMono() && !inst.isRelative() ? 1 : 0});
                            }
                        }
                        maxLive[0] = Math.max(maxLive[0], live);
                    });
                    Thread.sleep(5);
                }
                check(voices.size() >= 2, "the scatter zone made " + voices.size() + " voices, expected at least two");
                for (double[] v : voices) {
                    check(zone.shape().contains(v[0], v[1], v[2]), "voice at " + v[0] + "," + v[1] + "," + v[2] + " is outside the zone");
                    check(v[4] == 1.0, "a scatter voice was not positional");
                }
                java.util.Set<String> spots = new java.util.HashSet<>();
                for (double[] v : voices) {
                    spots.add(v[0] + "/" + v[1] + "/" + v[2]);
                }
                check(spots.size() >= 2, "every voice came from the same point");
                for (int i = 1; i < voices.size(); i++) {
                    long gapMs = (long) ((voices.get(i)[3] - voices.get(i - 1)[3]) / 1_000_000.0);
                    info("voice " + i + " " + gapMs + " ms after the previous (window 1000-1500 ms)");
                    check(gapMs >= 900L && gapMs <= 2_200L, "scatter gap " + gapMs + " ms is outside the 20-30 tick window");
                }
                check(maxLive[0] <= 2, "more than two scatter voices at once: " + maxLive[0]);
                leaveToHome();
                waitClient("the scatter voices to stop", 8_000, () -> instancesFor(id).isEmpty());
                info(voices.size() + " voices at " + spots.size() + " different points; none after leaving");
                checkLogClean("the scatter zone");
            } finally {
                quietly("leave scatter zone", this::leaveToHome);
                quietly("delete scatter zone", () -> removeZone(id));
            }
        }

        /**
         * 30: a LAYERED cue with a 60 bpm, 2-beat BAR tempo (a 2 s bar): the NIGHT stem's fade starts on a bar line of
         * the playhead, not when the rule flips, both fading in and fading out.
         */
        private void stepTempoLayers() throws Exception {
            BlockPos center = home.offset(-40, 0, 60);
            net.acousticarchitect.core.cue.LayerRule always = net.acousticarchitect.core.cue.LayerRule.ALWAYS;
            net.acousticarchitect.core.cue.LayerRule night = net.acousticarchitect.core.cue.LayerRule.NIGHT;
            SoundCueProfile cue = new SoundCueProfile("E2E tempo layers", List.of(musicClip(always), musicClip(night)),
                    PlaybackMode.LAYERED, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE, 8f,
                    new net.acousticarchitect.core.cue.Tempo(60f, 2, net.acousticarchitect.core.cue.Tempo.Quantize.BAR));
            teleport(center.getX() + 0.5, homeY, center.getZ() + 8.5, 180f, 0f); // within edit reach, outside the zone
            AcousticZone z = makeZone("E2E Tempo Layers", center, cue, net.acousticarchitect.core.zone.ZoneAcoustics.NONE);
            UUID id = z.id();
            try {
                setDayTime(6000L);
                waitClient("the client to see day", 5_000, () -> !(Math.floorMod(mc.level.getDayTime(), 24000L) >= 13000L
                        && Math.floorMod(mc.level.getDayTime(), 24000L) < 22000L));
                enter(center);
                waitClient("both stems", 10_000, () -> stem(id, always) != null && stem(id, night) != null);
                waitClient("the playhead of the stems to be measured", 8_000, () -> stem(id, always).playheadFrames(System.nanoTime()) > 0L);
                waitTicks(25);
                check(!onClient(() -> stem(id, night).layerTargetOn()), "the NIGHT stem is on by day");
                boolean sawHeld = false;
                for (boolean toNight : new boolean[] {true, false}) {
                    setDayTime(toNight ? 18000L : 6000L);
                    long deadline = System.nanoTime() + 16_000_000_000L;
                    double[] flip = null;
                    boolean held = false;
                    while (System.nanoTime() < deadline && flip == null) {
                        double[] s = onClient(() -> {
                            AcousticSoundInstance n = stem(id, night);
                            AcousticSoundInstance a = stem(id, always);
                            return new double[] {n.layerTargetOn() ? 1 : 0, n.hasPendingLayer() ? 1 : 0,
                                    a.playheadFrames(System.nanoTime()), a.playheadRate()};
                        });
                        held |= s[1] == 1.0 && (s[0] == 1.0) != toNight;
                        if ((s[0] == 1.0) == toNight) {
                            flip = s;
                        } else {
                            Thread.sleep(5);
                        }
                    }
                    check(flip != null, "the NIGHT stem never turned " + (toNight ? "on" : "off"));
                    double bar = 2.0 * flip[3];
                    double off = flip[2] % bar;
                    double signed = off <= bar / 2.0 ? off : off - bar;
                    double signedMs = signed / flip[3] * 1000.0;
                    info((toNight ? "night" : "day") + ": the stem's fade started " + Math.round(signedMs)
                            + " ms after a bar line of the playhead" + (held ? " (the change was held until then)" : ""));
                    check(signedMs >= -120.0 && signedMs <= 250.0, "the fade did not start on a bar line: " + Math.round(signedMs) + " ms off");
                    sawHeld |= held;
                    waitTicks(40);
                }
                check(sawHeld, "never saw a change waiting for its bar line");
                checkLogClean("tempo-quantized layers");
            } finally {
                quietly("time of day", () -> setDayTime(6000L));
                quietly("delete tempo zone", () -> removeZone(id));
                quietly("leave tempo zone", this::leaveToHome);
            }
        }

        // ---- steps 33-34: wave J moving sounds and Doppler ------------------------------------------------------------

        /** Client thread: the live (not fading out) instance of {@code id} whose route moves it, or null. */
        private AcousticSoundInstance movingInstance(UUID id) {
            for (AcousticSoundInstance i : instancesFor(id)) {
                if (!i.isFadingOut() && i.motion().moving()) {
                    return i;
                }
            }
            return null;
        }

        /**
         * 33: a POSITIONAL_3D zone with a LOOP route round a 6x6 square: the live instance sits at the zone's minimum
         * corner plus {@code positionAt(seconds since it started)}, and moves on as time passes.
         */
        private void stepMovingSound() throws Exception {
            BlockPos center = home.offset(-70, 0, 40);
            net.acousticarchitect.core.spatial.MotionPath path = new net.acousticarchitect.core.spatial.MotionPath(List.of(
                    new net.acousticarchitect.core.spatial.PathPoint(0f, 2f, 0f),
                    new net.acousticarchitect.core.spatial.PathPoint(6f, 2f, 0f),
                    new net.acousticarchitect.core.spatial.PathPoint(6f, 2f, 6f),
                    new net.acousticarchitect.core.spatial.PathPoint(0f, 2f, 6f)),
                    3f, net.acousticarchitect.core.spatial.MotionPath.Mode.LOOP);
            teleport(center.getX() + 0.5, homeY, center.getZ() + 0.5, -90f, 0f); // within edit reach
            AcousticZone zone = makeZone("E2E Moving", center, loopCue("E2E moving loop", List.of(musicClip(
                    net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP), net.acousticarchitect.core.zone.ZoneAcoustics.NONE)
                    .withSpatial(SpatialMode.POSITIONAL_3D, 16f, false).withMotion(path);
            UUID id = zone.id();
            double[] anchor = new double[3];
            zone.motionAnchor(anchor);
            try {
                putZone(zone);
                waitClient("the moving zone sound", 8_000, () -> movingInstance(id) != null);
                double[][] samples = new double[2][];
                for (int s = 0; s < 2; s++) {
                    // x, y, z, seconds, anchor x, y, z, speed
                    samples[s] = onClient(() -> {
                        AcousticSoundInstance i = movingInstance(id);
                        return i == null ? null : new double[] {i.getX(), i.getY(), i.getZ(), i.motion().seconds(),
                                i.motion().anchorX(), i.motion().anchorY(), i.motion().anchorZ(),
                                Math.sqrt(i.motion().velocityX() * i.motion().velocityX()
                                        + i.motion().velocityY() * i.motion().velocityY()
                                        + i.motion().velocityZ() * i.motion().velocityZ())};
                    });
                    check(samples[s] != null, "the moving sound stopped");
                    double[] v = samples[s];
                    double[] expected = new double[3];
                    path.positionAt(v[3], expected);
                    info(String.format(java.util.Locale.ROOT, "t=%.2f s: sound at %.2f, %.2f, %.2f (route offset %.2f, %.2f, %.2f), speed %.2f",
                            v[3], v[0], v[1], v[2], expected[0], expected[1], expected[2], v[7]));
                    check(Math.abs(v[4] - anchor[0]) < 1e-6 && Math.abs(v[5] - anchor[1]) < 1e-6 && Math.abs(v[6] - anchor[2]) < 1e-6,
                            "the route is not anchored at the zone's minimum corner");
                    for (int a = 0; a < 3; a++) {
                        check(Math.abs(v[a] - (anchor[a] + expected[a])) < 1e-3,
                                "axis " + a + " is " + v[a] + ", the path says " + (anchor[a] + expected[a]));
                    }
                    check(Math.abs(v[7] - 3.0) < 1e-3, "the sound moves at " + v[7] + " blocks/s, not 3");
                    if (s == 0) {
                        waitTicks(20);
                    }
                }
                double dx = samples[1][0] - samples[0][0];
                double dz = samples[1][2] - samples[0][2];
                check(samples[1][3] > samples[0][3] + 0.5, "the route's clock did not advance");
                check(Math.sqrt(dx * dx + dz * dz) > 1.0, "the sound did not move along its route");
                checkLogClean("a moving sound");
            } finally {
                quietly("delete moving zone", () -> removeZone(id));
                quietly("leave moving zone", this::leaveToHome);
            }
        }

        /**
         * 34: a zone sound with Doppler 1 travels ONCE at 8 blocks/s along a 60-block line through the listener: while
         * it approaches, the velocity handed to OpenAL points toward the listener and the pitch estimate is above 1;
         * after it passes, away and below 1; once the route ends, the velocity is zero.
         */
        private void stepDoppler() throws Exception {
            BlockPos center = home.offset(-70, 0, 80);
            // relative to the minimum corner (centre - (3, 1, 3)): from 30 blocks west of the centre to 30 east of it
            net.acousticarchitect.core.spatial.MotionPath path = new net.acousticarchitect.core.spatial.MotionPath(List.of(
                    new net.acousticarchitect.core.spatial.PathPoint(-27f, 2.5f, 3.5f),
                    new net.acousticarchitect.core.spatial.PathPoint(33f, 2.5f, 3.5f)),
                    8f, net.acousticarchitect.core.spatial.MotionPath.Mode.ONCE);
            teleport(center.getX() + 0.5, homeY, center.getZ() + 0.5, -90f, 0f); // within edit reach
            AcousticZone zone = makeZone("E2E Doppler", center, loopCue("E2E doppler loop", List.of(musicClip(
                    net.acousticarchitect.core.cue.LayerRule.ALWAYS)), PlaybackMode.LOOP), net.acousticarchitect.core.zone.ZoneAcoustics.NONE)
                    .withSpatial(SpatialMode.POSITIONAL_3D, 48f, false).withMotion(path).withDoppler(1f);
            UUID id = zone.id();
            try {
                putZone(zone);
                waitClient("the Doppler zone sound", 8_000, () -> movingInstance(id) != null);
                // x, y, z, seconds, sent vx, vy, vz, approach speed, pitch factor, listener x, y, z
                Supplier<double[]> probe = () -> {
                    AcousticSoundInstance i = movingInstance(id);
                    if (i == null) {
                        return null;
                    }
                    net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
                    net.acousticarchitect.client.audio.MotionDriver m = i.motion();
                    return new double[] {i.getX(), i.getY(), i.getZ(), m.seconds(), m.sentVelocityX(), m.sentVelocityY(),
                            m.sentVelocityZ(), m.approachSpeed(), m.pitchFactor(), cam.x, cam.y, cam.z};
                };
                waitClient("a velocity sent to OpenAL", 3_000, () -> {
                    double[] v = probe.get();
                    return v != null && v[4] != 0.0;
                });
                double[] near = onClient(probe);
                check(near != null, "the Doppler sound stopped");
                double toward = (near[4] * (near[9] - near[0]) + near[5] * (near[10] - near[1]) + near[6] * (near[11] - near[2]));
                info(String.format(java.util.Locale.ROOT,
                        "approaching at t=%.2f s: source x %.1f, OpenAL velocity %.2f, %.2f, %.2f, closing %.2f b/s, pitch x%.3f (%s)",
                        near[3], near[0] - near[9], near[4], near[5], near[6], near[7], near[8],
                        net.acousticarchitect.client.audio.MotionDriver.status()));
                check(near[0] < near[9], "the sound already passed the listener at t=" + near[3]);
                check(toward > 0.0, "the OpenAL velocity does not point toward the listener");
                check(near[7] > 4.0, "closing speed " + near[7] + " is too low for an 8 b/s source");
                check(near[8] > 1.01, "the pitch estimate " + near[8] + " is not raised while approaching");
                check(Math.abs(near[4] - 8.0) < 0.5, "the OpenAL x velocity " + near[4] + " is not the route's 8 b/s");
                waitClient("the sound to pass and recede", 10_000, () -> {
                    double[] v = probe.get();
                    return v != null && v[0] > v[9] + 6.0;
                });
                double[] far = onClient(probe);
                check(far != null, "the Doppler sound stopped after passing");
                double away = (far[4] * (far[9] - far[0]) + far[5] * (far[10] - far[1]) + far[6] * (far[11] - far[2]));
                info(String.format(java.util.Locale.ROOT, "receding at t=%.2f s: closing %.2f b/s, pitch x%.3f",
                        far[3], far[7], far[8]));
                check(away < 0.0, "the OpenAL velocity still points toward the listener after passing");
                check(far[8] < 0.99, "the pitch estimate " + far[8] + " is not lowered while receding");
                waitClient("the route to end", 8_000, () -> {
                    AcousticSoundInstance i = movingInstance(id);
                    return i != null && i.motion().seconds() > 7.6;
                });
                waitTicks(3);
                double[] end = onClient(probe);
                check(end != null, "the Doppler sound stopped at the end of its route");
                check(end[4] == 0.0 && end[5] == 0.0 && end[6] == 0.0, "the velocity is not zero once the ONCE route ended");
                check(Math.abs(end[8] - 1.0) < 1e-6, "pitch still shifted at rest: " + end[8]);
                info("at rest at the end of the route: velocity 0, pitch x1");
                checkLogClean("a Doppler sound");
            } finally {
                quietly("delete Doppler zone", () -> removeZone(id));
                quietly("leave Doppler zone", this::leaveToHome);
            }
        }

        // ---- step 39: shared editing ------------------------------------------------------------------------------

        /** Drops this player to permission level 0 (an ops entry of level 0 overrides the single-player owner's 4). */
        private void setPlainPlayer(boolean plain) throws Exception {
            int level = onServer(sv -> {
                ServerPlayer p = player(sv);
                if (plain) {
                    sv.getPlayerList().getOps().add(new ServerOpListEntry(p.getGameProfile(), 0, false));
                } else {
                    sv.getPlayerList().getOps().remove(p.getGameProfile());
                }
                return Perms.level(p);
            });
            check(plain ? level == 0 : level >= Perms.OP_LEVEL, "could not set the player's permission level, it is " + level);
        }

        /**
         * 39: a zone and a block binding owned by someone else (a made-up UUID) list this player, as a plain non-op
         * player, as a trusted editor: the edit goes through but keeps the owner and the editors list whatever the
         * client sent, the editor cannot share it further, and after the owner's side (an op, by command) removes them
         * they are a stranger who can neither edit nor delete. Re-added, the editor deletes both.
         */
        private void stepSharedEditing() throws Exception {
            BlockPos center = home.offset(60, 0, 100);
            BlockPos block = center.offset(4, 0, 0);
            teleport(center.getX() + 0.5, homeY, center.getZ() + 8.5, 180f, 0f); // within edit reach, outside the zone
            UUID otherOwner = new UUID(0x3939L, 0x0001L);
            UUID friend = new UUID(0x3939L, 0x0002L);
            UUID[] ids = new UUID[2];
            String myName = onClient(() -> mc.player.getGameProfile().getName());
            try {
                onServer(sv -> {
                    ServerPlayer p = player(sv);
                    ServerLevel level = p.serverLevel();
                    Editor me = new Editor(p.getUUID(), myName);
                    AcousticZone zone = AcousticZone.create(otherOwner, "e2e_owner",
                                    new ZoneShape.Box(center.offset(-2, -1, -2), center.offset(2, 3, 2)))
                            .withLabel("E2E Shared").withEditors(List.of(me));
                    ids[0] = zone.id();
                    ZoneService.Result placed = ZoneService.placeZone(level, zone, false);
                    check(placed.success(), "could not place the shared zone: " + placed.key());
                    level.setBlock(block, Blocks.STONE.defaultBlockState(), 3);
                    AcousticBinding binding = AcousticBinding.create(otherOwner, "e2e_owner",
                                    new BindingTarget.Block(block.asLong()), BindingTrigger.BLOCK_INTERACT.bit())
                            .withLabel("E2E Shared Binding").withEditors(List.of(me));
                    ids[1] = binding.id();
                    placed = ZoneService.placeBinding(level, binding, false);
                    check(placed.success(), "could not place the shared binding: " + placed.key());
                    return null;
                });
                setPlainPlayer(true);
                // The editor edits both, and tries to take them over and to share them with a friend on the way.
                onServer(sv -> {
                    ServerPlayer p = player(sv);
                    AcousticSavedData data = AcousticSavedData.get(p.serverLevel());
                    List<Editor> grab = List.of(new Editor(p.getUUID(), myName), new Editor(friend, "friend"));
                    ZoneService.Result r = ZoneService.upsertZone(p, data.getZone(ids[0]).withLabel("E2E Shared edited")
                            .withOwner(p.getUUID(), myName).withEditors(grab));
                    check(r.success(), "the trusted editor could not edit the zone: " + r.key());
                    AcousticZone z = data.getZone(ids[0]);
                    check(z.label().equals("E2E Shared edited"), "the zone edit was not stored");
                    check(z.ownerUuid().equals(otherOwner), "an editor's save changed the zone's owner");
                    check(z.editors().size() == 1 && z.editors().get(0).id().equals(p.getUUID()),
                            "an editor's save changed the zone's editors: " + z.editors());
                    r = ZoneService.upsertBinding(p, data.getBinding(ids[1]).withLabel("E2E Shared Binding edited")
                            .withOwner(p.getUUID(), myName).withEditors(grab));
                    check(r.success(), "the trusted editor could not edit the binding: " + r.key());
                    AcousticBinding b = data.getBinding(ids[1]);
                    check(b.label().equals("E2E Shared Binding edited") && b.ownerUuid().equals(otherOwner)
                            && b.editors().size() == 1, "the binding edit did not keep owner and editors: " + b.editors());
                    r = ZoneService.addEditor(p.serverLevel(), p.getUUID(), Perms.level(p), ids[0], new Editor(friend, "friend"));
                    check(!r.success() && r.key().equals(ZoneRules.Denial.EDITORS_OWNER_ONLY.key()),
                            "an editor could share the zone further: " + r.key());
                    return null;
                });
                List<String> refused = runCommand("acoustic editors " + ids[0] + " add " + myName);
                check(refused.toString().contains(ZoneRules.Denial.EDITORS_OWNER_ONLY.key()),
                        "the editors command did not refuse a trusted editor: " + refused);
                // An op removes the player from both lists by command.
                setPlainPlayer(false);
                List<String> listed = runCommand("acoustic editors " + ids[0] + " list");
                check(listed.toString().contains("commands.acoustic_architect.editors.list") && listed.toString().contains(myName),
                        "/acoustic editors list did not name the editor: " + listed);
                for (UUID id : ids) {
                    List<String> out = runCommand("acoustic editors " + id + " remove " + myName);
                    check(out.toString().contains("commands.acoustic_architect.editors.removed"), "remove failed: " + out);
                }
                setPlainPlayer(true);
                onServer(sv -> {
                    ServerPlayer p = player(sv);
                    AcousticSavedData data = AcousticSavedData.get(p.serverLevel());
                    check(data.getZone(ids[0]).editors().isEmpty() && data.getBinding(ids[1]).editors().isEmpty(),
                            "the command did not empty the editors lists");
                    String notOwner = ZoneRules.Denial.NOT_OWNER.key();
                    ZoneService.Result r = ZoneService.upsertZone(p, data.getZone(ids[0]).withLabel("E2E stranger"));
                    check(!r.success() && r.key().equals(notOwner), "a stranger could edit the zone: " + r.key());
                    r = ZoneService.deleteZone(p, ids[0]);
                    check(!r.success() && r.key().equals(notOwner), "a stranger could delete the zone: " + r.key());
                    r = ZoneService.upsertBinding(p, data.getBinding(ids[1]).withLabel("E2E stranger"));
                    check(!r.success() && r.key().equals(notOwner), "a stranger could edit the binding: " + r.key());
                    r = ZoneService.deleteBinding(p, ids[1]);
                    check(!r.success() && r.key().equals(notOwner), "a stranger could delete the binding: " + r.key());
                    check(data.getZone(ids[0]).label().equals("E2E Shared edited"), "the stranger's edit was stored");
                    return null;
                });
                setPlainPlayer(false);
                for (UUID id : ids) {
                    List<String> out = runCommand("acoustic editors " + id + " add " + myName);
                    check(out.toString().contains("commands.acoustic_architect.editors.added"), "add failed: " + out);
                }
                setPlainPlayer(true);
                waitClient("the editors list on the client", 5_000, () -> {
                    AcousticZone c = ClientZoneCache.get().zone(ids[0]);
                    return c != null && c.isOwnerOrEditor(mc.player.getUUID());
                });
                onServer(sv -> {
                    ServerPlayer p = player(sv);
                    ZoneService.Result r = ZoneService.deleteZone(p, ids[0]);
                    check(r.success(), "the trusted editor could not delete the zone: " + r.key());
                    r = ZoneService.deleteBinding(p, ids[1]);
                    check(r.success(), "the trusted editor could not delete the binding: " + r.key());
                    return null;
                });
                info("editor: edit kept owner and editors, sharing refused; stranger: edit and delete refused; "
                        + "editor deleted both");
                checkLogClean("shared editing");
            } finally {
                quietly("restore permission", () -> setPlainPlayer(false));
                quietly("delete shared entries", () -> onServer(sv -> {
                    ServerLevel level = sv.overworld();
                    for (UUID id : ids) {
                        if (id != null) {
                            ZoneService.removeZoneById(level, id);
                            ZoneService.removeBindingById(level, id);
                        }
                    }
                    level.setBlock(block, Blocks.AIR.defaultBlockState(), 3);
                    return null;
                }));
            }
        }

        // ---- step 40: synced playback -----------------------------------------------------------------------------

        /**
         * 40: a looping zone with synced start, on the 8 s fixture. The shared timeline runs past one whole loop before
         * the player walks in; the heard position must then be where the timeline says ((now - anchor) mod length),
         * not the top of the clip, and again after leaving and coming back.
         */
        private void stepSyncedPlayback() throws Exception {
            final double toleranceMs = 350.0;
            BlockPos center = home.offset(60, 0, 120);
            boolean uploadsWas = AAConfig.SERVER.allowCustomUploads.get();
            AAConfig.SERVER.allowCustomUploads.set(true);
            onServer(sv -> {
                ServerPlayer p = player(sv);
                AANetwork.sendTo(p, AudioService.settingsFor(p));
                return null;
            });
            UUID[] zoneId = new UUID[1];
            try {
                waitClient("uploads to be allowed", 5_000, () -> ClipEditors.importer().uploadsAllowed());
                AudioSourceRef.Custom custom = uploadedCustom != null ? uploadedCustom : importFixture("long_mono_8s.ogg");
                long total = custom.totalSamples();
                check(total > 0 && custom.sampleRate() > 0, "the fixture has no length: " + custom);
                teleport(center.getX() + 0.5, homeY, center.getZ() + 10.5, 180f, 0f); // within edit reach, outside
                UUID owner = onClient(() -> mc.player.getUUID());
                String name = onClient(() -> mc.player.getGameProfile().getName());
                SoundCueProfile cue = new SoundCueProfile("E2E synced", List.of(new CueClip(custom, ClipRange.FULL)),
                        PlaybackMode.LOOP, 1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
                AcousticZone zone = AcousticZone.create(owner, name,
                                new ZoneShape.Box(center.offset(-3, -1, -3), center.offset(3, 4, 3)))
                        .withLabel("E2E Synced").withChannel(Channel.MUSIC).withFades(0, 300).withCue(cue)
                        .withSyncedStart(true);
                zoneId[0] = zone.id();
                putZone(zone);
                UUID id = zone.id();
                long anchor = onClient(() -> ClientZoneCache.get().zone(id).syncAnchorTick());
                check(anchor > 0L, "the server did not anchor the synced zone");
                long loopTicks = (total * 20L + custom.sampleRate() - 1) / custom.sampleRate();
                waitServer("the shared timeline to pass one whole loop", loopTicks * 50L + 10_000L,
                        sv -> sv.overworld().getGameTime() - anchor >= loopTicks + 30);
                for (int visit = 0; visit < 2; visit++) {
                    enter(center);
                    waitClient("the synced sound to start", 10_000, () -> !instancesFor(id).isEmpty());
                    waitClient("its playhead to be measured", 8_000,
                            () -> !instancesFor(id).isEmpty() && instancesFor(id).get(0).playheadFrames(System.nanoTime()) > 0L);
                    waitTicks(8);
                    double worst = 0.0;
                    for (int i = 0; i < 5; i++) {
                        double[] s = onClient(() -> {
                            AcousticSoundInstance inst = instancesFor(id).get(0);
                            return new double[] {inst.playheadFrames(System.nanoTime()), inst.playheadRate(),
                                    mc.level.getGameTime(), mc.getFrameTime(), inst.syncedFrames()};
                        });
                        check(s[4] > 0.0, "the synced sound started at the top of the clip instead of seeking");
                        double rate = s[1];
                        double expected = SyncedTimeline.elapsedSeconds((long) s[2], anchor, (float) s[3], 0.0) * rate;
                        double diff = (s[0] - expected) % total;
                        if (diff > total / 2.0) {
                            diff -= total;
                        } else if (diff < -total / 2.0) {
                            diff += total;
                        }
                        double diffMs = diff / rate * 1000.0;
                        worst = Math.max(worst, Math.abs(diffMs));
                        check(Math.abs(diffMs) <= toleranceMs, "visit " + (visit + 1) + ": heard " + Math.round(s[0] / rate * 1000.0)
                                + " ms into the timeline, the shared timeline says " + Math.round(expected / rate * 1000.0)
                                + " ms (off by " + Math.round(diffMs) + " ms, tolerance " + Math.round(toleranceMs) + " ms)");
                        Thread.sleep(200);
                    }
                    info("visit " + (visit + 1) + ": heard position within " + Math.round(worst) + " ms of the shared timeline");
                    leaveToHome();
                    waitClient("the synced sound to stop", 8_000, () -> instancesFor(id).isEmpty());
                    Thread.sleep(1_300); // come back at a different point of the loop
                }
                checkLogClean("synced playback");
            } finally {
                quietly("leave synced zone", this::leaveToHome);
                if (zoneId[0] != null) {
                    UUID id = zoneId[0];
                    // the player is home by now, out of edit reach: remove it on the server directly
                    quietly("delete synced zone", () -> onServer(sv -> {
                        ZoneService.removeZoneById(sv.overworld(), id);
                        return null;
                    }));
                }
                quietly("restore allowCustomUploads", () -> {
                    AAConfig.SERVER.allowCustomUploads.set(uploadsWas);
                    onServer(sv -> {
                        ServerPlayer p = player(sv);
                        AANetwork.sendTo(p, AudioService.settingsFor(p));
                        return null;
                    });
                });
            }
        }
    }
}
