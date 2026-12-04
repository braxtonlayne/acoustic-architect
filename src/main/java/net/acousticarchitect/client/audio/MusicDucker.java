package net.acousticarchitect.client.audio;

import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.acousticarchitect.mixin.client.MusicManagerAccessor;
import net.acousticarchitect.mixin.client.SoundEngineAccessor;
import net.acousticarchitect.mixin.client.SoundManagerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.util.Mth;

/**
 * Glue between {@link MusicDuckState} and vanilla's {@code MusicManager} (called from its mixin each tick): ramps the
 * playing vanilla track's OpenAL gain down on the sound thread, stops it when the ramp completes, and tells the mixin
 * to skip {@code MusicManager#tick} while zone music suppresses vanilla music.
 */
public final class MusicDucker {
    /** Ticks before vanilla may pick a new track after we stopped the old one (vanilla's own stop adds 100 to a huge value). */
    private static final int RESUME_DELAY_TICKS = 100;
    private static final MusicDucker INSTANCE = new MusicDucker();

    private final MusicDuckState state = new MusicDuckState();
    private volatile float channelVolume;
    private final Consumer<com.mojang.blaze3d.audio.Channel> setVolume = channel -> channel.setVolume(channelVolume);

    private MusicDucker() {
    }

    public static MusicDucker get() {
        return INSTANCE;
    }

    /** The ramp state (for diagnostics and tests). */
    public MusicDuckState state() {
        return state;
    }

    /**
     * One vanilla music tick.
     *
     * @return true when the vanilla tick must be skipped (no new vanilla track while zone music suppresses it)
     */
    public boolean onMusicTick(MusicManager manager) {
        state.tick(AcousticMixer.get().isSuppressingVanillaMusic());
        MusicManagerAccessor accessor = (MusicManagerAccessor) manager;
        SoundInstance current = accessor.acoustic_architect$getCurrentMusic();
        if (current != null) {
            if (state.shouldStopVanilla()) {
                manager.stopPlaying();
                accessor.acoustic_architect$setNextSongDelay(RESUME_DELAY_TICKS);
            } else if (state.gainChanged()) {
                applyGain(current);
            }
        }
        return state.blocksNewMusic();
    }

    private void applyGain(SoundInstance music) {
        Minecraft mc = Minecraft.getInstance();
        float base = music.getVolume() * mc.options.getSoundSourceVolume(music.getSource());
        channelVolume = Mth.clamp(base, 0f, 1f) * state.gain();
        ChannelAccess.ChannelHandle handle = handleOf(mc, music);
        if (handle != null) {
            handle.execute(setVolume);
        }
    }

    @Nullable
    private static ChannelAccess.ChannelHandle handleOf(Minecraft mc, SoundInstance instance) {
        return ((SoundEngineAccessor) ((SoundManagerAccessor) mc.getSoundManager()).acoustic_architect$getSoundEngine())
                .acoustic_architect$getInstanceToChannel().get(instance);
    }
}
