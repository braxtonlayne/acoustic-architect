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
import javax.annotation.Nullable;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.client.ClientSelection;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.CueSink;
import net.acousticarchitect.client.audio.AcousticMixer;
import net.acousticarchitect.client.audio.MusicDucker;
import net.acousticarchitect.client.audio.NowPlaying;
import net.acousticarchitect.client.screen.AcousticStudioScreen;
import net.acousticarchitect.client.screen.StudioOpener;
import net.acousticarchitect.client.studio.AudioImporter;
import net.acousticarchitect.client.studio.ClipEditor;
import net.acousticarchitect.client.studio.ClipEditors;
import net.acousticarchitect.client.ui.AAButton;
import net.acousticarchitect.client.ui.AAScrollList;
import net.acousticarchitect.client.ui.AAScrollPane;
import net.acousticarchitect.client.ui.AATextField;
import net.acousticarchitect.core.CoreCodec;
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
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.item.AAItems;
import net.acousticarchitect.mixin.client.MusicManagerAccessor;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.c2s.UpsertBinding;
import net.acousticarchitect.network.c2s.UpsertZone;
import net.acousticarchitect.network.client.ClientNetState;
import net.acousticarchitect.network.s2c.EditResult;
import net.acousticarchitect.network.s2c.LibraryList;
import net.acousticarchitect.server.AcousticSavedData;
import net.acousticarchitect.server.audio.AudioService;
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
import net.minecraft.sounds.Musics;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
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
        final CueSink delegate;
        volatile int total;
        final int[] byTrigger = new int[BindingTrigger.values().length];
        volatile UUID lastBinding;

        CountingSink(CueSink delegate) {
            this.delegate = delegate;
        }

        @Override
        public void fire(AcousticBinding binding, BindingTrigger trigger, double x, double y, double z, int entityId,
                         int analogPower) {
            byTrigger[trigger.ordinal()]++;
            total++;
            lastBinding = binding.id();
            delegate.fire(binding, trigger, x, y, z, entityId, analogPower);
        }

        @Override
        public void stop(UUID bindingId) {
            delegate.stop(bindingId);
        }

        int count(BindingTrigger trigger) {
            return byTrigger[trigger.ordinal()];
        }
    }

    private static final class Script implements Runnable {
        private final Minecraft mc;
        private final E2eResults res;
        private final Path out;
        private final CountingSink sink;
        private int logLinesSeen;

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
                clientThreadId = onClient(() -> Thread.currentThread().getId());
                logLinesSeen = readLog().size();
                step("1  world loads, network channel, ServerSettings", this::stepWorld);
                step("2  Baton selection + overlay (selection)", this::stepSelection);
                step("3  zone create via UpsertZone, sync, overlay (zone)", this::stepZoneCreate);
                step("3b zone create through the Studio screen's Create button", this::stepStudioCreate);
                step("4  zone presence: enter, duck vanilla music, leave", this::stepPresence);
                step("5  door binding: cue + vanilla sound muted", this::stepDoor);
                step("6  redstone binding: rising/falling + cooldown", this::stepRedstone);
                step("7  custom upload, library, editor, normalize, bake", this::stepUpload);
                step("8  Studio screen: zone, block binding, library", this::stepStudio);
                step("9  /acoustic list and quota", this::stepCommands);
                step("10 persistence: save, quit to title, reload", this::stepPersistence);
                step("11 mandate verify: 200 zones + 200 bindings", this::stepPerf);
            } catch (Throwable t) {
                LOG.error("E2E: script crashed", t);
                res.line("SCRIPT CRASHED: " + t);
            } finally {
                res.finish();
                mc.execute(mc::stop);
            }
        }

        // ---- plumbing ---------------------------------------------------------------------------------------------

        private void step(String name, Step step) {
            long t0 = System.nanoTime();
            res.line("---- " + name);
            try {
                step.run();
                res.pass(name, (System.nanoTime() - t0) / 1_000_000L);
            } catch (Throwable t) {
                LOG.error("E2E: step failed: {}", name, t);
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
            // 2) lever off 10 ticks later: inside the 40-tick cooldown, so falling is suppressed.
            Thread.sleep(500);
            pull();
            Thread.sleep(700);
            check(sink.count(BindingTrigger.REDSTONE_FALLING) == falling0,
                    "REDSTONE_FALLING fired inside the cooldown (" + (sink.count(BindingTrigger.REDSTONE_FALLING) - falling0) + ")");
            info("falling edge inside the 40-tick cooldown was suppressed, as designed");
            // 3) after the cooldown: on (rising), then off after another cooldown (falling).
            Thread.sleep(2_500);
            pull();
            waitCue(BindingTrigger.REDSTONE_RISING, rising0 + 2, "second REDSTONE_RISING after the cooldown");
            Thread.sleep(2_500);
            pull();
            waitCue(BindingTrigger.REDSTONE_FALLING, falling0 + 1, "REDSTONE_FALLING after the cooldown");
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

        // ---- step 11: mandate verify ------------------------------------------------------------------------------------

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
    }
}
