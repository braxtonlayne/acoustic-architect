package net.acousticarchitect.client.ui.preview;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.acousticarchitect.AcousticArchitect;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.Commands;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev-only ways into {@link UiPreviewScreen}. Nothing here is registered in a normal game: the only thing that
 * always runs is two one-shot mod-bus listeners that check the system properties below and return.
 *
 * <ul>
 *   <li>{@code -Dacoustic_architect.uiPreview=true}: registers the key mapping "Open UI preview" (F9; it also
 *       works on the title screen) and the client command {@code /aa_ui_preview}.</li>
 *   <li>{@code -Dacoustic_architect.uiShots=<dir>}: once the title screen is up, opens the preview at several
 *       window sizes and GUI scales, saves a screenshot of each into {@code <dir>} with
 *       {@link Screenshot#grab}, and closes the game. The log says {@code UI_SHOTS: done}.
 *       Run it with {@code runClient -PuiShots=<absolute dir>}.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class UiPreviewHooks {
    private static final Logger LOG = LoggerFactory.getLogger("AcousticUiPreview");
    private static final boolean PREVIEW = Boolean.getBoolean("acoustic_architect.uiPreview");
    private static final String SHOTS_DIR = System.getProperty("acoustic_architect.uiShots", "");
    private static final KeyMapping OPEN_KEY = new KeyMapping("key.acoustic_architect.ui_preview",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F9, "key.categories.misc");

    private UiPreviewHooks() {}

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        if (PREVIEW) {
            event.register(OPEN_KEY);
        }
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        if (PREVIEW) {
            MinecraftForge.EVENT_BUS.register(PreviewEvents.class);
        }
        if (!SHOTS_DIR.isEmpty()) {
            MinecraftForge.EVENT_BUS.register(ShotEvents.class);
        }
    }

    /** Listeners that exist only with {@code uiPreview=true}. */
    public static final class PreviewEvents {
        private PreviewEvents() {}

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END && OPEN_KEY.consumeClick()) {
                Minecraft.getInstance().setScreen(new UiPreviewScreen());
            }
        }

        @SubscribeEvent
        public static void onScreenKey(ScreenEvent.KeyPressed.Post event) {
            if (event.getScreen() instanceof TitleScreen
                    && OPEN_KEY.matches(event.getKeyCode(), event.getScanCode())) {
                Minecraft.getInstance().setScreen(new UiPreviewScreen());
            }
        }

        @SubscribeEvent
        public static void onRegisterCommands(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(Commands.literal("aa_ui_preview").executes(context -> {
                Minecraft mc = Minecraft.getInstance();
                // Next tick: the chat screen that sent the command is still closing.
                mc.tell(() -> mc.setScreen(new UiPreviewScreen()));
                return 1;
            }));
        }
    }

    /** One screenshot: GUI-scaled size, GUI scale, scripted state, and whether to hold the loading shimmer. */
    private record Shot(String name, int guiWidth, int guiHeight, int scale, int demo, boolean loading) {
    }

    /** The screenshot run. Exists only with {@code uiShots=<dir>}. */
    public static final class ShotEvents {
        private static final Shot[] SHOTS = {
                new Shot("studio_640x360_default", 640, 360, 2, 0, false),
                new Shot("studio_800x450_dropdown_handle_toast", 800, 450, 2, 1, false),
                new Shot("studio_640x360_zoomed_import_block", 640, 360, 2, 2, false),
                new Shot("studio_480x270_compact", 480, 270, 3, 0, false),
                new Shot("studio_480x270_drawer_overlay", 480, 270, 3, 3, false),
                new Shot("studio_640x360_loading", 640, 360, 2, 0, true),
                new Shot("studio_1280x720_scale1", 1280, 720, 1, 0, false),
                new Shot("studio_800x450_scrolled", 800, 450, 2, 4, false),
        };
        private static final int SETTLE_TICKS = 30, DEMO_TICK = 12;

        private static int idle;
        private static int index = -1;
        private static int ticks;
        private static int pendingWrites;
        private static int watchdog;
        private static int savedScale = -1;
        private static boolean finishing;

        private ShotEvents() {}

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            try {
                if (++watchdog > 20 * 180) {
                    throw new IllegalStateException("screenshot run still not done after three minutes");
                }
                if (index < 0) {
                    // Wait for the first menu screen to be up and the loading overlay gone. On a fresh run
                    // directory that screen is the accessibility onboarding screen, not the title screen.
                    if (watchdog % 200 == 0) {
                        LOG.info("UI_SHOTS: waiting, screen={} overlay={}",
                                mc.screen == null ? "none" : mc.screen.getClass().getSimpleName(),
                                mc.getOverlay() == null ? "none" : mc.getOverlay().getClass().getSimpleName());
                    }
                    if (mc.screen != null && mc.level == null && mc.getOverlay() == null && ++idle > 30) {
                        savedScale = mc.options.guiScale().get();
                        next(mc);
                    }
                    return;
                }
                if (finishing) {
                    if (pendingWrites == 0 || ++ticks > 200) {
                        LOG.info("UI_SHOTS: done, {} screenshots in {}", SHOTS.length, SHOTS_DIR);
                        mc.options.guiScale().set(savedScale);
                        mc.stop();
                    }
                    return;
                }
                Shot shot = SHOTS[index];
                ticks++;
                if (ticks == DEMO_TICK && mc.screen instanceof UiPreviewScreen preview) {
                    preview.applyDemo(shot.demo());
                }
                if (ticks == SETTLE_TICKS) {
                    grab(mc, shot);
                    next(mc);
                }
            } catch (Throwable t) {
                LOG.error("UI_SHOTS: FAILED", t);
                mc.stop();
            }
        }

        private static void next(Minecraft mc) {
            index++;
            ticks = 0;
            if (index >= SHOTS.length) {
                finishing = true;
                return;
            }
            Shot shot = SHOTS[index];
            mc.getToasts().clear();
            mc.getWindow().setWindowed(shot.guiWidth() * shot.scale(), shot.guiHeight() * shot.scale());
            mc.options.guiScale().set(shot.scale());
            mc.resizeDisplay();
            UiPreviewScreen screen = new UiPreviewScreen();
            if (shot.loading()) {
                screen.holdLoading();
            }
            mc.setScreen(screen);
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
}
