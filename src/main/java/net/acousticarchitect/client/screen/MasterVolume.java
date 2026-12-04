package net.acousticarchitect.client.screen;

import net.acousticarchitect.AAConfig;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.client.audio.AcousticSoundInstance;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.SoundOptionsScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The mod's master volume ({@code AAConfig.CLIENT.masterVolume}) as the player changes it: the Studio's header
 * slider and an "Acoustic Architect" row in vanilla's Music &amp; Sound options both go through here. A change is
 * heard at once; the config file is written when the control is released or its screen closes, not on every step
 * of a drag.
 *
 * <p>In Sound Options the slider is added as a full-width row at the end of vanilla's own option list (through
 * {@code OptionsList#addBig}) rather than as a loose widget under it: the area under the list only has room beside
 * the Done button on wide windows, while a list row looks native, scrolls with the list and can never overlap
 * anything at any window size or GUI scale.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class MasterVolume {
    private static final String OPTION_KEY = StudioKeys.SCREEN + "master_volume.option";
    private static boolean dirty;

    private MasterVolume() {
    }

    /** The current value, 0..1 (1 while the config is not loaded yet). */
    public static float get() {
        try {
            return AAConfig.CLIENT.masterVolume.get().floatValue();
        } catch (IllegalStateException e) {
            return 1f;
        }
    }

    /** Applies a new value now and remembers that the config file needs writing. */
    public static void set(float value) {
        float v = Math.max(0f, Math.min(1f, value));
        try {
            AAConfig.CLIENT.masterVolume.set((double) v);
            dirty = true;
        } catch (IllegalStateException e) {
            // Config not loaded (title screen before any world): the value still applies for this session.
        }
        AcousticSoundInstance.setMasterVolume(v);
    }

    /** Writes the config file if the value changed since the last save. */
    public static void saveIfChanged() {
        if (!dirty) {
            return;
        }
        dirty = false;
        try {
            AAConfig.CLIENT.masterVolume.save();
        } catch (IllegalStateException e) {
            AcousticArchitect.LOG.warn("Could not save the master volume to the client config: {}", e.toString());
        }
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof SoundOptionsScreen)) {
            return;
        }
        for (GuiEventListener listener : event.getListenersList()) {
            if (listener instanceof OptionsList list) {
                list.addBig(new OptionInstance<>(OPTION_KEY,
                        OptionInstance.cachedConstantTooltip(Component.translatable(StudioKeys.TOOLTIP
                                + "master_volume")),
                        MasterVolume::label, OptionInstance.UnitDouble.INSTANCE, (double) get(),
                        value -> set(value.floatValue())));
                return;
            }
        }
    }

    private static Component label(Component caption, Double value) {
        return value <= 0.0 ? CommonComponents.optionStatus(caption, false)
                : Component.translatable("options.percent_value", caption, (int) Math.round(value * 100.0));
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        if (event.getScreen() instanceof SoundOptionsScreen) {
            saveIfChanged();
        }
    }
}
