package net.acousticarchitect.client.hud;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.audio.AcousticMixer;
import net.acousticarchitect.client.audio.AcousticSoundInstance;
import net.acousticarchitect.client.audio.CueSource;
import net.acousticarchitect.client.audio.MotionDriver;
import net.acousticarchitect.client.audio.PlaybackLabel;
import net.acousticarchitect.client.screen.StudioKeys;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.ToneFilter;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * The acoustic debug panel for builders: the zones the camera is inside of, the one that wins each channel, and what
 * is playing with its volume. Off by default ({@code debugHud} in the client config, or the Debug HUD key).
 *
 * <p>Steady frames do no work: every frame it computes a fingerprint of the zone revision and the mixer's state
 * (allocation-free), and rebuilds the cached lines only when that fingerprint changes.
 */
@Mod.EventBusSubscriber(modid = AcousticArchitect.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AcousticDebugHud {
    /** The Controls key that toggles the panel. Unbound by default. */
    public static final KeyMapping TOGGLE_KEY = new KeyMapping("key.acoustic_architect.debug_hud",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.misc");

    private static final String OVERLAY_ID = "acoustic_debug";
    private static final int MARGIN = 4;
    /** Where the panel starts while F3 is open: below the vanilla debug text column (approximate). */
    private static final int DEBUG_TEXT_BOTTOM = 230;
    private static final int TEXT_COLOR = 0xFFFFFF;

    /** Set by {@link AcousticDebugTicks} from the config each client tick. */
    private static volatile boolean visible;

    private static String[] lines = new String[0];
    private static long builtFor;
    private static boolean built;

    private AcousticDebugHud() {
    }

    static void setVisible(boolean value) {
        visible = value;
    }

    public static boolean isVisible() {
        return visible;
    }

    /** The panel's lines as they would be drawn now (rebuilt fresh; for dev diagnostics and tests). */
    public static String[] currentLines() {
        return rebuild(new LangText());
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_KEY);
    }

    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll(OVERLAY_ID, AcousticDebugHud::render);
    }

    private static void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth,
                               int screenHeight) {
        if (!visible) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.font == null) {
            return;
        }
        long fingerprint = fingerprint();
        if (!built || fingerprint != builtFor) {
            lines = rebuild(new LangText());
            builtFor = fingerprint;
            built = true;
        }
        int y = mc.options.renderDebug ? DEBUG_TEXT_BOTTOM : MARGIN;
        int step = mc.font.lineHeight + 1;
        for (int i = 0; i < lines.length; i++) {
            graphics.drawString(mc.font, lines[i], MARGIN, y, TEXT_COLOR, true);
            y += step;
        }
    }

    /** Allocation-free hash of everything the panel shows. */
    static long fingerprint() {
        AcousticMixer mixer = AcousticMixer.get();
        long h = AcousticHudModel.mix(AcousticHudModel.SEED, ClientZoneCache.get().revision());
        int inside = mixer.insideCount();
        h = AcousticHudModel.mix(h, inside);
        for (int i = 0; i < inside; i++) {
            CueSource s = mixer.insideAt(i);
            h = mixId(h, s.id());
            h = AcousticHudModel.mix(h, s.priority());
            h = AcousticHudModel.mix(h, s.channel().ordinal());
        }
        int playing = mixer.playingCount();
        h = AcousticHudModel.mix(h, playing);
        for (int i = 0; i < playing; i++) {
            AcousticSoundInstance inst = mixer.playingAt(i);
            h = AcousticHudModel.mix(h, inst.soundId());
            h = mixId(h, inst.source().id());
            h = AcousticHudModel.mix(h, AcousticHudModel.volumePercent(inst.getVolume()));
            h = AcousticHudModel.mix(h, inst.isFadingOut() ? 1 : 0);
            h = AcousticHudModel.mix(h, inst.occlusionRoute());
            h = AcousticHudModel.mix(h, inst.zoneFx().echoKey());
            h = AcousticHudModel.mix(h, inst.zoneFx().toneKey());
            MotionDriver m = inst.motion();
            if (m.moving() || m.dopplerOn()) {
                h = AcousticHudModel.mix(h, Float.floatToIntBits(m.path().speed()));
                h = AcousticHudModel.mix(h, Float.floatToIntBits(m.dopplerFactor()));
                h = AcousticHudModel.mix(h, Math.round(m.pitchFactor() * 100f));
            }
        }
        return h;
    }

    private static long mixId(long h, UUID id) {
        return AcousticHudModel.mix(AcousticHudModel.mix(h, id.getMostSignificantBits()), id.getLeastSignificantBits());
    }

    /** Collects the mixer's state and builds the lines. Runs only when the fingerprint changed. */
    private static String[] rebuild(AcousticHudModel.Text text) {
        AcousticMixer mixer = AcousticMixer.get();
        List<AcousticHudModel.ZoneEntry> zones = new ArrayList<>();
        for (int i = 0; i < mixer.insideCount(); i++) {
            CueSource s = mixer.insideAt(i);
            if (s.origin() instanceof AcousticZone zone) {
                zones.add(new AcousticHudModel.ZoneEntry(s.id(), s.label(), s.priority(), zone.shape().type(),
                        s.channel(), s.falloff()));
            }
        }
        List<AcousticHudModel.PlayingEntry> playing = new ArrayList<>();
        for (int i = 0; i < mixer.playingCount(); i++) {
            AcousticSoundInstance inst = mixer.playingAt(i);
            CueSource s = inst.source();
            playing.add(new AcousticHudModel.PlayingEntry(s.id(), s.channel(), PlaybackLabel.describe(s.cue(), inst.clip()),
                    clipName(inst.clip()), inst.getVolume(), inst.isFadingOut(), s.falloff(), s.directivity(),
                    inst.occlusionRoute(), inst.zoneFx().echoKey(), inst.zoneFx().toneKey(),
                    motionInfo(inst.motion())));
        }
        List<String> built = AcousticHudModel.build(zones, playing, text);
        return built.toArray(new String[0]);
    }

    private static AcousticHudModel.MotionInfo motionInfo(MotionDriver m) {
        if (!m.moving() && !m.dopplerOn()) {
            return AcousticHudModel.MotionInfo.NONE;
        }
        return new AcousticHudModel.MotionInfo(m.moving() ? m.path().speed() : 0f, m.moving() ? m.path().mode() : null,
                m.dopplerOn() ? m.dopplerFactor() : 0f, m.pitchFactor());
    }

    private static String clipName(CueClip clip) {
        if (clip == null) {
            return "";
        }
        AudioSourceRef ref = clip.source();
        if (ref instanceof AudioSourceRef.Custom custom) {
            return custom.displayName();
        }
        if (ref instanceof AudioSourceRef.Vanilla vanilla) {
            return vanilla.location().toString();
        }
        return "";
    }

    /** The panel's words, from lang keys. Only used when the panel rebuilds. */
    private static final class LangText implements AcousticHudModel.Text {
        @Override
        public String title() {
            return Component.translatable("hud.acoustic_architect.title").getString();
        }

        @Override
        public String channelHeader(Channel channel) {
            return Component.translatable("hud.acoustic_architect.channel",
                    Component.translatable(StudioKeys.enumKey(channel)).getString()).getString();
        }

        @Override
        public String noZones() {
            return Component.translatable("hud.acoustic_architect.no_zones").getString();
        }

        @Override
        public String zoneLine(String label, int priority, String shape, boolean winner) {
            String key = winner ? "hud.acoustic_architect.zone_winner" : "hud.acoustic_architect.zone";
            return Component.translatable(key, label, priority, shape).getString();
        }

        @Override
        public String nothingPlaying() {
            return Component.translatable("hud.acoustic_architect.nothing_playing").getString();
        }

        @Override
        public String playingLine(String cueName, String clipName, int volumePercent, boolean fading) {
            String key = fading ? "hud.acoustic_architect.playing_fading" : "hud.acoustic_architect.playing";
            return Component.translatable(key, cueName, clipName, volumePercent).getString();
        }

        @Override
        public String falloffLine(Falloff falloff) {
            return Component.translatable("hud.acoustic_architect.falloff",
                    Component.translatable("hud.acoustic_architect.falloff." + falloff.name().toLowerCase(Locale.ROOT))
                            .getString()).getString();
        }

        @Override
        public String coneLine(Directivity cone) {
            return Component.translatable("hud.acoustic_architect.cone", Math.round(cone.innerAngle()),
                    Math.round(cone.outerAngle()), Math.round(cone.outerGain() * 100f)).getString();
        }

        @Override
        public String routeLine(int pathBlocks) {
            return pathBlocks == 0 ? Component.translatable("hud.acoustic_architect.route.direct").getString()
                    : Component.translatable("hud.acoustic_architect.route.path", pathBlocks).getString();
        }

        @Override
        public String echoLine(int delayMs, int feedbackPercent, int mixPercent) {
            return Component.translatable("hud.acoustic_architect.echo", delayMs, feedbackPercent, mixPercent)
                    .getString();
        }

        @Override
        public String filterLine(ToneFilter filter, int amountPercent) {
            return Component.translatable("hud.acoustic_architect.filter",
                    Component.translatable("hud.acoustic_architect.filter." + filter.name().toLowerCase(Locale.ROOT))
                            .getString(), amountPercent).getString();
        }

        @Override
        public String motionLine(float speed, @Nullable MotionPath.Mode mode, float doppler, int pitchPercent) {
            String moving = mode == null ? Component.translatable("hud.acoustic_architect.motion.still").getString()
                    : Component.translatable("hud.acoustic_architect.motion.path", String.format(Locale.ROOT, "%.1f", speed),
                    Component.translatable("hud.acoustic_architect.motion.mode." + mode.name().toLowerCase(Locale.ROOT))
                            .getString()).getString();
            if (doppler <= 0f) {
                return Component.translatable("hud.acoustic_architect.motion", moving).getString();
            }
            return Component.translatable("hud.acoustic_architect.motion.doppler", moving,
                    String.format(Locale.ROOT, "%.1f", doppler), pitchPercent).getString();
        }

        @Override
        public String shape(ShapeType type) {
            return Component.translatable(StudioKeys.enumKey(type)).getString();
        }
    }
}
