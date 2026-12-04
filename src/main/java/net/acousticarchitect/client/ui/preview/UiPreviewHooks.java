package net.acousticarchitect.client.ui.preview;

import com.mojang.blaze3d.platform.InputConstants;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.client.screen.AcousticStudioScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
 *       With it, opening the real Studio in a build that has no audio implementation installs the made-up
 *       {@link PreviewClipEditors} so the clipper has something to show.</li>
 *   <li>{@code -Dacoustic_architect.uiShots=<dir>}: runs {@link StudioShots}, which screenshots the real Studio in
 *       a throwaway single-player world and closes the game. Run it with
 *       {@code runClient -PuiShots=<absolute dir>} (which also sets {@code uiPreview}).</li>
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
            MinecraftForge.EVENT_BUS.register(StudioShots.class);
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

        /** The real Studio is about to open: give it the made-up audio if this build has none. */
        @SubscribeEvent
        public static void onScreenOpening(ScreenEvent.Opening event) {
            if (event.getNewScreen() instanceof AcousticStudioScreen && PreviewClipEditors.installIfMissing()) {
                LOG.info("No Studio audio implementation is installed; using the made-up preview clips");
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
}
