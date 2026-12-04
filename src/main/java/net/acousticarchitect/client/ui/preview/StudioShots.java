package net.acousticarchitect.client.ui.preview;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.acousticarchitect.client.ClientSelection;
import net.acousticarchitect.client.screen.AcousticStudioScreen;
import net.acousticarchitect.client.screen.StudioContext;
import net.acousticarchitect.client.screen.StudioOpener;
import net.acousticarchitect.client.ui.AAButton;
import net.acousticarchitect.client.ui.AAScrollList;
import net.acousticarchitect.client.ui.AAScrollPane;
import net.acousticarchitect.client.ui.AATabBar;
import net.acousticarchitect.client.ui.AATextField;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.item.AAItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev-only screenshot run of the real {@link AcousticStudioScreen}, registered only with
 * {@code -Dacoustic_architect.uiShots=<dir>} ({@code runClient -PuiShots=<absolute dir>}).
 *
 * <p>From the title screen it creates a throwaway flat creative world, gives the player a Tuning Baton, puts down
 * a door and a named cow, and then opens the Studio the way the Baton does (new zone from a selection, block
 * binding, entity binding, library) at several window sizes and GUI scales. Each scene is driven through the
 * screen's own widgets (typing in the search box, clicking rows and buttons), one of them saving a real zone on
 * the integrated server so the Now Playing drawer has something to show. A screenshot of each goes into
 * {@code <dir>}; then the game closes. The log says {@code UI_SHOTS: done}.
 */
public final class StudioShots {
    private static final Logger LOG = LoggerFactory.getLogger("AcousticUiPreview");
    private static final String SHOTS_DIR = System.getProperty("acoustic_architect.uiShots", "");
    private static final String WORLD = "aa_ui_shots";

    /** One screenshot: GUI-scaled size, GUI scale, which scene, and the tick of the scene it is taken on. */
    private record Shot(String name, int guiWidth, int guiHeight, int scale, int scene, int grabTick) {
    }

    private static final Shot[] SHOTS = {
            new Shot("studio_zone_new_640x360", 640, 360, 2, 0, 60),
            new Shot("studio_zone_playing_1280x720", 1280, 720, 1, 1, 130),
            new Shot("studio_zone_scrolled_800x450", 800, 450, 2, 6, 50),
            new Shot("studio_block_binding_import_800x450", 800, 450, 2, 2, 46),
            new Shot("studio_entity_binding_480x270", 480, 270, 3, 3, 50),
            new Shot("studio_playlist_960x540", 960, 540, 2, 4, 50),
            new Shot("studio_library_640x360", 640, 360, 2, 5, 50),
            new Shot("studio_layered_960x540", 960, 540, 2, 7, 50),
            new Shot("studio_layered_overflow_640x360", 640, 360, 2, 8, 50),
    };

    private enum Phase { TITLE, LOADING, SETTLING, SHOOTING, FINISHING }

    private static Phase phase = Phase.TITLE;
    private static int idle, ticks, watchdog, pendingWrites;
    private static int index = -1;
    private static int savedScale = -1;
    private static boolean savedPauseOnLostFocus;
    private static boolean busy;
    @Nullable
    private static BlockPos doorPos;
    @Nullable
    private static BlockPos home;

    private StudioShots() {
    }

