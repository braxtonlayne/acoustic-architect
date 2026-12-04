package net.acousticarchitect.client.audio;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.audio.PcmLimiter;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.mixin.client.MusicManagerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Dev-only end-to-end check of client playback and the music mixin, run on the title screen and then quitting the
 * game. Registered only when the JVM property {@code acoustic_architect.audioSmoke=true} is set (the Gradle property
 * {@code -PaudioSmoke=true} adds it to {@code runClient}). Never active in a normal game.
 *
 * <p>Steps, all logged with the prefix {@code AUDIO SMOKE}: (1) wait for vanilla menu music, then play a looping,
 * clipped vanilla music clip as a MUSIC cue that suppresses vanilla music, and verify the vanilla track is ducked and
 * stopped, that no new vanilla track starts, that the clip loops past its length, and that the limiter held; (2) fade
 * the cue out and verify the duck releases; (3) play a stereo clip as POSITIONAL_3D (it must come out mono) and drive
 * the occlusion filter. Ends with {@code AUDIO SMOKE RESULT: PASS} or {@code FAIL}, then quits.
 */
public final class AudioSmoke {
    /** JVM property that turns the smoke test on. */
    public static final String PROPERTY = "acoustic_architect.audioSmoke";
    private static final int SETTLE_TICKS = 60;
    private static final int WAIT_FOR_MUSIC_TICKS = 900;
    private static final int RAMP_LOG_TICKS = 20;
    private static final int LOOP_TICKS = 160;
    private static final int RELEASE_TICKS = 140;
    private static final int POSITIONAL_TICKS = 60;
    private static final long RATE = 44100L;
    private static final int BURST_COUNT = 30;
    private static final int BURST_PER_TICK = 5;

    private enum Step { SETTLE, WAIT_MUSIC, DUCKING, RELEASE, POSITIONAL, OCCLUDED, WARM, BURST, DONE }

