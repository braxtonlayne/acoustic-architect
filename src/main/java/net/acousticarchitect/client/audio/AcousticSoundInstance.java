package net.acousticarchitect.client.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.audio.AudioFormatException;
import net.acousticarchitect.audio.PcmSource;
import net.acousticarchitect.audio.SyncedTimeline;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.client.studio.impl.PlayheadProbe;
import net.acousticarchitect.mixin.client.SoundEngineAccessor;
import net.acousticarchitect.mixin.client.SoundManagerAccessor;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * One playing sound of the mod, driven by Minecraft's own sound engine: the engine owns the OpenAL source, the volume
 * sliders, pause, pitch, 3D position and attenuation, and asks {@link #getStream} for the PCM, which comes from our
 * clip engine ({@link PcmAudioStream}) instead of a sounds.json entry. The {@link Sound} handed to the engine is built
 * here (stream = true, attenuation distance from the cue), so no resource-pack entry is needed.
 *
 * <p>Gain: the cue volume above 1 is applied to the PCM before the limiter ({@code pcmGain}); everything else
 * (fade envelope, master volume, occlusion duck, cue volume up to 1) is the instance volume, which the engine reads
 * every tick. UI_2D cues are relative to the listener with no attenuation; POSITIONAL_3D cues sit at a world position
 * (or follow an entity) with linear attenuation over the cue's distance and are mono so OpenAL can pan them.
 *
 * <p>Spatial wave I: a SMOOTH or FLAT {@link Falloff} plays with no engine attenuation and this instance multiplies the
 * curve of the listener distance into its volume each tick; a binding {@link Directivity} cone is set on the OpenAL
 * source (see {@link ConeEffect}) or, if that fails, multiplied into the volume. See {@link SpatialGain}.
 */
public final class AcousticSoundInstance extends AbstractTickableSoundInstance {
    /** Location used for all our instances (shows in debug output). */
    public static final ResourceLocation LOCATION = CoreCodec.parseId("acoustic_architect:stream");
    private static final SoundEvent EVENT = SoundEvent.createVariableRangeEvent(LOCATION);
    private static final WeighedSoundEvents WEIGHED = new WeighedSoundEvents(LOCATION, null);
    private static final float OCCLUSION_STEP = 0.1f;
    private static final float OCCLUSION_APPLY_DELTA = 0.02f;
    private static volatile float masterVolume = 1f;

    /** Replaced in place when its zone is edited without changing what plays (see {@link #replaceSource}). */
    private CueSource src;
    private final CueClip clip;
    private final AudioResolver.Located located;
    private final int soundId;
    private final boolean loop;
    private final boolean mono;
    private final float pcmGain;
    private final Sound streamSound;
    /** Resolves to the subtitle of a custom-audio cue (its display name); null for vanilla sources or no name. */
    @Nullable
    private final WeighedSoundEvents subtitleEvents;
    /** The vanilla sound event a Vanilla-sourced cue plays; its own subtitle is shown. Null for custom audio. */
    @Nullable
    private final ResourceLocation vanillaEvent;
    @Nullable
    private final StaticPcmCache.Entry staticEntry;
    private final FadeEnvelope envelope = new FadeEnvelope();
    /** Stem gain of a LAYERED cue (stays at 1 for every other sound). */
    private final LayerFader layerFader = new LayerFader();
    private final int followEntity;
    private boolean entityGone;
    private final boolean occlusionEnabled;
    private float sourceGain;
    private float occlusionTarget;
    private float occlusionCurrent;
    private float occlusionApplied;
    private final PathOcclusion.State pathState = new PathOcclusion.State();
    private int occlusionRoute = PathOcclusion.ROUTE_NONE;
    private volatile float occlusionPending;
    /** Zone echo and tone filter (wave J): routed keys, sound-thread values and what OpenAL accepted. */
    private final ZoneFxState fx = new ZoneFxState();
    /** Sets the source's one direct filter from the occlusion amount and the zone tone filter together. */
    private final Consumer<com.mojang.blaze3d.audio.Channel> occlusionTask =
            channel -> OcclusionFilter.apply(channel, fx, occlusionPending);
    private final Consumer<com.mojang.blaze3d.audio.Channel> echoTask = channel -> EchoEffects.apply(channel, fx);
    /** Reverb routing ({@link ReverbRouting} key) last sent to the sound thread, and the value that task reads. */
    private int reverbApplied = ReverbRouting.DRY;
    private volatile int reverbPending;
    private final Consumer<com.mojang.blaze3d.audio.Channel> reverbTask =
            channel -> ReverbEffects.apply(channel, reverbPending);
    // ---- spatial: falloff curve and sound cone (wave I)
    private static final int FACING_RECHECK_TICKS = 20;
    private final Falloff falloff;
    /** True when this instance drives the distance gain from {@link #falloff} (SMOOTH/FLAT, positional). */
    private final boolean curveFalloff;
    private final float falloffDistance;
    private float falloffGain = 1f;
    private final Directivity cone;
    private final boolean directional;
    private SpatialGain.ConeMode coneMode;
    private float coneGain = 1f;
    /** The cone axis in world space, and the axis last queued to the sound thread. */
    private final float[] axis = new float[3];
    private final float[] sentAxis = new float[3];
    private boolean coneSent;
    private volatile float pendingAxisX;
    private volatile float pendingAxisY;
    private volatile float pendingAxisZ;
    private final Consumer<com.mojang.blaze3d.audio.Channel> coneTask =
            channel -> ConeEffect.apply(channel, coneSpec(), pendingAxisX, pendingAxisY, pendingAxisZ);
    /** The block a followFacing cone reads FACING from (a block binding), or none. */
    private final boolean facingBlock;
    private final BlockPos.MutableBlockPos facingPos = new BlockPos.MutableBlockPos();
    private int facingTicks;
    private float entityYaw;
    private float entityPitch;
    private boolean entitySeen;
    /** Wave J: moves the sound along its route and keeps its OpenAL velocity for the Doppler shift. */
    private final MotionDriver motion;
    private volatile PcmAudioStream stream;
    // ---- synced playback (wave J): set on the client thread before play, read when the stream opens
    /** Seconds since the zone's sync anchor when {@link #syncTo} was called; negative when not synced. */
    private volatile double syncSeconds = -1.0;
    private volatile long syncNanos;
    private volatile float syncPitch = 1f;
    /** Frames the stream was moved into its timeline when it opened (added to {@link #playheadFrames}). */
    private volatile long syncedFrames;
    /** Measures the heard position for tempo-quantized layer changes; made on first use (client thread). */
    @Nullable
    private PlayheadProbe probe;
    private volatile boolean failed;

    /**
     * @param requestedVolume the volume wanted, {@code 0..2}; the part above 1 is applied to the PCM
     * @param maxVolume       the largest volume this instance may be asked for later (analog updates): sets the PCM gain
     */
    public AcousticSoundInstance(CueSource src, int soundId, CueClip clip, AudioResolver.Located located,
                                 SoundSource category, double x, double y, double z, int entityId, boolean loop,
                                 float requestedVolume, float maxVolume, float pitch, int fadeInTicks) {
        this(src, soundId, clip, located, category, x, y, z, entityId, loop, requestedVolume, maxVolume, pitch,
                fadeInTicks, false);
    }

    /**
     * As above; with {@code allowStatic} a short non-looping clip whose header is known plays as a static sound (see
     * {@link StaticPcmCache}) instead of taking a streaming channel. Previews that read {@link #pcmStream} pass false.
     */
    public AcousticSoundInstance(CueSource src, int soundId, CueClip clip, AudioResolver.Located located,
                                 SoundSource category, double x, double y, double z, int entityId, boolean loop,
                                 float requestedVolume, float maxVolume, float pitch, int fadeInTicks,
                                 boolean allowStatic) {
        this(src, soundId, clip, located, category, x, y, z, entityId, loop, requestedVolume, maxVolume, pitch,
                fadeInTicks, allowStatic, false);
    }

    /**
     * As above; {@code positional} makes the sound POSITIONAL_3D at {@code (x, y, z)} even when its source is a UI_2D
     * zone (SCATTER voices), with the zone's own occlusion setting.
     */
    public AcousticSoundInstance(CueSource src, int soundId, CueClip clip, AudioResolver.Located located,
                                 SoundSource category, double x, double y, double z, int entityId, boolean loop,
                                 float requestedVolume, float maxVolume, float pitch, int fadeInTicks,
                                 boolean allowStatic, boolean positional) {
        super(EVENT, category, RandomSource.create());
        this.src = src;
        this.soundId = soundId;
        this.clip = clip;
        this.located = located;
        this.loop = loop;
        this.mono = positional || src.spatialMode() == SpatialMode.POSITIONAL_3D;
        AudioHeader header = allowStatic && !loop ? StaticPcmCache.get().header(located) : null;
        boolean asStatic = allowStatic
                && StaticPcmPolicy.isStatic(loop, clip.range().startSample(), clip.range().endSample(), header);
        float rawGain = VolumeSplit.pcmGain(maxVolume);
        this.pcmGain = asStatic ? StaticPcmPolicy.quantizeGain(rawGain) : rawGain;
        this.followEntity = entityId;
        this.occlusionEnabled = (src.occlusion() || (positional && src.origin() instanceof AcousticZone zone
                && zone.occlusion())) && mono;
        this.pitch = pitch;
        this.looping = false;
        String subtitle = clip.source() instanceof AudioSourceRef.Custom custom
                ? SubtitleText.choose(custom.displayName(), src.cue().cueName()) : null;
        this.subtitleEvents = subtitle == null ? null : new SubtitleEvents(subtitle);
        this.vanillaEvent = clip.source() instanceof AudioSourceRef.Vanilla vanilla ? vanilla.location() : null;
        this.falloff = src.falloff();
        this.falloffDistance = Math.max(1, Math.round(src.attenuationDistance()));
        this.curveFalloff = SpatialGain.curveDrivenFalloff(falloff, mono);
        this.cone = src.directivity();
        this.directional = mono && cone.enabled();
        this.coneMode = SpatialGain.coneMode(cone.enabled(), mono, mono, ConeEffect.isAvailable());
        boolean block = false;
        if (src.origin() instanceof AcousticBinding b && b.target() instanceof BindingTarget.Block target) {
            facingPos.set(target.pos());
            block = cone.followFacing();
        }
        this.facingBlock = block;
        if (directional) {
            Directivity.directionFor(cone.yaw(), cone.pitch(), axis);
        }
        if (mono) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.attenuation = curveFalloff ? Attenuation.NONE : Attenuation.LINEAR;
            this.relative = false;
        } else {
            this.x = 0;
            this.y = 0;
            this.z = 0;
            this.attenuation = Attenuation.NONE;
            this.relative = true;
        }
        int distance = Math.max(1, Math.round(src.attenuationDistance()));
        if (asStatic) {
            StaticClipKey key = new StaticClipKey(located.identity(), clip.range().startSample(), clip.range().endSample(),
                    clip.range().normalizeGainDb(), clip.range().edgeFadeMs(), mono, pcmGain);
            long frames = StaticPcmPolicy.clippedFrames(clip.range().startSample(), clip.range().endSample(), header);
            this.staticEntry = StaticPcmCache.get().acquire(key, located, clip.range(),
                    StaticPcmPolicy.pcmBytes(frames, header.channels(), mono));
            this.streamSound = new Sound(StaticPcmCache.locationOf(key).toString(), ConstantFloat.of(1f),
                    ConstantFloat.of(1f), 1, Sound.Type.FILE, false, false, distance);
        } else {
            this.staticEntry = null;
            this.streamSound = new Sound(LOCATION.toString(), ConstantFloat.of(1f), ConstantFloat.of(1f), 1,
                    Sound.Type.FILE, true, false, distance);
        }
        this.sound = streamSound;
        this.sourceGain = Math.min(1f, Math.max(0f, requestedVolume) / pcmGain);
        this.envelope.start(fadeInTicks);
        this.motion = new MotionDriver(this, src, mono && !positional, x, y, z);
        applyMotionPosition();
        updateSpatial();
        refreshVolume();
    }

    /**
     * Synced playback: when the stream opens it starts {@code (gameTime - anchorTick + partialTick)} ticks into the
     * clip's timeline (plus the real time the open took), wrapped into the loop region, so every listener hears the
     * same point. Call on the client thread before the sound is played. Has no effect on a static (unstreamed) sound.
     */
    public void syncTo(long gameTime, long anchorTick, float partialTick) {
        syncPitch = pitch;
        syncNanos = System.nanoTime();
        syncSeconds = SyncedTimeline.elapsedSeconds(gameTime, anchorTick, partialTick, 0.0);
    }

    /** Frames the stream was moved into its timeline by {@link #syncTo} when it opened (0 when not synced). */
    public long syncedFrames() {
        return syncedFrames;
    }

    /** Master volume of the mod (config), applied to every instance. */
    public static void setMasterVolume(float v) {
        masterVolume = v;
    }

    // ---------------------------------------------------------------------------------------------- engine hooks

    @Nullable
    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        this.sound = streamSound;
        WeighedSoundEvents events = subtitleSource(manager);
        if (events == null) {
            return WEIGHED;
        }
        if (relative) {
            // The sound engine ignores a relative sound's position, but the subtitle overlay points an arrow at it:
            // put it on the listener so no arrow shows.
            Vec3 at = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            this.x = at.x;
            this.y = at.y;
            this.z = at.z;
        }
        return events;
    }

    /**
     * The sound events whose subtitle this instance shows, or null for none. Custom audio uses its own name; a Vanilla
     * cue reuses the vanilla event's events (and so its subtitle, if vanilla has one for it). The lookup is a map read
     * that returns the registry's existing object, so nothing is allocated per play.
     */
    @Nullable
    private WeighedSoundEvents subtitleSource(SoundManager manager) {
        if (subtitleEvents != null) {
            return SubtitleText.enabled(Minecraft.getInstance().options.showSubtitles().get(), true,
                    AAConfig.CLIENT.customSubtitles.get()) ? subtitleEvents : null;
        }
        if (vanillaEvent != null) {
            return SubtitleText.enabled(Minecraft.getInstance().options.showSubtitles().get(), false, false)
                    ? manager.getSoundEvent(vanillaEvent) : null;
        }
        return null;
    }

    /** The sound events of one instance whose subtitle is a literal name (no translation key to mis-format). */
    private static final class SubtitleEvents extends WeighedSoundEvents {
        private final Component subtitle;

        SubtitleEvents(String text) {
            super(LOCATION, null);
            this.subtitle = Component.literal(text);
        }

        @Nullable
        @Override
        public Component getSubtitle() {
            return subtitle;
        }
    }

    @Override
    public boolean canStartSilent() {
        return true; // a fade-in starts at volume 0; the engine would skip a silent sound otherwise
    }

    @Override
    public float getVolume() {
        return volume;
    }

    @Override
    public float getPitch() {
        return pitch * motion.fallbackPitch();
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary soundBuffers, Sound ignored, boolean looping) {
        return CompletableFuture.supplyAsync(this::openStream, Util.backgroundExecutor());
    }

    private AudioStream openStream() {
        try {
            PcmSource source = AudioResolver.open(located, Minecraft.getInstance().getResourceManager(), clip.range(),
                    loop, mono, pcmGain);
            double synced = syncSeconds;
            if (synced >= 0.0) {
                double seconds = synced + (System.nanoTime() - syncNanos) / 1.0e9;
                long frames = SyncedTimeline.elapsedFrames(seconds, source.sampleRate(), syncPitch);
                syncedFrames = source.seekTimeline(frames) ? frames : 0L;
            }
            PcmAudioStream s = new PcmAudioStream(source);
            stream = s;
            return s;
        } catch (IOException | AudioFormatException | RuntimeException e) {
            failed = true;
            AcousticArchitect.LOG.warn("Could not play {} for '{}': {}", located, src.label(), e.toString());
            return EmptyStream.INSTANCE;
        }
    }

    @Override
    public void tick() {
        envelope.tick();
        layerFader.tick();
        if (followEntity >= 0 && !entityGone) {
            followEntity();
        }
        updateMotion();
        if (occlusionEnabled) {
            updateOcclusion();
        }
        updateSpatial();
        refreshVolume();
        if (envelope.isFinished() || hasFailed()) {
            stop();
        }
    }

    private void followEntity() {
        ClientLevel level = Minecraft.getInstance().level;
        Entity e = level == null ? null : level.getEntity(followEntity);
        if (e == null || e.isRemoved()) {
            // The mob is gone (a dying mob is removed about a second after its death cue starts): a one-shot keeps
            // playing where it was and ends by itself; only a loop, which would never end, fades out.
            entityGone = true;
            motion.stopFollowing();
            if (loop) {
                envelope.beginFadeOut(10);
            }
            return;
        }
        this.x = e.getX();
        this.y = e.getY(0.5);
        this.z = e.getZ();
        motion.follow(this.x, this.y, this.z);
        entityYaw = e.getYRot();
        entityPitch = e.getXRot();
        entitySeen = true;
    }

    /** Moves the sound one tick along its route and updates its Doppler velocity; allocation-free. */
    private void updateMotion() {
        if (!motion.enabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) {
            return;
        }
        Vec3 listener = mc.gameRenderer.getMainCamera().getPosition();
        motion.tick(src, listener.x, listener.y, listener.z);
        applyMotionPosition();
    }

    private void applyMotionPosition() {
        if (motion.enabled()) {
            this.x = motion.x();
            this.y = motion.y();
            this.z = motion.z();
        }
    }

    /** Recomputes the falloff curve gain and the cone for the listener's position; allocation-free. */
    private void updateSpatial() {
        if (!curveFalloff && !directional) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) {
            return;
        }
        Vec3 listener = mc.gameRenderer.getMainCamera().getPosition();
        if (curveFalloff) {
            falloffGain = SpatialGain.falloffGain(falloff, x, y, z, listener.x, listener.y, listener.z, falloffDistance);
        }
        if (directional) {
            updateAxis(mc);
            coneGain = SpatialGain.coneGain(cone, axis[0], axis[1], axis[2], x, y, z, listener.x, listener.y, listener.z);
            coneMode = SpatialGain.coneMode(true, true, mono, ConeEffect.isAvailable());
            if (coneMode == SpatialGain.ConeMode.OPENAL) {
                pushCone();
            }
        }
    }

    /**
     * Aims the cone: an entity-following sound with followFacing along the entity's look; a block binding with
     * followFacing along the block's FACING / HORIZONTAL_FACING (re-read every second; a block with neither keeps the
     * yaw/pitch axis); anything else along the fixed yaw/pitch.
     */
    private void updateAxis(Minecraft mc) {
        if (cone.followFacing() && followEntity >= 0) {
            if (entitySeen) {
                Directivity.directionFor(entityYaw, entityPitch, axis);
            }
            return;
        }
        if (facingBlock && mc.level != null && facingTicks-- <= 0) {
            facingTicks = FACING_RECHECK_TICKS;
            BlockState state = mc.level.getBlockState(facingPos);
            Direction facing = null;
            if (state.hasProperty(BlockStateProperties.FACING)) {
                facing = state.getValue(BlockStateProperties.FACING);
            } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            }
            if (facing != null) {
                SpatialGain.facingAxis(facing, axis);
            } else {
                Directivity.directionFor(cone.yaw(), cone.pitch(), axis);
            }
        }
    }

    /** Queues the OpenAL cone when the axis moved (or on the first call that finds a channel). */
    private void pushCone() {
        if (coneSent && !SpatialGain.axisChanged(axis[0], axis[1], axis[2], sentAxis[0], sentAxis[1], sentAxis[2])) {
            return;
        }
        ChannelAccess.ChannelHandle handle = channelHandle();
        if (handle == null) {
            return; // not started yet: try again next tick
        }
        sentAxis[0] = axis[0];
        sentAxis[1] = axis[1];
        sentAxis[2] = axis[2];
        pendingAxisX = axis[0];
        pendingAxisY = axis[1];
        pendingAxisZ = axis[2];
        coneSent = true;
        handle.execute(coneTask);
    }

    private Directivity coneSpec() {
        return cone;
    }

    /** The engine's handle of this sound's channel, or null before it started (client thread). */
    ChannelAccess.ChannelHandle channelHandle() {
        SoundManager manager = Minecraft.getInstance().getSoundManager();
        return ((SoundEngineAccessor) ((SoundManagerAccessor) manager).acoustic_architect$getSoundEngine())
                .acoustic_architect$getInstanceToChannel().get(this);
    }

    private void updateOcclusion() {
        occlusionCurrent = OcclusionRay.approach(occlusionCurrent, occlusionTarget, OCCLUSION_STEP);
        boolean settled = occlusionCurrent == occlusionTarget && occlusionApplied != occlusionCurrent;
        if (settled || Math.abs(occlusionCurrent - occlusionApplied) >= OCCLUSION_APPLY_DELTA) {
            occlusionApplied = occlusionCurrent;
            occlusionPending = occlusionApplied;
            SoundManager manager = Minecraft.getInstance().getSoundManager();
            ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) ((SoundManagerAccessor) manager)
                    .acoustic_architect$getSoundEngine()).acoustic_architect$getInstanceToChannel().get(this);
            if (handle != null) {
                handle.execute(occlusionTask);
            }
        }
    }

    private void refreshVolume() {
        float v = envelope.gain() * layerFader.gain() * sourceGain * masterVolume
                * OcclusionRay.gainFactor(occlusionCurrent) * falloffGain
                * (coneMode == SpatialGain.ConeMode.SOFTWARE ? coneGain : 1f);
        this.volume = Mth.clamp(v, 0f, 1f);
    }

    // ---------------------------------------------------------------------------------------------- control

    /** Fades out over {@code ticks} and then stops. */
    public void beginStop(int ticks) {
        envelope.beginFadeOut(ticks);
        refreshVolume();
    }

    /** Stops immediately (the engine removes it on its next tick). */
    public void stopNow() {
        envelope.beginFadeOut(0);
        refreshVolume();
        stop();
    }

    /** Analog trigger update: sets the pitch and the requested volume of a playing sound (NaN keeps the current value). */
    public void update(float newPitch, float requestedVolume) {
        if (!Float.isNaN(newPitch)) {
            this.pitch = newPitch;
        }
        if (!Float.isNaN(requestedVolume)) {
            this.sourceGain = Math.min(1f, Math.max(0f, requestedVolume) / pcmGain);
        }
        refreshVolume();
    }

    /** LAYERED stem: starts audible ({@code on}) or silent, at once. */
    public void snapLayer(boolean on) {
        layerFader.snap(on);
        refreshVolume();
    }

    /** LAYERED stem: fades in or out over {@link LayerState#FADE_TICKS} (the stem keeps playing either way). */
    public void setLayerTarget(boolean on) {
        layerFader.setTarget(on);
    }

    /**
     * LAYERED stem: the rule wants it {@code on} or off. Without a tempo this fades at once; with one the fade waits for
     * the next beat or bar line after playhead {@code frame} ({@link LayerFader#request}).
     */
    public void requestLayer(boolean on, Tempo tempo, long frame, int sampleRate) {
        layerFader.request(on, tempo, frame, sampleRate);
    }

    /** LAYERED stem: starts a held fade once the playhead {@code frame} reaches its line; true when it started. */
    public boolean pollLayer(long frame) {
        return layerFader.poll(frame);
    }

    /** LAYERED stem: true while a fade waits for its beat or bar line. */
    public boolean hasPendingLayer() {
        return layerFader.hasPending();
    }

    /**
     * Frames of this stem the listener has heard so far (from its OpenAL source, see {@link PlayheadProbe}), 0 until
     * the first measurement, or -1 when the stream is not open yet or cannot be measured. Client thread.
     */
    public long playheadFrames(long nowNanos) {
        PcmAudioStream s = stream;
        if (s == null) {
            return -1L;
        }
        if (probe == null) {
            probe = new PlayheadProbe(this);
        }
        long heard = probe.heardFrames(nowNanos, s, s.getFormat().getFrameSize());
        return heard < 0L ? heard : heard + syncedFrames;
    }

    /** Sample rate of the open stream (frames per second of {@link #playheadFrames}), or 0 before it opens. */
    public int playheadRate() {
        PcmAudioStream s = stream;
        return s == null ? 0 : Math.round(s.getFormat().getSampleRate());
    }

    /** LAYERED stem: its current layer gain, 0 to 1 (read-only, for dev diagnostics and tests). */
    public float layerGain() {
        return layerFader.gain();
    }

    /** LAYERED stem: true while the stem is fading toward, or at, full level. */
    public boolean layerTargetOn() {
        return layerFader.targetOn();
    }

    /** Target occlusion amount in {@code [0, 1]} (set every 4 ticks by the mixer); smoothed over the next ticks. */
    public void setOcclusionTarget(float amount) {
        occlusionTarget = amount;
    }

    /**
     * Routes this sound to the reverb of {@code key} (a {@link ReverbRouting} key, set by the mixer). Does nothing
     * while the key is unchanged; otherwise queues one task on the sound thread. If the sound has no channel yet the
     * key is not recorded, so the next call tries again.
     */
    public void setReverb(int key) {
        if (key == reverbApplied) {
            return;
        }
        SoundManager manager = Minecraft.getInstance().getSoundManager();
        ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) ((SoundManagerAccessor) manager)
                .acoustic_architect$getSoundEngine()).acoustic_architect$getInstanceToChannel().get(this);
        if (handle != null) {
            reverbApplied = key;
            reverbPending = key;
            handle.execute(reverbTask);
        }
    }

    /**
     * Routes this sound to a zone tone filter and echo ({@link ZoneFxRouting} keys, set by the mixer). Queues a task
     * on the sound thread only for a key that changed; with no channel yet nothing is recorded, so the next call
     * tries again. Allocation-free.
     */
    public void setZoneFx(int toneKey, long echoKey) {
        if (toneKey == fx.toneQueued && echoKey == fx.echoQueued) {
            return;
        }
        SoundManager manager = Minecraft.getInstance().getSoundManager();
        ChannelAccess.ChannelHandle handle = ((SoundEngineAccessor) ((SoundManagerAccessor) manager)
                .acoustic_architect$getSoundEngine()).acoustic_architect$getInstanceToChannel().get(this);
        if (handle == null) {
            return;
        }
        if (toneKey != fx.toneQueued) {
            fx.toneQueued = toneKey;
            fx.tonePending = toneKey;
            handle.execute(occlusionTask);
        }
        if (echoKey != fx.echoQueued) {
            fx.echoQueued = echoKey;
            fx.echoPending = echoKey;
            handle.execute(echoTask);
        }
    }

    /** This sound's echo and tone-filter state (read-only: routed keys and the values OpenAL accepted). */
    public ZoneFxState zoneFx() {
        return fx;
    }

    /** The reverb routing key this sound was last given ({@link ReverbRouting#DRY} when dry). */
    public int reverbKey() {
        return reverbApplied;
    }

    // ---------------------------------------------------------------------------------------------- queries

    public CueSource source() {
        return src;
    }

    /**
     * Takes the source of the same zone after an edit that does not change what plays ({@link CueSource#playsLike}):
     * the new origin carries the new reverb, which the mixer routes next.
     */
    public void replaceSource(CueSource replacement) {
        if (src.playsLike(replacement)) {
            src = replacement;
        }
    }

    public int soundId() {
        return soundId;
    }

    public CueClip clip() {
        return clip;
    }

    public boolean isOcclusionEnabled() {
        return occlusionEnabled;
    }

    /** The cached propagation-path search of this sound (client thread; written by the mixer). */
    PathOcclusion.State pathState() {
        return pathState;
    }

    /** Sets what the debug HUD shows: {@link PathOcclusion#ROUTE_NONE}, {@link PathOcclusion#ROUTE_DIRECT} or the path length. */
    void setOcclusionRoute(int route) {
        occlusionRoute = route;
    }

    /** ROUTE_NONE when not occluded, ROUTE_DIRECT through the wall, else the path length in blocks. */
    public int occlusionRoute() {
        return occlusionRoute;
    }

    /** The occlusion amount the sound is ramping toward (the current amount lags it by the ramp). */
    public float occlusionTargetAmount() {
        return occlusionTarget;
    }

    public float occlusionAmount() {
        return occlusionCurrent;
    }

    /** The curve gain of a SMOOTH/FLAT falloff at the last tick's listener distance (1 for LINEAR and 2D sounds). */
    public float falloffGain() {
        return falloffGain;
    }

    /** The cone gain toward the listener at the last tick (1 without a cone), whichever way it is applied. */
    public float coneGain() {
        return coneGain;
    }

    /** How this sound's cone is applied right now. */
    public SpatialGain.ConeMode coneMode() {
        return coneMode;
    }

    /** The current cone axis (read-only copy semantics: the array is reused, do not modify). */
    public float[] coneAxis() {
        return axis;
    }

    /** Result text of the last OpenAL cone operation (dev diagnostics). */
    public static String coneStatus() {
        return ConeEffect.lastResult();
    }

    /** Wave J route and Doppler state of this sound (read-only use: debug HUD, dev checks). */
    public MotionDriver motion() {
        return motion;
    }

    public boolean isMono() {
        return mono;
    }

    /** True once the audio could not be opened. */
    public boolean hasFailed() {
        return failed || (staticEntry != null && staticEntry.failed());
    }

    /** The PCM stream once the worker has opened it, else null. */
    @Nullable
    public PcmAudioStream pcmStream() {
        return stream;
    }

    /** True when this plays as a static sound (no streaming channel, no {@link #pcmStream}). */
    public boolean isStatic() {
        return staticEntry != null;
    }

    /** True while a fade-out has been requested (or finished). */
    public boolean isFadingOut() {
        return envelope.isFadingOut();
    }

    /** Result text of the last EFX filter operation (dev diagnostics). */
    public static String occlusionFilterStatus() {
        return OcclusionFilter.lastResult();
    }

    /** Result text of the last EFX echo operation (dev diagnostics). */
    public static String echoStatus() {
        return EchoEffects.lastResult();
    }

    /** True when zone echo is known not to work on this audio device (no EFX or too few auxiliary sends). */
    public static boolean echoUnavailable() {
        return EchoEffects.isUnavailable();
    }

    /** Result text of the last EFX reverb operation (dev diagnostics). */
    public static String reverbStatus() {
        return ReverbEffects.lastResult();
    }

    private static final class EmptyStream implements AudioStream {
        static final EmptyStream INSTANCE = new EmptyStream();
        private static final AudioFormat FORMAT = new AudioFormat(8000f, 16, 1, true, false);

        @Override
        public AudioFormat getFormat() {
            return FORMAT;
        }

        @Nullable
        @Override
        public ByteBuffer read(int size) {
            return null;
        }

        @Override
        public void close() {
            // nothing to release
        }
    }
}
