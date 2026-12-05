package net.acousticarchitect.client.audio;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.AAConfig;
import net.acousticarchitect.AcousticArchitect;
import net.acousticarchitect.client.AudioFetcher;
import net.acousticarchitect.client.ClientZoneCache;
import net.acousticarchitect.client.CueSink;
import net.acousticarchitect.core.EntityTypeIds;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.spatial.BindingIndex;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.SpatialMode;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.SoundManager;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * The client audio mixer: turns zones the camera is in, binding triggers and entity proximity into sounds, using
 * {@link MixerPlanner} for every decision and Minecraft's own sound engine (through {@link AcousticSoundInstance})
 * for playback. Client thread only; ticked from {@link AcousticAudioClientEvents} once per client tick.
 *
 * <p>Cadence: zone presence every 2 ticks (camera position against {@code ClientZoneCache}), occlusion rays and
 * reverb routing every 4 ticks, entity proximity and LAYERED stem rules every 10, config refresh every 20, custom-audio
 * preload every 40.
 * Everything on those paths reuses its buffers; the only allocations are when a sound starts (the instance) and the
 * diagnostics snapshot.
 *
 * <p>Installed as the {@link CueSink} by {@link #install()}.
 */
public final class AcousticMixer implements CueSink, MixerPlanner.Listener {
    private static final AcousticMixer INSTANCE = new AcousticMixer();

    static final int PRESENCE_INTERVAL = 2;
    static final int OCCLUSION_INTERVAL = 4;
    static final int PROXIMITY_INTERVAL = 10;
    static final int CONFIG_INTERVAL = 20;
    static final int PRELOAD_INTERVAL = 40;
    private static final int KNOWN_CACHED_RESET_TICKS = 1200;
    private static final int SOURCE_CACHE_LIMIT = 1024;
    private static final int MUTE_FADE_TICKS = 4;
    /** Most streaming (non-static) sounds the mixer keeps; the rest of the ~8 streaming channels stays for vanilla music and records. */
    public static final int STREAM_CAP = 4;
    private static final int STREAM_PREEMPT_FADE_TICKS = 3;
    private static final int OCCLUSION_MAX_CELLS = 3;
    /** Blocks around the player scanned for entity-bound bindings (a binding's proximity radius is at most 64). */
    private static final double PROXIMITY_SCAN_SQ = 64.0 * 64.0;

    private final Mutes mutes = new Mutes();
    private final MixerPlanner planner = new MixerPlanner(this, mutes, System.nanoTime());
    private final ClientConditions conditions = new ClientConditions();
    private final RandomSource random = RandomSource.create();
    private final RandomSource preloadRandom = RandomSource.create();
    private final PreloadPlanner preloadPlanner = new PreloadPlanner();
    private final ObjectArrayList<AcousticZone> zoneScratch = new ObjectArrayList<>();
    private final ObjectArrayList<CueSource> insideScratch = new ObjectArrayList<>();
    private final ObjectArrayList<AcousticZone> reverbScratch = new ObjectArrayList<>();
    private final Object2ObjectOpenHashMap<UUID, CueSource> sourceCache = new Object2ObjectOpenHashMap<>();
    private final ObjectArrayList<AcousticSoundInstance> live = new ObjectArrayList<>();
    private final ObjectOpenHashSet<String> knownCached = new ObjectOpenHashSet<>();
    private final ObjectOpenHashSet<UUID> proximitySeen = new ObjectOpenHashSet<>();
    private final ObjectOpenHashSet<UUID> proximityActiveSet = new ObjectOpenHashSet<>();
    private final ObjectArrayList<UUID> proximityActive = new ObjectArrayList<>();
    private final LevelSolids solids = new LevelSolids();
    /** Made on the first path search; about 1 MB, so sounds that are never occluded do not pay for it. */
    @Nullable
    private SoundPathFinder pathFinder;
    /** Where the next occlusion cycle starts looking for sounds that need a path search (round-robin). */
    private int searchCursor;
    private final ObjectOpenHashSet<String> warnedMissing = new ObjectOpenHashSet<>();
    private final LayerState layers = new LayerState();
    private final AudioResolver.Located[] stemAudio = new AudioResolver.Located[SoundCueProfile.MAX_LAYERS];
    private final AcousticSoundInstance[] stems = new AcousticSoundInstance[SoundCueProfile.MAX_LAYERS];

    private long tick;
    @Nullable
    private ClientLevel lastLevel;
    private boolean forcePresence;
    /** True while some LAYERED stem holds a fade for its beat or bar line (polled every tick). */
    private boolean layersPending;
    /** Reverb of the highest-priority reverb zone around the camera ({@link ReverbRouting} key). */
    private int listenerReverb = ReverbRouting.DRY;
    /** Echo and tone filter of the first zone around the camera with one ({@link ZoneFxRouting} keys). */
    private long listenerEcho = ZoneFxRouting.NO_ECHO;
    private int listenerTone = ZoneFxRouting.NO_TONE;
    private int nextPreviewId = -1;
    @Nullable
    private List<? extends String> lastCreators;
    @Nullable
    private List<? extends String> lastZones;
    private MixerPlanner.StartResult lastFailure = MixerPlanner.StartResult.FAILED;

    private AcousticMixer() {
        planner.setGroups(ClientZoneCache.get().groups()); // disabled groups fade out at the next presence update
    }

    public static AcousticMixer get() {
        return INSTANCE;
    }

    /** Makes this mixer the {@link CueSink} that network handlers call. Safe to call more than once. */
    public static void install() {
        CueSink.install(INSTANCE);
    }

    /** The planner (read-only use: diagnostics and the smoke test). */
    public MixerPlanner planner() {
        return planner;
    }

    // ---------------------------------------------------------------------------------------------- tick

    /** One client tick (END phase). */
    public void tick(Minecraft mc) {
        if (mc.isPaused()) {
            return;
        }
        tick++;
        StaticPcmCache.get().tick(tick);
        if (tick % CONFIG_INTERVAL == 1) {
            refreshConfig();
        }
        reapEnded(mc);
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            if (lastLevel != null) {
                lastLevel = null;
                stopEverything();
                StaticPcmCache.get().clearSoon();
                planner.resetSession(); // logout: ONCE_PER_PLAYER_SESSION cues may play again
            }
            return;
        }
        if (level != lastLevel) {
            if (lastLevel != null) {
                stopEverything(); // dimension change
            }
            lastLevel = level;
        }
        if (forcePresence || tick % PRESENCE_INTERVAL == 0) {
            forcePresence = false;
            presence(mc, level, player);
        }
        planner.tick(tick); // SEQUENCE clips and SCATTER voices that came due
        if (layersPending) {
            pollQuantizedLayers();
        }
        if (tick % OCCLUSION_INTERVAL == 0 && !live.isEmpty()) {
            occlusion(mc, level);
            routeReverb();
        }
        if (player.hurtTime > 0) {
            layers.noteHurt(tick);
        }
        if (tick % LayerState.INTERVAL_TICKS == 0 && !live.isEmpty()) {
            updateLayers(level, player);
        }
        if (tick % PROXIMITY_INTERVAL == 0 && (ClientZoneCache.get().bindings().hasEntityBindings()
                || !proximityActive.isEmpty())) {
            proximity(level, player);
        }
        if (tick % PRELOAD_INTERVAL == 0) {
            preload(mc);
        }
    }

    private void presence(Minecraft mc, ClientLevel level, LocalPlayer player) {
        Camera camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) {
            return;
        }
        Vec3 pos = camera.getPosition();
        ClientZoneCache.get().zones().collectAt(pos.x, pos.y, pos.z, zoneScratch);
        listenerReverb = ReverbRouting.best(zoneScratch);
        listenerEcho = ZoneFxRouting.bestEcho(zoneScratch);
        listenerTone = ZoneFxRouting.bestTone(zoneScratch);
        insideScratch.clear();
        for (int i = 0; i < zoneScratch.size(); i++) {
            insideScratch.add(sourceFor(zoneScratch.get(i)));
        }
        conditions.refresh(level, player);
        planner.update(tick, insideScratch, conditions);
    }

    private CueSource sourceFor(AcousticZone zone) {
        CueSource s = sourceCache.get(zone.id());
        if (s == null || s.origin() != zone) {
            if (sourceCache.size() >= SOURCE_CACHE_LIMIT) {
                sourceCache.clear();
            }
            s = CueSource.of(zone);
            sourceCache.put(zone.id(), s);
        }
        return s;
    }

    private CueSource sourceFor(AcousticBinding binding) {
        CueSource s = sourceCache.get(binding.id());
        if (s == null || s.origin() != binding) {
            if (sourceCache.size() >= SOURCE_CACHE_LIMIT) {
                sourceCache.clear();
            }
            s = CueSource.of(binding);
            sourceCache.put(binding.id(), s);
        }
        return s;
    }

    private void refreshConfig() {
        try {
            AcousticSoundInstance.setMasterVolume(AAConfig.CLIENT.masterVolume.get().floatValue());
            List<? extends String> creators = AAConfig.CLIENT.mutedCreators.get();
            List<? extends String> zones = AAConfig.CLIENT.mutedZones.get();
            if (creators != lastCreators || zones != lastZones) {
                lastCreators = creators;
                lastZones = zones;
                mutes.load(creators, zones);
                stopMuted();
            }
        } catch (IllegalStateException e) {
            // config not loaded yet: keep the defaults, try again in 20 ticks
        }
        if (tick % KNOWN_CACHED_RESET_TICKS == 1) {
            knownCached.clear();
            preloadPlanner.reset();
        }
    }

    /** Fades out playing sounds whose creator or zone is on the blocklist and re-evaluates presence at once. */
    private void stopMuted() {
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (mutes.isMuted(inst.source()) && !inst.isFadingOut()) {
                inst.beginStop(MUTE_FADE_TICKS);
            }
        }
        forcePresence = true;
    }

    // ---------------------------------------------------------------------------------------------- planner callbacks

    @Override
    public MixerPlanner.StartResult start(MixerPlanner.Playback p) {
        if (p.src().cue().mode() == PlaybackMode.LAYERED) {
            return startLayered(p);
        }
        AcousticSoundInstance inst = begin(p.src(), p.clipIndex(), p.soundId(), p.loop(), p.fadeInTicks(),
                p.pitchOverride(), p.volumeOverride(), p.x(), p.y(), p.z(), p.entityId(), p.trigger(), true,
                p.scatter(), p.loop() && !p.scatter());
        return inst == null ? lastFailure : MixerPlanner.StartResult.STARTED;
    }

    /** An edit changed only the zone's reverb, label or owner name: keep the sound and re-route its reverb now. */
    @Override
    public void sourceReplaced(int soundId, CueSource src) {
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (inst.soundId() == soundId && !inst.isStopped()) { // every stem of a LAYERED playback
                inst.replaceSource(src);
                routeReverb(inst);
            }
        }
    }

    @Override
    public void stop(int soundId, int fadeOutTicks) {
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (inst.soundId() == soundId) { // every stem of a LAYERED playback shares the id: all fade together
                if (fadeOutTicks <= 0) {
                    inst.stopNow();
                } else {
                    inst.beginStop(fadeOutTicks);
                }
            }
        }
    }

    /**
     * Creates and starts one sound. Returns null (with {@link #lastFailure} set) when the audio is still downloading,
     * unknown, or the sound engine refused it.
     */
    @Nullable
    private AcousticSoundInstance begin(CueSource src, int clipIndex, int soundId, boolean loop, int fadeInTicks,
                                        float pitchOverride, float volumeOverride, double bx, double by, double bz,
                                        int entityId, @Nullable BindingTrigger trigger, boolean allowStatic,
                                        boolean scatter, boolean syncable) {
        Minecraft mc = Minecraft.getInstance();
        SoundCueProfile cue = src.cue();
        CueClip clip = cue.clips().get(Math.min(Math.max(clipIndex, 0), cue.clips().size() - 1));
        AudioResolver.Located located = locate(mc, src, clip);
        if (located == null) {
            return null;
        }
        boolean analogVolume = !Float.isNaN(volumeOverride);
        float requested = analogVolume ? volumeOverride
                : Jitter.volume(cue.volume(), cue.volumeVariance(), random.nextFloat());
        float maxVolume = analogVolume ? cue.volume() : requested;
        float pitch = Float.isNaN(pitchOverride)
                ? Jitter.pitch(cue.basePitch(), cue.pitchVariance(), random.nextFloat()) : pitchOverride;
        double x = 0;
        double y = 0;
        double z = 0;
        if (scatter || src.spatialMode() == SpatialMode.POSITIONAL_3D) {
            x = src.binding() || scatter ? bx : src.centerX();
            y = src.binding() || scatter ? by : src.centerY();
            z = src.binding() || scatter ? bz : src.centerZ();
        }
        SoundSource category = SoundCategories.forCue(src.channel(), trigger, src.id());
        AcousticSoundInstance inst = new AcousticSoundInstance(src, soundId, clip, located, category, x, y, z,
                entityId, loop, requested, maxVolume, pitch, fadeInTicks, allowStatic, scatter);
        if (!inst.isStatic() && !reserveStreams(src.priority(), 1)) {
            lastFailure = MixerPlanner.StartResult.PENDING; // every streaming slot is taken; ask again shortly
            return null;
        }
        if (syncable) {
            syncIfShared(mc, src, inst);
        }
        SoundManager sounds = mc.getSoundManager();
        sounds.play(inst);
        if (!sounds.isActive(inst)) {
            inst.stopNow();
            lastFailure = MixerPlanner.StartResult.FAILED;
            return null;
        }
        live.add(inst);
        routeReverb(inst);
        return inst;
    }

    /**
     * Synced playback: a looping zone cue with {@code syncedStart} joins the zone's shared timeline (see
     * {@link AcousticSoundInstance#syncTo}). Bindings, stings, scatter voices and previews always start at the top.
     */
    private static void syncIfShared(Minecraft mc, CueSource src, AcousticSoundInstance inst) {
        if (src.origin() instanceof AcousticZone zone && zone.syncedStart() && mc.level != null) {
            inst.syncTo(mc.level.getGameTime(), zone.syncAnchorTick(), mc.getFrameTime());
        }
    }

    /** Finds the audio of one clip; null (with {@link #lastFailure} set) while it downloads or when it is missing. */
    @Nullable
    private AudioResolver.Located locate(Minecraft mc, CueSource src, CueClip clip) {
        AudioResolver.Located located;
        try {
            located = AudioResolver.locate(clip.source(), mc.getSoundManager(), random);
        } catch (IllegalStateException e) {
            lastFailure = MixerPlanner.StartResult.FAILED; // the audio fetcher is not installed yet
            return null;
        }
        if (located.status() == AudioResolver.Status.PENDING) {
            lastFailure = MixerPlanner.StartResult.PENDING;
            return null;
        }
        if (located.status() == AudioResolver.Status.MISSING) {
            if (warnedMissing.add(clip.source().toString())) {
                AcousticArchitect.LOG.warn("No playable audio for {} in '{}'", clip.source(), src.label());
            }
            lastFailure = MixerPlanner.StartResult.FAILED;
            return null;
        }
        return located;
    }

    /**
     * Starts every stem of a LAYERED playback in the same tick, all sharing the playback's sound id (so {@link #stop}
     * fades them together and the planner hears of the end once, when the last stem is gone), with one volume and one
     * pitch so they stay in step. Stems loop their own clip range: equal ranges stay aligned across loops, stems of
     * different lengths each loop on their own. A stem whose audio is missing is left out; while any stem is still
     * downloading nothing starts (PENDING), so the stems never start apart. Each stem starts at its layer rule's gain
     * and is retargeted by {@link #updateLayers} every {@link LayerState#INTERVAL_TICKS} ticks.
     */
    private MixerPlanner.StartResult startLayered(MixerPlanner.Playback p) {
        Minecraft mc = Minecraft.getInstance();
        CueSource src = p.src();
        SoundCueProfile cue = src.cue();
        int n = Math.min(cue.clips().size(), SoundCueProfile.MAX_LAYERS);
        int playable = 0;
        for (int i = 0; i < n; i++) {
            AudioResolver.Located located = locate(mc, src, cue.clips().get(i));
            if (located == null && lastFailure == MixerPlanner.StartResult.PENDING) {
                clearStems();
                return MixerPlanner.StartResult.PENDING;
            }
            stemAudio[i] = located;
            if (located != null) {
                playable++;
            }
        }
        if (playable == 0) {
            clearStems();
            return MixerPlanner.StartResult.FAILED;
        }
        boolean analogVolume = !Float.isNaN(p.volumeOverride());
        float requested = analogVolume ? p.volumeOverride()
                : Jitter.volume(cue.volume(), cue.volumeVariance(), random.nextFloat());
        float maxVolume = analogVolume ? cue.volume() : requested;
        float pitch = Float.isNaN(p.pitchOverride())
                ? Jitter.pitch(cue.basePitch(), cue.pitchVariance(), random.nextFloat()) : p.pitchOverride();
        double x = 0;
        double y = 0;
        double z = 0;
        if (src.spatialMode() == SpatialMode.POSITIONAL_3D) {
            x = src.binding() ? p.x() : src.centerX();
            y = src.binding() ? p.y() : src.centerY();
            z = src.binding() ? p.z() : src.centerZ();
        }
        SoundSource category = SoundCategories.forCue(src.channel(), p.trigger(), src.id());
        int streaming = 0;
        for (int i = 0; i < n; i++) {
            if (stemAudio[i] != null) {
                AcousticSoundInstance inst = new AcousticSoundInstance(src, p.soundId(), cue.clips().get(i),
                        stemAudio[i], category, x, y, z, p.entityId(), p.loop(), requested, maxVolume, pitch,
                        p.fadeInTicks(), true);
                stems[i] = inst;
                if (p.loop()) {
                    syncIfShared(mc, src, inst); // every stem seeks the same timeline, so they stay in step
                }
                if (!inst.isStatic()) {
                    streaming++;
                }
            }
        }
        if (streaming > 0 && !reserveStreams(src.priority(), streaming)) {
            clearStems();
            return MixerPlanner.StartResult.PENDING; // not enough streaming slots yet; ask again shortly
        }
        LocalPlayer player = mc.player;
        if (mc.level != null && player != null) {
            refreshLayerWorld(mc.level, player);
        }
        SoundManager sounds = mc.getSoundManager();
        int started = 0;
        for (int i = 0; i < n; i++) {
            AcousticSoundInstance inst = stems[i];
            if (inst == null) {
                continue;
            }
            inst.snapLayer(layers.isActive(inst.clip().layer()));
            sounds.play(inst);
            if (sounds.isActive(inst)) {
                live.add(inst);
                routeReverb(inst);
                started++;
            } else {
                inst.stopNow();
            }
        }
        clearStems();
        if (started == 0) {
            lastFailure = MixerPlanner.StartResult.FAILED;
            return MixerPlanner.StartResult.FAILED;
        }
        return MixerPlanner.StartResult.STARTED;
    }

    private void clearStems() {
        for (int i = 0; i < SoundCueProfile.MAX_LAYERS; i++) {
            stemAudio[i] = null;
            stems[i] = null;
        }
    }

    /** True for a stem of a LAYERED zone or binding playback (previews play one clip at full layer gain). */
    private static boolean isStem(AcousticSoundInstance inst) {
        return inst.soundId() > 0 && inst.source().cue().mode() == PlaybackMode.LAYERED;
    }

    /** True while some live sound still carries {@code soundId} (another stem of the same LAYERED playback). */
    private boolean hasSound(int soundId) {
        for (int i = 0; i < live.size(); i++) {
            if (live.get(i).soundId() == soundId) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when {@code needed} streaming sounds of priority {@code priority} may start: at most {@link #STREAM_CAP}
     * streaming sounds would then be live (fading-out ones do not count). Otherwise, if enough lower-ranked streaming
     * sounds exist, the lowest-priority ones are faded out to make room for the retry (all stems of a LAYERED victim
     * at once), and false is returned.
     */
    private boolean reserveStreams(int priority, int needed) {
        int streaming = 0;
        int lower = 0;
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (isStreaming(inst)) {
                streaming++;
                if (inst.source().priority() < priority) {
                    lower++;
                }
            }
        }
        int excess = streaming + needed - STREAM_CAP;
        if (excess <= 0) {
            return true;
        }
        if (excess > lower) {
            return false;
        }
        while (excess > 0) {
            AcousticSoundInstance victim = null;
            for (int i = 0; i < live.size(); i++) {
                AcousticSoundInstance inst = live.get(i);
                if (isStreaming(inst) && inst.source().priority() < priority
                        && (victim == null || inst.source().priority() < victim.source().priority())) {
                    victim = inst;
                }
            }
            if (victim == null) {
                break;
            }
            int id = victim.soundId();
            for (int i = 0; i < live.size(); i++) {
                AcousticSoundInstance inst = live.get(i);
                if (inst == victim || (id > 0 && inst.soundId() == id && isStreaming(inst))) {
                    inst.beginStop(STREAM_PREEMPT_FADE_TICKS);
                    excess--;
                }
            }
        }
        return false;
    }

    private static boolean isStreaming(AcousticSoundInstance inst) {
        return !inst.isStatic() && !inst.isFadingOut() && !inst.isStopped();
    }

    // ---------------------------------------------------------------------------------------------- layers

    /** LAYERED world state: time, weather and water at the player (cheap; combat is set by {@link #updateLayers}). */
    private void refreshLayerWorld(ClientLevel level, LocalPlayer player) {
        layers.setWorld(level.getDayTime(), level.isRaining() || level.isThundering(),
                player.isUnderWater());
    }

    /**
     * Every {@link LayerState#INTERVAL_TICKS} ticks while a LAYERED stem plays: refreshes the layer state and fades
     * each stem toward its rule. The entity scan for combat runs only when a live stem has a combat rule.
     */
    private void updateLayers(ClientLevel level, LocalPlayer player) {
        boolean any = false;
        boolean combatRule = false;
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (isStem(inst)) {
                any = true;
                combatRule |= LayerState.needsCombat(inst.clip().layer());
            }
        }
        if (!any) {
            return;
        }
        refreshLayerWorld(level, player);
        layers.setCombat(tick, combatRule && hostileAttacking(level, player));
        long now = System.nanoTime();
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (!isStem(inst)) {
                continue;
            }
            boolean on = layers.isActive(inst.clip().layer());
            Tempo tempo = inst.source().cue().tempo();
            if (tempo.isOff()) {
                inst.setLayerTarget(on);
                continue;
            }
            // A tempo grid: the change waits for the next beat/bar of the playing stems (read from one reference stem
            // so all stems of the playback pick the same line). Until the playhead is measured, ask again next time.
            AcousticSoundInstance ref = referenceStem(inst.soundId());
            long frame = ref == null ? -1L : ref.playheadFrames(now);
            if (frame == 0L) {
                continue;
            }
            if (frame < 0L) {
                inst.setLayerTarget(on); // the playhead cannot be measured here: no grid, change at once
                continue;
            }
            inst.requestLayer(on, tempo, frame, ref.playheadRate());
            layersPending |= inst.hasPendingLayer();
        }
    }

    /** The first live stem of a LAYERED playback: the shared playhead of all its stems. */
    @Nullable
    private AcousticSoundInstance referenceStem(int soundId) {
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (inst.soundId() == soundId && !inst.isStopped() && inst.pcmStream() != null) {
                return inst;
            }
        }
        return null;
    }

    /** Every tick while a stem holds a tempo-quantized fade: starts it when the playhead reaches its line. */
    private void pollQuantizedLayers() {
        long now = System.nanoTime();
        boolean any = false;
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (!inst.hasPendingLayer()) {
                continue;
            }
            AcousticSoundInstance ref = referenceStem(inst.soundId());
            long frame = ref == null ? -1L : ref.playheadFrames(now);
            if (frame < 0L) {
                inst.pollLayer(Long.MAX_VALUE); // the playhead is gone (stream closed or unmeasurable): do not hold on
            } else {
                inst.pollLayer(frame);
            }
            any |= inst.hasPendingLayer();
        }
        layersPending = any;
    }

    /**
     * True if a hostile mob within {@link LayerState#COMBAT_RADIUS} is after the player. Mob targets are server-side,
     * so this uses what the client sees: the mob's synced aggressive flag (set by melee and ranged attack goals), a
     * swelling creeper, or a target that happens to be known (singleplayer-only mobs that sync it).
     */
    private static boolean hostileAttacking(ClientLevel level, LocalPlayer player) {
        double r2 = LayerState.COMBAT_RADIUS * LayerState.COMBAT_RADIUS;
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof Enemy) || !(entity instanceof Mob mob) || !mob.isAlive()
                    || mob.distanceToSqr(player) > r2) {
                continue;
            }
            if (mob.isAggressive() || mob.getTarget() == player
                    || (mob instanceof Creeper creeper && creeper.getSwellDir() > 0)) {
                return true;
            }
        }
        return false;
    }

    /** Reports sounds that ended to the planner and drops them. */
    private void reapEnded(Minecraft mc) {
        if (live.isEmpty()) {
            return;
        }
        SoundManager sounds = mc.getSoundManager();
        for (int i = live.size() - 1; i >= 0; i--) {
            AcousticSoundInstance inst = live.get(i);
            if (inst.hasFailed() && !inst.isStopped()) {
                inst.stopNow();
            }
            if (inst.isStopped() || !sounds.isActive(inst)) {
                live.remove(i);
                if (inst.soundId() > 0 && !hasSound(inst.soundId())) { // the last stem of a LAYERED playback
                    planner.soundFinished(inst.soundId(), tick);
                }
            }
        }
    }

    private void stopEverything() {
        planner.stopAll(tick);
        for (int i = 0; i < live.size(); i++) {
            live.get(i).stopNow();
        }
        live.clear();
        proximityActive.clear();
        proximityActiveSet.clear();
        proximitySeen.clear();
        insideScratch.clear();
        zoneScratch.clear();
        forcePresence = false;
        listenerReverb = ReverbRouting.DRY;
        listenerEcho = ZoneFxRouting.NO_ECHO;
        listenerTone = ZoneFxRouting.NO_TONE;
    }

    // ---------------------------------------------------------------------------------------------- bindings

    @Override
    public void fire(AcousticBinding binding, BindingTrigger trigger, double x, double y, double z, int entityId,
                     int analogPower) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            return;
        }
        CueSource src = sourceFor(binding);
        conditions.refresh(level, player);
        if (!src.conditions().test(conditions)) {
            return;
        }
        float pitch = Float.NaN;
        float volume = Float.NaN;
        if (trigger == BindingTrigger.REDSTONE_ANALOG) {
            if (analogPower <= 0) {
                planner.stop(src.id());
                return;
            }
            AnalogMapping mapping = src.cue().analogMapping();
            if (mapping == AnalogMapping.PITCH) {
                pitch = AnalogMap.pitch(analogPower);
            } else if (mapping == AnalogMapping.VOLUME) {
                volume = AnalogMap.volume(analogPower, src.cue().volume());
            }
            if (mapping != AnalogMapping.NONE && planner.hasEvent(src.id())) {
                for (int i = 0; i < live.size(); i++) {
                    AcousticSoundInstance inst = live.get(i);
                    if (inst.source().id().equals(src.id()) && !inst.isFadingOut()) {
                        inst.update(pitch, volume);
                    }
                }
                return;
            }
        }
        planner.fire(tick, src, trigger, x, y, z, entityId, pitch, volume);
    }

    @Override
    public void stop(UUID bindingId) {
        planner.stop(bindingId);
    }

    /** Client-side ENTITY_PROXIMITY: fire once when a bound entity comes within the radius, fade out when it leaves. */
    private void proximity(ClientLevel level, LocalPlayer player) {
        BindingIndex bindings = ClientZoneCache.get().bindings();
        proximitySeen.clear();
        if (bindings.hasEntityBindings()) {
            ObjectArrayList<AcousticBinding> rules = bindings.entityRules();
            double px = player.getX();
            double py = player.getY();
            double pz = player.getZ();
            for (Entity entity : level.entitiesForRendering()) {
                if (entity == player) {
                    continue;
                }
                double dx = entity.getX() - px;
                double dy = entity.getY() - py;
                double dz = entity.getZ() - pz;
                double d2 = dx * dx + dy * dy + dz * dz;
                if (d2 > PROXIMITY_SCAN_SQ) {
                    continue;
                }
                AcousticBinding[] direct = bindings.forEntity(entity.getUUID());
                if (direct != null) {
                    for (int i = 0; i < direct.length; i++) {
                        checkProximity(direct[i], entity, d2);
                    }
                }
                for (int i = 0; i < rules.size(); i++) {
                    AcousticBinding rule = rules.get(i);
                    if (rule.target() instanceof BindingTarget.EntityRule r && ruleMatches(r, entity)) {
                        checkProximity(rule, entity, d2);
                    }
                }
            }
        }
        for (int i = proximityActive.size() - 1; i >= 0; i--) {
            UUID id = proximityActive.get(i);
            if (!proximitySeen.contains(id)) {
                planner.stop(id);
                proximityActiveSet.remove(id);
                proximityActive.remove(i);
            }
        }
    }

    private void checkProximity(AcousticBinding binding, Entity entity, double distanceSq) {
        if (!binding.hasTrigger(BindingTrigger.ENTITY_PROXIMITY)
                || distanceSq > (double) binding.proximityRadius() * binding.proximityRadius()) {
            return;
        }
        proximitySeen.add(binding.id());
        if (proximityActiveSet.add(binding.id())) {
            proximityActive.add(binding.id());
            // ENTITY_PROXIMITY fires on this client only, so its chance is rolled here, once per approach
            if (!binding.cue().isChancy() || binding.cue().passesChance(random.nextFloat())) {
                fire(binding, BindingTrigger.ENTITY_PROXIMITY, entity.getX(), entity.getY(0.5), entity.getZ(),
                        entity.getId(), -1);
            }
        }
    }

    private static boolean ruleMatches(BindingTarget.EntityRule rule, Entity entity) {
        if (rule.entityType() != null && !rule.entityType().equals(EntityTypeIds.of(entity.getType()))) {
            return false;
        }
        return rule.customName() == null
                || (entity.hasCustomName() && rule.customName().equals(entity.getCustomName().getString()));
    }

    // ---------------------------------------------------------------------------------------------- occlusion

    private void occlusion(Minecraft mc, ClientLevel level) {
        Camera camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) {
            return;
        }
        Vec3 c = camera.getPosition();
        solids.level = level;
        boolean corners = AAConfig.CLIENT.soundAroundCorners.get();
        int searches = PathOcclusion.MAX_SEARCHES_PER_CYCLE;
        int n = live.size();
        int first = n == 0 ? 0 : searchCursor % n;
        int resume = -1;
        int lx = Mth.floor(c.x);
        int ly = Mth.floor(c.y);
        int lz = Mth.floor(c.z);
        long listenerKey = BlockPos.asLong(lx, ly, lz);
        for (int k = 0; k < n; k++) {
            int i = first + k;
            i = i >= n ? i - n : i;
            AcousticSoundInstance inst = live.get(i);
            if (!inst.isOcclusionEnabled()) {
                continue;
            }
            int cells = OcclusionRay.count(solids, c.x, c.y, c.z, inst.getX(), inst.getY(), inst.getZ(),
                    OCCLUSION_MAX_CELLS);
            float ray = OcclusionRay.amountFor(cells);
            PathOcclusion.State path = inst.pathState();
            if (cells == 0 || !corners) {
                path.clear();
                inst.setOcclusionRoute(cells == 0 ? PathOcclusion.ROUTE_NONE : PathOcclusion.ROUTE_DIRECT);
                inst.setOcclusionTarget(ray);
                continue;
            }
            path.tick();
            int sx = Mth.floor(inst.getX());
            int sy = Mth.floor(inst.getY());
            int sz = Mth.floor(inst.getZ());
            long sourceKey = BlockPos.asLong(sx, sy, sz);
            double dx = inst.getX() - c.x;
            double dy = inst.getY() - c.y;
            double dz = inst.getZ() - c.z;
            double straight = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (!path.fresh(listenerKey, sourceKey, cells)) {
                if (searches > 0) {
                    searches--;
                    if (pathFinder == null) {
                        pathFinder = new SoundPathFinder();
                    }
                    boolean found = pathFinder.find(solids, lx, ly, lz, sx, sy, sz, straight);
                    path.store(listenerKey, sourceKey, cells, found, pathFinder.length(), pathFinder.turns());
                } else if (resume < 0) {
                    resume = i; // out of budget: this sound goes first next cycle
                }
            }
            if (path.matches(listenerKey, sourceKey) && path.found()) {
                inst.setOcclusionTarget(PathOcclusion.target(ray, true, path.length(), path.turns(), straight));
                inst.setOcclusionRoute(path.length());
            } else {
                inst.setOcclusionTarget(ray);
                inst.setOcclusionRoute(PathOcclusion.ROUTE_DIRECT);
            }
        }
        searchCursor = Math.max(resume, 0);
        solids.level = null;
    }

    // ---------------------------------------------------------------------------------------------- reverb

    /** Every 4 ticks: re-routes live sounds whose reverb changed (listener or emitter moved between zones). */
    private void routeReverb() {
        for (int i = 0; i < live.size(); i++) {
            routeReverb(live.get(i));
        }
    }

    /**
     * Picks the sound's reverb, echo and tone filter, each on its own: its own zone's, else the first zone it is
     * emitted from that has one (3D sounds), else the first zone the listener is in that has one. Allocation-free;
     * the instance only talks to the sound thread when a choice changes.
     */
    private void routeReverb(AcousticSoundInstance inst) {
        CueSource src = inst.source();
        AcousticZone ownZone = !src.binding() && src.origin() instanceof AcousticZone zone ? zone : null;
        int own = ownZone != null ? ReverbRouting.ofZone(ownZone) : ReverbRouting.DRY;
        long ownEcho = ownZone != null ? ZoneFxRouting.echoOf(ownZone) : ZoneFxRouting.NO_ECHO;
        int ownTone = ownZone != null ? ZoneFxRouting.toneOf(ownZone) : ZoneFxRouting.NO_TONE;
        int emitter = ReverbRouting.DRY;
        long emitterEcho = ZoneFxRouting.NO_ECHO;
        int emitterTone = ZoneFxRouting.NO_TONE;
        if (!inst.isRelative() && (own == ReverbRouting.DRY || ownEcho == ZoneFxRouting.NO_ECHO
                || ownTone == ZoneFxRouting.NO_TONE)) {
            ClientZoneCache.get().zones().collectAt(inst.getX(), inst.getY(), inst.getZ(), reverbScratch);
            emitter = ReverbRouting.best(reverbScratch);
            emitterEcho = ZoneFxRouting.bestEcho(reverbScratch);
            emitterTone = ZoneFxRouting.bestTone(reverbScratch);
            reverbScratch.clear();
        }
        inst.setReverb(ReverbRouting.choose(own, emitter, listenerReverb));
        inst.setZoneFx(ZoneFxRouting.chooseTone(ownTone, emitterTone, listenerTone),
                ZoneFxRouting.chooseEcho(ownEcho, emitterEcho, listenerEcho));
    }

    /** A shut door, trapdoor or fence gate: not a full cube, but sound does not get through it. */
    private static boolean isClosedPanel(BlockState state) {
        Block block = state.getBlock();
        return (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock)
                && !state.getValue(BlockStateProperties.OPEN);
    }

    private static final class LevelSolids implements OcclusionRay.Solids {
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        @Nullable
        ClientLevel level;

        @Override
        public boolean blocksSound(int x, int y, int z) {
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            return state.isSolidRender(level, pos) || isClosedPanel(state);
        }
    }

    // ---------------------------------------------------------------------------------------------- preload

    /**
     * Spec 4.3: ask for custom audio of zones near the player so it is on disk before it is needed, and decode the
     * vanilla clips of nearby zones and block bindings that would play as static sounds, so their first play does not
     * stream. The vanilla part is skipped (one comparison) while nothing changed; see {@link PreloadPlanner}.
     */
    private void preload(Minecraft mc) {
        Camera camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) {
            return;
        }
        Vec3 c = camera.getPosition();
        AudioFetcher fetcher;
        try {
            fetcher = AudioFetcher.get();
        } catch (IllegalStateException e) {
            return;
        }
        int radius = AAConfig.CLIENT.syncPreloadRadius.get();
        ClientZoneCache.get().zones().collectNear(c.x, c.y, c.z, radius, zoneScratch);
        for (int i = 0; i < zoneScratch.size(); i++) {
            List<CueClip> clips = zoneScratch.get(i).cue().clips();
            for (int j = 0; j < clips.size(); j++) {
                if (clips.get(j).source() instanceof AudioSourceRef.Custom custom && !knownCached.contains(custom.sha256())) {
                    if (fetcher.cached(custom.sha256()).isPresent()) {
                        knownCached.add(custom.sha256());
                    } else {
                        fetcher.request(custom.sha256());
                    }
                }
            }
        }
        long cell = ChunkPos.asLong(Mth.floor(c.x) >> 4, Mth.floor(c.z) >> 4);
        long revision = ClientZoneCache.get().revision();
        if (preloadPlanner.needsScan(revision, cell)) {
            preloadPlanner.beginPass(revision, cell);
            for (int i = 0; i < zoneScratch.size(); i++) {
                AcousticZone zone = zoneScratch.get(i);
                preloadVanilla(mc, zone.cue(), zone.spatialMode());
            }
            double r2 = (double) radius * radius;
            for (AcousticBinding b : ClientZoneCache.get().bindings().values()) {
                if (b.target() instanceof BindingTarget.Block block) {
                    double dx = block.x() + 0.5 - c.x;
                    double dy = block.y() + 0.5 - c.y;
                    double dz = block.z() + 0.5 - c.z;
                    if (dx * dx + dy * dy + dz * dz <= r2) {
                        preloadVanilla(mc, b.cue(), b.spatialMode());
                    }
                }
            }
        }
        zoneScratch.clear();
    }

    /** Decodes the vanilla clips of one cue that play as static sounds, within the pass's budget. */
    private void preloadVanilla(Minecraft mc, SoundCueProfile cue, SpatialMode spatial) {
        if (cue.mode().loops()) {
            return; // loops stream
        }
        boolean mono = spatial == SpatialMode.POSITIONAL_3D;
        float gain = StaticPcmPolicy.quantizeGain(VolumeSplit.pcmGain(cue.volume()));
        List<CueClip> clips = cue.clips();
        for (int i = 0; i < clips.size(); i++) {
            CueClip clip = clips.get(i);
            if (!(clip.source() instanceof AudioSourceRef.Vanilla)) {
                continue;
            }
            long id = PreloadPlanner.id(clip.hashCode(), mono, gain);
            if (!preloadPlanner.wantsAttempt(id)) {
                continue;
            }
            AudioResolver.Located located = AudioResolver.locate(clip.source(), mc.getSoundManager(), preloadRandom);
            if (located.status() != AudioResolver.Status.READY) {
                preloadPlanner.giveUp(id);
                continue;
            }
            AudioHeader header = StaticPcmCache.get().header(located);
            if (header == null) {
                preloadPlanner.noteAttempt(id); // still being probed (or unreadable): look again next pass
                continue;
            }
            ClipRange range = clip.range();
            if (!StaticPcmPolicy.isStatic(false, range.startSample(), range.endSample(), header)) {
                preloadPlanner.giveUp(id);
                continue;
            }
            if (!preloadPlanner.takeDecode()) {
                return; // budget used up; the rest follows next pass
            }
            preloadPlanner.noteAttempt(id);
            StaticClipKey key = new StaticClipKey(located.identity(), range.startSample(), range.endSample(),
                    range.normalizeGainDb(), range.edgeFadeMs(), mono, gain);
            long frames = StaticPcmPolicy.clippedFrames(range.startSample(), range.endSample(), header);
            StaticPcmCache.get().acquire(key, located, range, StaticPcmPolicy.pcmBytes(frames, header.channels(), mono));
        }
    }

    // ---------------------------------------------------------------------------------------------- diagnostics

    /** True while zone music that suppresses vanilla music is audible (drives {@link MusicDucker}). */
    public boolean isSuppressingVanillaMusic() {
        if (planner.isSuppressingVanillaMusic()) {
            return true;
        }
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            if (inst.soundId() < 0 && inst.source().suppressVanillaMusic()) {
                return true; // a preview of a suppressing music cue
            }
        }
        return false;
    }

    /** Number of sounds currently held by the sound engine for this mod. */
    public int liveCount() {
        return live.size();
    }

    /** Zone sources the camera was inside of at the last presence update (read-only, for the debug HUD). */
    public int insideCount() {
        return insideScratch.size();
    }

    /** The {@code i}-th zone source from {@link #insideCount()}; valid until the next presence update. */
    public CueSource insideAt(int i) {
        return insideScratch.get(i);
    }

    /** Sounds the sound engine currently holds for this mod (read-only, for the debug HUD). */
    public int playingCount() {
        return live.size();
    }

    /** The {@code i}-th playing sound from {@link #playingCount()}; read its state, do not keep it. */
    public AcousticSoundInstance playingAt(int i) {
        return live.get(i);
    }

    /** A snapshot of what is playing, for the Studio's "Now Playing" drawer. Allocates; call it at UI time only. */
    public List<NowPlaying> nowPlaying() {
        List<NowPlaying> out = new ArrayList<>(live.size());
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = mc.gameRenderer.getMainCamera().isInitialized() ? mc.gameRenderer.getMainCamera().getPosition() : Vec3.ZERO;
        for (int i = 0; i < live.size(); i++) {
            AcousticSoundInstance inst = live.get(i);
            CueSource s = inst.source();
            double distance = inst.isRelative() ? 0.0 : Math.sqrt(cam.distanceToSqr(inst.getX(), inst.getY(), inst.getZ()));
            out.add(new NowPlaying(s.id(), s.label(), s.ownerName(), s.ownerUuid(), s.channel(), distance,
                    PlaybackLabel.describe(s.cue(), inst.clip()), s.binding(), inst.isFadingOut()));
        }
        return out;
    }

    /** Anti-grief: never hear this creator's zones and triggers again (saved to the client config). */
    public void muteCreator(UUID creator) {
        if (mutes.isCreatorMuted(creator)) {
            return;
        }
        mutes.muteCreator(creator);
        append(AAConfig.CLIENT.mutedCreators, creator);
        stopMuted();
    }

    /** Anti-grief: never hear this zone or binding again (saved to the client config). */
    public void muteZone(UUID zoneId) {
        if (mutes.isZoneMuted(zoneId)) {
            return;
        }
        mutes.muteZone(zoneId);
        append(AAConfig.CLIENT.mutedZones, zoneId);
        stopMuted();
    }

    private static void append(ForgeConfigSpec.ConfigValue<List<? extends String>> value, UUID id) {
        try {
            List<String> list = new ArrayList<>(value.get());
            list.add(id.toString());
            value.set(list);
            value.save();
        } catch (IllegalStateException e) {
            AcousticArchitect.LOG.warn("Could not save the mute list to the client config: {}", e.toString());
        }
    }

    /** Hear this creator again (saved to the client config); their zones resume on the next presence check. */
    public void unmuteCreator(UUID creator) {
        mutes.unmuteCreator(creator);
        remove(AAConfig.CLIENT.mutedCreators, creator);
        forcePresence = true;
    }

    /** Hear this zone or binding again (saved to the client config). */
    public void unmuteZone(UUID zoneId) {
        mutes.unmuteZone(zoneId);
        remove(AAConfig.CLIENT.mutedZones, zoneId);
        forcePresence = true;
    }

    private static void remove(ForgeConfigSpec.ConfigValue<List<? extends String>> value, UUID id) {
        try {
            List<? extends String> current = value.get();
            List<String> list = Mutes.without(current, id);
            if (list.size() != current.size()) {
                value.set(list);
                value.save();
            }
        } catch (IllegalStateException e) {
            AcousticArchitect.LOG.warn("Could not save the mute list to the client config: {}", e.toString());
        }
    }

    // ---------------------------------------------------------------------------------------------- previews

    /**
     * Plays one clip of a cue directly, outside zone logic (Studio "1-click preview", dev smoke test). The returned
     * instance can be stopped with {@link AcousticSoundInstance#beginStop}; it ends on its own when the clip does.
     * Returns null if the audio is unavailable or the sound engine refused it.
     *
     * @param loop true to loop the clip's loop region until stopped
     */
    @Nullable
    public AcousticSoundInstance playPreview(CueSource src, int clipIndex, boolean loop, double x, double y, double z) {
        return begin(src, clipIndex, nextPreviewId--, loop, FadeEnvelope.msToTicks(src.fadeInMs()), Float.NaN, Float.NaN,
                x, y, z, -1, null, false, false, false);
    }

    /** Dev smoke test: plays one clip once, as a static sound when it is short enough. */
    @Nullable
    AcousticSoundInstance playOneShot(CueSource src, int clipIndex, double x, double y, double z) {
        return begin(src, clipIndex, nextPreviewId--, false, 0, Float.NaN, Float.NaN, x, y, z, -1, null, true, false,
                false);
    }
}