    private final List<String> failures = new ArrayList<>();
    private Step step = Step.SETTLE;
    private int ticks;
    private AcousticSoundInstance zoneMusic;
    private AcousticSoundInstance positional;
    private AcousticSoundInstance burstMusic;
    private long burstBytesBefore;
    private long servedBefore;
    private long preparedBefore;
    private final List<AcousticSoundInstance> burst = new ArrayList<>();

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || step == Step.DONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) {
            return;
        }
        ticks++;
        switch (step) {
            case SETTLE -> {
                if (ticks >= SETTLE_TICKS) {
                    log("title screen reached; waiting for vanilla menu music");
                    advance(Step.WAIT_MUSIC);
                }
            }
            case WAIT_MUSIC -> {
                if (((MusicManagerAccessor) mc.getMusicManager()).acoustic_architect$getCurrentMusic() != null) {
                    startDucking(mc);
                } else if (ticks >= WAIT_FOR_MUSIC_TICKS) {
                    fail("vanilla menu music never started (music volume 0?), ducking could not be tested");
                    startDucking(mc);
                }
            }
            case DUCKING -> tickDucking(mc);
            case RELEASE -> tickRelease(mc);
            case POSITIONAL -> tickPositional();
            case OCCLUDED -> tickOccluded();
            case WARM -> tickWarm(mc);
            case BURST -> tickBurst(mc);
            default -> {
            }
        }
    }

    private void startDucking(Minecraft mc) {
        boolean vanillaPlaying = ((MusicManagerAccessor) mc.getMusicManager()).acoustic_architect$getCurrentMusic() != null;
        CueSource src = source(Channel.MUSIC, SpatialMode.UI_2D, true);
        zoneMusic = AcousticMixer.get().playPreview(src, 0, true, 0, 0, 0);
        if (zoneMusic == null) {
            fail("preview of looping clipped vanilla music did not start");
            advance(Step.POSITIONAL);
            return;
        }
        log("started looping clipped zone music " + src.cue().clips().get(0).range() + "; vanilla music playing="
                + vanillaPlaying + ", ducking ramp=" + MusicDuckState.RAMP_TICKS + " ticks");
        advance(Step.DUCKING);
    }

    private void tickDucking(Minecraft mc) {
        MusicDuckState duck = MusicDucker.get().state();
        MusicManagerAccessor music = (MusicManagerAccessor) mc.getMusicManager();
        if (ticks % RAMP_LOG_TICKS == 0 && ticks <= 3 * RAMP_LOG_TICKS) {
            log("tick " + ticks + ": duck gain=" + duck.gain() + ", vanilla music "
                    + (music.acoustic_architect$getCurrentMusic() != null ? "still playing" : "stopped"));
        }
        PcmAudioStream stream = zoneMusic.pcmStream();
        if (ticks == LOOP_TICKS) {
            check(!zoneMusic.hasFailed(), "zone music failed to open");
            check(stream != null, "zone music stream was never opened");
            if (stream != null) {
                long loopBytes = 3L * RATE * 2L * 2L;
                log("zone music streamed " + stream.bytesStreamed() + " bytes (clip is about " + loopBytes
                        + "), peak=" + stream.peak() + ", limiter ceiling=" + PcmLimiter.CEILING + ", eof="
                        + stream.isEof() + ", channels=" + stream.getFormat().getChannels());
                check(stream.bytesStreamed() > loopBytes, "clip did not loop: only " + stream.bytesStreamed() + " bytes");
                check(!stream.isEof(), "looping clip reached EOF");
                check(stream.peak() <= PcmLimiter.CEILING + 1e-4f, "limiter ceiling exceeded: " + stream.peak());
            }
            check(music.acoustic_architect$getCurrentMusic() == null, "vanilla music was not stopped by the duck");
            check(duck.blocksNewMusic() && duck.gain() == 0f, "duck state not fully ducked: gain=" + duck.gain());
            zoneMusic.beginStop(20);
            log("zone music fading out; vanilla music must stay blocked until it ends");
            advance(Step.RELEASE);
        }
    }

    private void tickRelease(Minecraft mc) {
        MusicDuckState duck = MusicDucker.get().state();
        if (ticks == 10) {
            check(duck.blocksNewMusic() || zoneMusic.isStopped(), "vanilla music unblocked while zone music still fading");
        }
        if (ticks >= RELEASE_TICKS) {
            check(!AcousticMixer.get().isSuppressingVanillaMusic(), "still suppressing vanilla music after fade-out");
            check(!duck.blocksNewMusic(), "vanilla music still blocked after the zone music ended");
            log("released: duck gain=" + duck.gain() + ", suppressing=" + AcousticMixer.get().isSuppressingVanillaMusic());
            CueSource src = source(Channel.SFX, SpatialMode.POSITIONAL_3D, false);
            positional = AcousticMixer.get().playPreview(src, 0, true, 4, 0, 0);
            if (positional == null) {
                fail("3D preview did not start");
                finish(mc);
                return;
            }
            advance(Step.POSITIONAL);
        }
    }

    private void tickPositional() {
        if (positional == null) {
            advance(Step.OCCLUDED);
            return;
        }
        if (ticks == POSITIONAL_TICKS) {
            PcmAudioStream stream = positional.pcmStream();
            check(!positional.hasFailed() && stream != null, "3D clip did not open");
            if (stream != null) {
                log("3D clip: channels=" + stream.getFormat().getChannels() + " (stereo source downmixed), streamed="
                        + stream.bytesStreamed() + " bytes, peak=" + stream.peak());
                check(stream.getFormat().getChannels() == 1, "3D clip is not mono");
                check(stream.peak() <= PcmLimiter.CEILING + 1e-4f, "limiter ceiling exceeded in 3D clip");
            }
            positional.setOcclusionTarget(1f);
            log("occlusion target set to 1.0 (wall between listener and source)");
            advance(Step.OCCLUDED);
        }
    }

    private void tickOccluded() {
        if (positional != null && ticks == 40) {
            log("occlusion amount=" + positional.occlusionAmount() + ", EFX: " + AcousticSoundInstance.occlusionFilterStatus());
            check(positional.occlusionAmount() >= 0.99f, "occlusion did not ramp up");
            positional.setOcclusionTarget(0f);
        }
        if (positional != null && ticks == 80) {
            log("occlusion released, EFX: " + AcousticSoundInstance.occlusionFilterStatus());
            positional.stopNow();
            startWarm(Minecraft.getInstance());
        }
        if (positional == null) {
            startWarm(Minecraft.getInstance());
        }
    }

    private void startWarm(Minecraft mc) {
        CueSource music = source(Channel.MUSIC, SpatialMode.UI_2D, false);
        burstMusic = AcousticMixer.get().playPreview(music, 0, true, 0, 0, 0);
        if (burstMusic == null) {
            fail("streamed music for the one-shot burst did not start");
            finish(mc);
            return;
        }
        // the first play of a file streams (its header is probed off-thread); later plays are static
        AcousticMixer.get().playOneShot(shortSource(), 0, 0, 0, 0);
        log("burst test: looping streamed music started, probing the short cue header (the first play streams)");
        advance(Step.WARM);
    }

    private void tickWarm(Minecraft mc) {
        if (ticks < 40) {
            return;
        }
        PcmAudioStream stream = burstMusic.pcmStream();
        if (stream == null) {
            fail("streamed music has no stream after 40 ticks");
            finish(mc);
            return;
        }
        StaticPcmCache cache = StaticPcmCache.get();
        burstBytesBefore = stream.bytesStreamed();
        servedBefore = cache.servedCount();
        preparedBefore = cache.preparedCount();
        log("burst test: music streamed " + burstBytesBefore + " bytes so far; firing " + BURST_COUNT
                + " short one-shots, " + BURST_PER_TICK + " per tick");
        advance(Step.BURST);
    }

    private void tickBurst(Minecraft mc) {
        if (ticks <= BURST_COUNT / BURST_PER_TICK) {
            CueSource src = shortSource();
            for (int i = 0; i < BURST_PER_TICK; i++) {
                AcousticSoundInstance inst = AcousticMixer.get().playOneShot(src, 0, 0, 0, 0);
                if (inst == null) {
                    fail("one-shot " + burst.size() + " did not start");
                } else {
                    burst.add(inst);
                }
            }
            return;
        }
        if (ticks < BURST_COUNT / BURST_PER_TICK + 40) {
            return;
        }
        StaticPcmCache cache = StaticPcmCache.get();
        int statics = 0;
        int failed = 0;
        for (AcousticSoundInstance inst : burst) {
            if (inst.isStatic()) {
                statics++;
            }
            if (inst.hasFailed()) {
                failed++;
            }
        }
        long served = cache.servedCount() - servedBefore;
        long prepared = cache.preparedCount() - preparedBefore;
        PcmAudioStream stream = burstMusic.pcmStream();
        long bytesNow = stream == null ? -1 : stream.bytesStreamed();
        log("burst test: " + burst.size() + " one-shots started, " + statics + " static, " + failed + " failed; engine asked the static cache "
                + served + " times, " + prepared + " clip(s) decoded, cache " + cache.cachedClips() + " clip(s) "
                + cache.cachedBytes() + " bytes; music streamed " + burstBytesBefore + " -> " + bytesNow + " bytes, eof="
                + (stream != null && stream.isEof()) + ", failed=" + burstMusic.hasFailed());
        check(burst.size() == BURST_COUNT, "only " + burst.size() + " of " + BURST_COUNT + " one-shots started");
        check(statics == burst.size(), (burst.size() - statics) + " one-shots were not static");
        check(failed == 0, failed + " one-shots failed");
        check(served >= burst.size(), "static cache served " + served + " requests for " + burst.size() + " one-shots");
        check(prepared <= 1, "the same clip was decoded " + prepared + " times");
        check(!burstMusic.hasFailed() && stream != null && !stream.isEof(), "streamed music stopped during the burst");
        check(bytesNow > burstBytesBefore, "streamed music did not keep streaming: " + burstBytesBefore + " -> " + bytesNow);
        burstMusic.stopNow();
        finish(mc);
    }

    private static CueSource shortSource() {
        ClipRange range = new ClipRange(0, 6000, 0, 0f, 5);
        CueClip clip = new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:block.note_block.hat")), range);
        SoundCueProfile cue = new SoundCueProfile("Audio smoke one-shot", List.of(clip), PlaybackMode.ONE_SHOT, 1.0f,
                1f, 0f, 0f, 0, 0, 0, net.acousticarchitect.core.cue.AnalogMapping.NONE);
        UUID id = UUID.randomUUID();
        return new CueSource(cue, id, id, "smoke", "Audio smoke one-shot", false, Channel.SFX, 50, 0, 0, false,
                SpatialMode.UI_2D, 32f, false, cue, Conditions.ALWAYS, false, false, false, 0, 0, 0);
    }

    private static CueSource source(Channel channel, SpatialMode mode, boolean suppress) {
        ClipRange range = new ClipRange(2 * RATE, 5 * RATE, 2 * RATE, 0f, 5);
        CueClip clip = new CueClip(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:music.menu")), range);
        SoundCueProfile cue = new SoundCueProfile("Audio smoke", List.of(clip), PlaybackMode.LOOP, 1.0f,
                1f, 0f, 0f, 0, 0, 0, net.acousticarchitect.core.cue.AnalogMapping.NONE);
        UUID id = UUID.randomUUID();
        return new CueSource(cue, id, id, "smoke", "Audio smoke", false, channel, 50, 500, 500, suppress, mode, 32f,
                mode == SpatialMode.POSITIONAL_3D, cue, Conditions.ALWAYS, false, false, true, 0, 0, 0);
    }

    private void advance(Step next) {
        step = next;
        ticks = 0;
    }

    private void check(boolean ok, String message) {
        if (!ok) {
            fail(message);
        }
    }

    private void fail(String message) {
        failures.add(message);
        AcousticArchitect.LOG.error("AUDIO SMOKE FAILURE: {}", message);
    }

    private void finish(Minecraft mc) {
        step = Step.DONE;
        AcousticArchitect.LOG.info("AUDIO SMOKE RESULT: {}{}", failures.isEmpty() ? "PASS" : "FAIL",
                failures.isEmpty() ? "" : " " + failures);
        mc.stop();
    }

    private static void log(String message) {
        AcousticArchitect.LOG.info("AUDIO SMOKE: {}", message);
    }
}