    /**
     * Draws the Studio with the pointer parked off screen, so wherever the real cursor happens to be resting does
     * not put a hover highlight or a tooltip into the pictures.
     */
    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Pre event) {
        if (event.getScreen() instanceof AcousticStudioScreen screen) {
            event.setCanceled(true);
            screen.renderWithTooltip(event.getGuiGraphics(), -100, -100, event.getPartialTick());
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || busy) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            if (++watchdog > 20 * 240) {
                throw new IllegalStateException("screenshot run still not done after four minutes");
            }
            switch (phase) {
                case TITLE -> {
                    // Wait for the first menu screen to be up and the loading overlay gone.
                    if (mc.screen != null && mc.level == null && mc.getOverlay() == null && ++idle > 30) {
                        savedScale = mc.options.guiScale().get();
                        savedPauseOnLostFocus = mc.options.pauseOnLostFocus;
                        mc.options.pauseOnLostFocus = false;
                        phase = Phase.LOADING;
                        idle = 0;
                        createWorld(mc);
                    }
                }
                case LOADING -> {
                    if (mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null
                            && ++idle > 40) {
                        setUpWorld(mc);
                        phase = Phase.SETTLING;
                        idle = 0;
                    }
                }
                case SETTLING -> {
                    if (++idle > 30) {
                        phase = Phase.SHOOTING;
                        next(mc);
                    }
                }
                case SHOOTING -> {
                    Shot shot = SHOTS[index];
                    ticks++;
                    runScene(mc, shot.scene(), ticks);
                    if (ticks == shot.grabTick()) {
                        mc.getToasts().clear();
                    }
                    if (ticks == shot.grabTick() + 2) {
                        grab(mc, shot);
                        next(mc);
                    }
                }
                case FINISHING -> {
                    if (pendingWrites == 0 || ++ticks > 200) {
                        LOG.info("UI_SHOTS: done, {} screenshots in {}", SHOTS.length, SHOTS_DIR);
                        mc.options.guiScale().set(savedScale);
                        mc.options.pauseOnLostFocus = savedPauseOnLostFocus;
                        phase = Phase.TITLE;
                        busy = true;
                        mc.stop();
                    }
                }
            }
        } catch (Throwable t) {
            LOG.error("UI_SHOTS: FAILED", t);
            busy = true;
            mc.stop();
        }
    }

    // ---- the world ----------------------------------------------------------------------------------------------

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
        LOG.info("UI_SHOTS: creating the test world");
        // Loading a world runs the game loop from inside this call; the tick handler stays out of the way.
        busy = true;
        try {
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(0L, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
        } finally {
            busy = false;
        }
    }

    /** A Baton in hand, a door to bind, a named cow to bind, noon. Runs on the integrated server's thread. */
    private static void setUpWorld(Minecraft mc) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            throw new IllegalStateException("no integrated server");
        }
        mc.getTutorial().setStep(TutorialSteps.NONE);
        BlockPos base = mc.player.blockPosition();
        home = base;
        doorPos = base.offset(3, 0, 2);
        BlockPos door = doorPos;
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayers().get(0);
            ServerLevel level = player.serverLevel();
            player.getInventory().setItem(player.getInventory().selected, new ItemStack(AAItems.TUNING_BATON.get()));
            level.setDayTime(6000L);
            level.setBlock(door, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER),
                    18);
            level.setBlock(door.above(),
                    Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 18);
            Cow cow = EntityType.COW.create(level);
            if (cow != null) {
                cow.moveTo(base.getX() - 2.5, base.getY(), base.getZ() + 3.5, 200f, 0f);
                cow.setCustomName(Component.literal("Bessie"));
                cow.setNoAi(true);
                level.addFreshEntity(cow);
            }
        });
        LOG.info("UI_SHOTS: world ready at {}", base);
    }

    // ---- scenes -------------------------------------------------------------------------------------------------

    private static void runScene(Minecraft mc, int scene, int tick) {
        BlockPos base = home;
        if (base == null || mc.player == null) {
            return;
        }
        switch (scene) {
            case 0 -> {
                // A new zone from the Baton's selection, searching the vanilla sounds.
                if (tick == 1) {
                    select(base);
                    StudioOpener.openFromAir();
                } else if (tick == 10) {
                    search("music_disc");
                } else if (tick == 22) {
                    clickBrowserRow(mc, 5);
                }
            }
            case 1 -> {
                // The same zone, saved on the server: it starts playing and shows up in the drawer.
                if (tick == 1) {
                    select(base);
                    StudioOpener.openFromAir();
                } else if (tick == 10) {
                    search("music_disc.cat");
                } else if (tick == 22) {
                    clickBrowserRow(mc, 0);
                } else if (tick == 34) {
                    clickButton(mc, "screen.acoustic_architect.inspector.create");
                }
            }
            case 2 -> {
                // A block binding on the door, with files dropped on the window.
                if (tick == 1 && doorPos != null) {
                    StudioOpener.openForBlock(doorPos);
                } else if (tick == 10 && mc.screen != null) {
                    mc.screen.onFilesDrop(List.of(Path.of("Vault Door Slam.wav"), Path.of("Hinge Creak.ogg"),
                            Path.of("field notes.txt")));
                }
            }
            case 3 -> {
                // An entity binding on a small screen, with the drawer floated open and the library tab.
                if (tick == 1) {
                    for (Entity entity : mc.level.entitiesForRendering()) {
                        if (entity instanceof Cow cow) {
                            StudioOpener.openForEntity(cow);
                            break;
                        }
                    }
                } else if (tick == 10) {
                    clickTab(mc, 1);
                } else if (tick == 20) {
                    clickButton(mc, "screen.acoustic_architect.drawer.show");
                }
            }
            case 4 -> {
                // A new ambient zone whose cue is a shuffled playlist, scrolled to its cue, routing and reverb.
                if (tick == 1) {
                    List<CueClip> clips = List.of(vanilla("ambient.cave"), vanilla("ambient.soul_sand_valley.mood"),
                            vanilla("block.amethyst_block.chime"));
                    SoundCueProfile cue = new SoundCueProfile("Crypt ambience", clips, PlaybackMode.SHUFFLE_PLAYLIST,
                            1.4f, 1f, 0.05f, 0.1f, 0, 200, 900, AnalogMapping.NONE);
                    AcousticZone zone = AcousticZone.create(mc.player.getUUID(),
                                    mc.player.getGameProfile().getName(),
                                    new ZoneShape.Box(base.offset(-6, -1, -6), base.offset(6, 5, 6)))
                            .withLabel("Crypt").withChannel(Channel.AMBIENT).withCue(cue)
                            .withAcoustics(new ZoneAcoustics(ReverbPreset.STONE_ROOM, 0.55f));
                    mc.setScreen(new AcousticStudioScreen(StudioContext.zone(zone, true, base)));
                } else if (tick == 14) {
                    scrollInspector(mc, -6);
                }
            }
            case 7, 8 -> {
                // Layered music: a base stem plus stems for combat, night and rain, scrolled to the cue so the
                // "Layer plays when" row shows. Scene 8 has a fifth clip, which gets the "first 4" warning.
                if (tick == 1) {
                    List<CueClip> clips = new ArrayList<>(List.of(
                            vanilla("music.overworld.meadow"),
                            vanilla("music.dragon").withLayer(LayerRule.COMBAT),
                            vanilla("music.overworld.deep_dark").withLayer(LayerRule.NIGHT),
                            vanilla("weather.rain").withLayer(LayerRule.RAIN)));
                    if (scene == 8) {
                        clips.add(vanilla("ambient.cave").withLayer(LayerRule.UNDERWATER));
                    }
                    SoundCueProfile cue = new SoundCueProfile("Keep theme", clips, PlaybackMode.LAYERED,
                            1f, 1f, 0f, 0f, 0, 0, 0, AnalogMapping.NONE);
                    AcousticZone zone = AcousticZone.create(mc.player.getUUID(),
                                    mc.player.getGameProfile().getName(),
                                    new ZoneShape.Box(base.offset(-8, -1, -8), base.offset(8, 9, 8)))
                            .withLabel("Keep").withChannel(Channel.MUSIC).withCue(cue);
                    mc.setScreen(new AcousticStudioScreen(StudioContext.zone(zone, true, base)));
                } else if (tick == 14) {
                    scrollInspector(mc, -6);
                }
            }
            case 5 -> {
                // Nothing selected: the library on its own.
                if (tick == 1) {
                    ClientSelection.clearAll();
                    StudioOpener.openFromAir();
                } else if (tick == 10) {
                    search("ambient cave");
                } else if (tick == 22) {
                    clickBrowserRow(mc, 1);
                }
            }
            default -> {
                // The saved zone again (it is the selected zone now), scrolled to its routing and (dry) reverb.
                if (tick == 1) {
                    StudioOpener.openFromAir();
                } else if (tick == 14) {
                    scrollInspector(mc, -11);
                }
            }
        }
    }

    private static void select(BlockPos base) {
        ClientSelection.clearAll();
        ClientSelection.setPosA(base.offset(-7, -1, -7));
        ClientSelection.setPosB(base.offset(7, 6, 7));
    }

    private static CueClip vanilla(String path) {
        return new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:" + path)), ClipRange.FULL);
    }

    // ---- driving the screen through its own widgets -------------------------------------------------------------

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

    private static <T extends GuiEventListener> T need(Minecraft mc, Class<T> type, Predicate<T> test, String what) {
        Screen screen = mc.screen;
        T found = screen == null ? null : find(screen.children(), type, test);
        if (found == null) {
            throw new IllegalStateException("the Studio has no " + what);
        }
        return found;
    }

    private static void click(Minecraft mc, double x, double y) {
        Screen screen = mc.screen;
        if (screen != null) {
            screen.mouseClicked(x, y, 0);
            screen.mouseReleased(x, y, 0);
        }
    }

    private static void click(Minecraft mc, AbstractWidget widget) {
        click(mc, widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0);
    }

    /** Types into the browser's search box (the first text field outside the inspector). */
    private static void search(String text) {
        Minecraft mc = Minecraft.getInstance();
        need(mc, AATextField.class, field -> field.getX() < mc.screen.width / 3, "search box").setValue(text);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void clickBrowserRow(Minecraft mc, int row) {
        AAScrollList list = need(mc, AAScrollList.class, l -> l.getX() < mc.screen.width / 3, "source list");
        click(mc, list.getX() + 60.0, list.getY() + 1 + row * 16 + 8.0);
    }

    /** Clicks a tab of the source browser's tab bar (the leftmost tab bar). */
    private static void clickTab(Minecraft mc, int tab) {
        AATabBar tabs = need(mc, AATabBar.class, t -> t.getX() < mc.screen.width / 3, "browser tabs");
        click(mc, tabs.getX() + tabs.getWidth() * (tab + 0.5) / 3.0, tabs.getY() + tabs.getHeight() / 2.0);
    }

    private static void clickButton(Minecraft mc, String key) {
        click(mc, need(mc, AAButton.class, button -> button.getMessage().getContents() instanceof TranslatableContents
                contents && contents.getKey().equals(key), "button " + key));
    }

    private static void scrollInspector(Minecraft mc, double wheel) {
        AAScrollPane pane = need(mc, AAScrollPane.class, p -> true, "inspector pane");
        pane.mouseScrolled(pane.getX() + 4.0, pane.getY() + 4.0, wheel);
    }

    // ---- the run ------------------------------------------------------------------------------------------------

    private static void next(Minecraft mc) {
        index++;
        ticks = 0;
        if (index >= SHOTS.length) {
            phase = Phase.FINISHING;
            mc.setScreen(null);
            return;
        }
        Shot shot = SHOTS[index];
        mc.setScreen(null);
        mc.getToasts().clear();
        mc.getWindow().setWindowed(shot.guiWidth() * shot.scale(), shot.guiHeight() * shot.scale());
        mc.options.guiScale().set(shot.scale());
        mc.resizeDisplay();
        LOG.info("UI_SHOTS: {} window {}x{} gui {}x{} scale {}", shot.name(), mc.getWindow().getWidth(),
                mc.getWindow().getHeight(), mc.getWindow().getGuiScaledWidth(),
                mc.getWindow().getGuiScaledHeight(), mc.getWindow().getGuiScale());
    }

    private static void grab(Minecraft mc, Shot shot) {
        File dir = new File(SHOTS_DIR);
        String file = shot.name() + ".png";
        pendingWrites++;
        // Screenshot.grab always writes into a "screenshots" folder under the directory it is given; once the
        // file is written it is moved up into the directory that was asked for.
        Screenshot.grab(dir, file, mc.getMainRenderTarget(), message -> {
            try {
                Path written = dir.toPath().resolve(Screenshot.SCREENSHOT_DIR).resolve(file);
                Files.move(written, dir.toPath().resolve(file), StandardCopyOption.REPLACE_EXISTING);
                LOG.info("UI_SHOTS: saved {}", file);
            } catch (IOException e) {
                LOG.error("UI_SHOTS: could not move {}: {}", file, e.toString());
            } finally {
                mc.execute(() -> pendingWrites--);
            }
        });
    }
}
