package net.acousticarchitect.client.tutorial;

import com.mojang.blaze3d.platform.InputConstants;
import javax.annotation.Nullable;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.tutorial.TutorialProgress;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * The ways into the tutorial on the client: the {@code /acousticarchitect tutorial} packet, the Studio's button (which
 * passes itself as the screen to come back to) and
 * a key (unbound by default). Also owns the progress file. Nothing here runs per tick: the key is checked only when
 * a key event arrives.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TutorialOpener {
    /** The Controls key that opens the tutorial. Unbound by default. */
    public static final KeyMapping OPEN_KEY = new KeyMapping("key.acoustic_architect.tutorial",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.misc");

    @Nullable
    private static TutorialProgress progress;

    private TutorialOpener() {
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN_KEY);
    }

    /** Opens the tutorial at {@code chapterId}, or where the player should start when it is null or empty. */
    public static void open(@Nullable String chapterId) {
        open(chapterId, null);
    }

    /**
     * Opens the tutorial from another screen: closing it (Esc, the close button, the last step's button) shows
     * {@code parent} again, the same instance with whatever state it had. With a null parent it closes to the game.
     */
    public static void open(@Nullable String chapterId, @Nullable Screen parent) {
        Minecraft.getInstance().setScreen(new TutorialScreen(chapterId == null || chapterId.isEmpty() ? null
                : chapterId, parent));
    }

    /** Which chapters were watched and whether tutorial sounds are on; read from the config folder on first use. */
    public static TutorialProgress progress() {
        TutorialProgress p = progress;
        if (p == null) {
            p = TutorialProgress.load(FMLPaths.CONFIGDIR.get().resolve(AcousticArchitect.MOD_ID + "-tutorial.txt"));
            progress = p;
        }
        return p;
    }

    /** Game-bus half: the key press. */
    @Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, value = Dist.CLIENT)
    public static final class Keys {
        private Keys() {
        }

        @SubscribeEvent
        public static void onKey(InputEvent.Key event) {
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_KEY.consumeClick()) {
                if (mc.screen == null && mc.player != null) {
                    open(null);
                }
            }
        }
    }
}
