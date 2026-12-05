package net.acousticarchitect.client.audio;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.Random;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.ConditionContext;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.zone.Channel;

/**
 * The mixer's decision logic with no Minecraft or OpenAL in it: which sounds start, which fade out, when.
 *
 * <p>Inputs are the sources the camera is inside of (zones, sorted by {@code AcousticZone.PRIORITY_ORDER}) once per
 * presence update (every 2 ticks), binding triggers ({@link #fire}/{@link #stop}) and notifications that a sound ended
 * ({@link #soundFinished}). Outputs are {@link Listener} callbacks. Rules:
 * <ul>
 *   <li>Presence is diffed against the previous update: ON_ENTER / ON_EXIT make one-shot <em>event</em> playbacks
 *       (stings), WHILE_INSIDE zones make <em>continuous</em> playbacks that live while the zone is inside.</li>
 *   <li>MUSIC and AMBIENT are exclusive channels: the best claimant (priority, then event over continuous, then the
 *       order of the inside list; a newer event beats an older one) plays alone; when it changes the old sound fades out
 *       over its own fadeOutMs while the new one fades in over its fadeInMs (a crossfade). An outbid event is dropped;
 *       an outbid continuous zone waits and resumes when it is the best again.</li>
 *   <li>SFX playbacks overlap up to {@link #SFX_CAP}; an event that finds the cap reached is dropped, a continuous zone
 *       waits. A running sound is never preempted.</li>
 *   <li>Modes: LOOP loops while inside (a binding loops until stopped; a zone sting plays once); ONE_SHOT plays once per
 *       entry (a random clip, never the same twice in a row); ONCE_PER_PLAYER_SESSION is ONE_SHOT remembered until
 *       {@link #resetSession}; SHUFFLE_PLAYLIST plays every clip in a random order (no clip twice in a row, also across
 *       reshuffles) with a silent gap of {@code minGapTicks..maxGapTicks} between clips.</li>
 *   <li>LAYERED plans like LOOP (one playback, one sound id); the executor starts all of its stems under that id and
 *       reports the end once, when the last stem is gone.</li>
 *   <li>Muted creators/zones are treated as not there; {@code cooldownTicks} limits how often a source can start an
 *       event.</li>
 * </ul>
 * Allocation-free once warm: playbacks are pooled and every collection is reused. Single-threaded (client thread).
 */
public final class MixerPlanner {
    public static final int SFX_CAP = 8;
    /** Retry delay while a custom file is still being downloaded. */
    public static final int PENDING_RETRY_TICKS = 20;
    /** Retry delay after a sound could not be started or ended abnormally. */
    public static final int FAILED_RETRY_TICKS = 100;
    /** An event whose audio is still not there after this long is dropped. */
    public static final int EVENT_PENDING_TIMEOUT_TICKS = 400;
    /** Extra ticks a fading sound is counted as playing after its fade-out. */
    public static final int FADE_GRACE_TICKS = 2;
    private static final int LAST_FIRE_LIMIT = 4096;

    /** What the executor answers when asked to start a sound. */
    public enum StartResult {
        STARTED,
        /** The audio is not available yet (custom file downloading); the planner asks again later. */
        PENDING,
        /** The sound cannot play (missing file, no free channel); treated like a sound that ended at once. */
        FAILED
    }

    /** Receives the decisions. Called synchronously from {@link #update}, {@link #fire}, {@link #stop}. */
    public interface Listener {
        /** Start the sound described by {@code p}; the playback is only valid for the duration of the call. */
        StartResult start(Playback p);

        /** Fade the sound out over {@code fadeOutTicks} and stop it. The sound id is not reused. */
        void stop(int soundId, int fadeOutTicks);

        /**
         * A zone was edited in a way that does not change what plays (for example only its reverb or label): the sound
         * {@code soundId} keeps playing and should take {@code src} as its source from now on.
         */
        default void sourceReplaced(int soundId, CueSource src) {
        }
    }

    /** One playback slot: a continuous zone or an event. Pooled; do not keep references. */
    public static final class Playback {
        private CueSource src;
        private boolean event;
        private boolean sting;
        private boolean loop;
        private int soundId = -1;
        private int clipIndex;
        private int fadeInTicks;
        private float pitchOverride = Float.NaN;
        private float volumeOverride = Float.NaN;
        private double x;
        private double y;
        private double z;
        private int entityId = -1;
        private BindingTrigger trigger;
        private boolean active;
        private boolean firstClip;
        private long gapUntil;
        private long retryAt;
        private long born;
        private long seq;
        private long epoch;
        private int order;
        private int[] bag;
        private int bagPos;
        private int lastClip;

        public CueSource src() {
            return src;
        }

        /** Id for {@link Listener#stop} and {@link MixerPlanner#soundFinished}. */
        public int soundId() {
            return soundId;
        }

        public int clipIndex() {
            return clipIndex;
        }

        /** The sound should loop its clip (gapless) until stopped. */
        public boolean loop() {
            return loop;
        }

        public int fadeInTicks() {
            return fadeInTicks;
        }

        /** True for a one-shot started by ON_ENTER / ON_EXIT / a binding trigger. */
        public boolean isEvent() {
            return event;
        }

        /** True for ON_ENTER / ON_EXIT stings (they never loop). */
        public boolean sting() {
            return sting;
        }

        /** Absolute pitch from an analog trigger, or NaN to use the cue's. */
        public float pitchOverride() {
            return pitchOverride;
        }

        /** Absolute volume from an analog trigger, or NaN to use the cue's. */
        public float volumeOverride() {
            return volumeOverride;
        }

        /** Position of an event (a binding's block or entity); zones use {@link CueSource#centerX()}. */
        public double x() {
            return x;
        }

        public double y() {
            return y;
        }

        public double z() {
            return z;
        }

        /** The binding trigger that fired, or null for a zone sting. */
        @Nullable
        public BindingTrigger trigger() {
            return trigger;
        }

        /** Network id of the entity to follow, or -1. */
        public int entityId() {
            return entityId;
        }
    }

    private static final class Fading {
        int soundId;
        long endTick;
        boolean suppressMusic;
    }

    private final Listener listener;
    private final Mutes mutes;
    private final Random random;

    private ObjectArrayList<CueSource> nowList = new ObjectArrayList<>();
    private ObjectArrayList<CueSource> prevList = new ObjectArrayList<>();
    private ObjectOpenHashSet<UUID> nowIds = new ObjectOpenHashSet<>();
    private ObjectOpenHashSet<UUID> prevIds = new ObjectOpenHashSet<>();
    private final ObjectArrayList<Playback> live = new ObjectArrayList<>();
    private final ObjectArrayList<Playback> pool = new ObjectArrayList<>();
    private final ObjectArrayList<Fading> fading = new ObjectArrayList<>();
    private final ObjectArrayList<Fading> fadingPool = new ObjectArrayList<>();
    private final Object2ObjectOpenHashMap<UUID, Playback> continuous = new Object2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<Playback> byId = new Int2ObjectOpenHashMap<>();
    private final ObjectOpenHashSet<UUID> consumed = new ObjectOpenHashSet<>();
    private final ObjectOpenHashSet<UUID> sessionPlayed = new ObjectOpenHashSet<>();
    private final Object2LongOpenHashMap<UUID> lastFire = new Object2LongOpenHashMap<>();
    private final Object2IntOpenHashMap<UUID> lastClipOf = new Object2IntOpenHashMap<>();

    private long tick;
    private long epoch;
    private long seq;
    private int nextSoundId = 1;

    public MixerPlanner(Listener listener, Mutes mutes, long seed) {
        this.listener = listener;
        this.mutes = mutes;
        this.random = new Random(seed);
        lastFire.defaultReturnValue(Long.MIN_VALUE / 2);
        lastClipOf.defaultReturnValue(-1);
    }

    // ------------------------------------------------------------------------------------------------ presence

    /**
     * One presence update.
     *
     * @param tick   the client tick counter
     * @param inside zones the camera is inside of, best priority first (not retained)
     * @param ctx    conditions context (time, weather, light, dimension, Y) at the player
     */
    public void update(long tick, ObjectArrayList<CueSource> inside, ConditionContext ctx) {
        this.tick = tick;
        ObjectArrayList<CueSource> tmpList = prevList;
        prevList = nowList;
        nowList = tmpList;
        ObjectOpenHashSet<UUID> tmpIds = prevIds;
        prevIds = nowIds;
        nowIds = tmpIds;
        nowList.clear();
        nowIds.clear();
        for (int i = 0; i < inside.size(); i++) {
            CueSource src = inside.get(i);
            if (mutes.isMuted(src) || !src.conditions().test(ctx) || !nowIds.add(src.id())) {
                continue;
            }
            nowList.add(src);
        }
        for (int i = 0; i < nowList.size(); i++) {
            CueSource src = nowList.get(i);
            if (src.enter() && !prevIds.contains(src.id())) {
                fireEvent(src, true, null, 0, 0, 0, -1, Float.NaN, Float.NaN);
            }
        }
        for (int i = 0; i < prevList.size(); i++) {
            CueSource src = prevList.get(i);
            if (!nowIds.contains(src.id())) {
                consumed.remove(src.id());
                if (src.exit() && !mutes.isMuted(src)) {
                    fireEvent(src, true, null, src.centerX(), src.centerY(), src.centerZ(), -1, Float.NaN, Float.NaN);
                }
            }
        }
        dropMutedEvents();
        syncContinuous();
        advanceGaps();
        arbitrate();
        purgeFading();
    }

    private void dropMutedEvents() {
        for (int i = live.size() - 1; i >= 0; i--) {
            Playback p = live.get(i);
            if (p.event && mutes.isMuted(p.src)) {
                retire(p);
                live.remove(i);
                recycle(p);
            }
        }
    }

    private void syncContinuous() {
        epoch++;
        for (int i = 0; i < nowList.size(); i++) {
            CueSource src = nowList.get(i);
            if (!src.whileInside() || consumed.contains(src.id())) {
                continue;
            }
            if (src.cue().mode() == PlaybackMode.ONCE_PER_PLAYER_SESSION && sessionPlayed.contains(src.id())) {
                continue;
            }
            Playback p = continuous.get(src.id());
            if (p != null && p.src.origin() != src.origin()) {
                if (p.src.playsLike(src)) {
                    // Only the reverb, label or owner name changed: keep playing, hand the sound the new source.
                    if (p.soundId >= 0) {
                        listener.sourceReplaced(p.soundId, src);
                    }
                } else {
                    removeContinuous(p);
                    p = null;
                }
            }
            if (p == null) {
                p = obtain();
                p.src = src;
                p.event = false;
                p.sting = false;
                p.firstClip = true;
                p.born = tick;
                continuous.put(src.id(), p);
                live.add(p);
            }
            p.src = src;
            p.order = i;
            p.epoch = epoch;
        }
        for (int i = live.size() - 1; i >= 0; i--) {
            Playback p = live.get(i);
            if (!p.event && p.epoch != epoch) {
                removeContinuous(p);
            }
        }
    }

    private void removeContinuous(Playback p) {
        retire(p);
        continuous.remove(p.src.id());
        live.remove(p);
        recycle(p);
    }

    // ------------------------------------------------------------------------------------------------ events

    /**
     * A binding trigger fired. {@code analog} sources pass their absolute pitch/volume (NaN to use the cue's).
     * The cue's conditions are the caller's business (they depend on the player, not on the event).
     */
    public void fire(long tick, CueSource src, BindingTrigger trigger, double x, double y, double z, int entityId,
                     float pitch, float volume) {
        this.tick = tick;
        fireEvent(src, false, trigger, x, y, z, entityId, pitch, volume);
        arbitrate();
    }

    private void fireEvent(CueSource src, boolean sting, BindingTrigger trigger, double x, double y, double z,
                           int entityId, float pitch,
                           float volume) {
        UUID id = src.id();
        if (mutes.isMuted(src)) {
            return;
        }
        PlaybackMode mode = src.cue().mode();
        if (mode == PlaybackMode.ONCE_PER_PLAYER_SESSION && sessionPlayed.contains(id)) {
            return;
        }
        int cooldown = src.cue().cooldownTicks();
        if (cooldown > 0 && tick - lastFire.getLong(id) < cooldown) {
            return;
        }
        if (src.channel() != Channel.SFX) {
            for (int i = 0; i < live.size(); i++) {
                Playback q = live.get(i);
                if (q.event && q.src.id().equals(id)) {
                    return; // one claim per source on an exclusive channel
                }
            }
        }
        if (lastFire.size() >= LAST_FIRE_LIMIT) {
            lastFire.clear();
        }
        lastFire.put(id, tick);
        Playback p = obtain();
        p.src = src;
        p.event = true;
        p.sting = sting;
        p.loop = !sting && src.binding() && mode.loops();
        p.firstClip = true;
        p.born = tick;
        p.seq = ++seq;
        p.x = x;
        p.y = y;
        p.z = z;
        p.entityId = entityId;
        p.trigger = trigger;
        p.pitchOverride = pitch;
        p.volumeOverride = volume;
        live.add(p);
    }

    /** Fades out every event started by this source (a binding stopped, e.g. the boss died). */
    public void stop(UUID sourceId) {
        for (int i = live.size() - 1; i >= 0; i--) {
            Playback p = live.get(i);
            if (p.event && p.src.id().equals(sourceId)) {
                retire(p);
                live.remove(i);
                recycle(p);
            }
        }
    }

    /** True while an event of this source is queued or playing. */
    public boolean hasEvent(UUID sourceId) {
        for (int i = 0; i < live.size(); i++) {
            Playback p = live.get(i);
            if (p.event && p.src.id().equals(sourceId)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ arbitration

    private void arbitrate() {
        arbitrateExclusive(Channel.MUSIC);
        arbitrateExclusive(Channel.AMBIENT);
        arbitrateSfx();
    }

    private void arbitrateExclusive(Channel channel) {
        Playback best = null;
        for (int i = 0; i < live.size(); i++) {
            Playback p = live.get(i);
            if (p.src.channel() == channel && better(p, best)) {
                best = p;
            }
        }
        for (int i = live.size() - 1; i >= 0; i--) {
            Playback p = live.get(i);
            if (p.src.channel() != channel || p == best) {
                continue;
            }
            if (p.event) {
                retire(p);
                live.remove(i);
                recycle(p);
            } else if (p.active) {
                retire(p);
            }
        }
        if (best != null && !best.active) {
            tryStart(best);
        }
    }

    private void arbitrateSfx() {
        int active = 0;
        for (int i = 0; i < live.size(); i++) {
            Playback p = live.get(i);
            if (p.src.channel() == Channel.SFX && p.active) {
                active++;
            }
        }
        for (int i = 0; i < live.size(); i++) {
            Playback p = live.get(i);
            if (p.src.channel() != Channel.SFX || p.active) {
                continue;
            }
            if (active >= SFX_CAP) {
                if (p.event) {
                    live.remove(i);
                    recycle(p);
                    i--;
                }
                continue;
            }
            boolean wasEvent = p.event;
            int sizeBefore = live.size();
            tryStart(p);
            if (p.active) {
                active++;
            }
            if (wasEvent && live.size() < sizeBefore) {
                i--; // the event ended at once and was removed
            }
        }
    }

    /** True if {@code a} should hold an exclusive channel instead of {@code b}. */
    private static boolean better(Playback a, Playback b) {
        if (b == null) {
            return true;
        }
        if (a.src.priority() != b.src.priority()) {
            return a.src.priority() > b.src.priority();
        }
        if (a.event != b.event) {
            return a.event;
        }
        if (a.event) {
            return a.seq > b.seq;
        }
        return a.order < b.order;
    }

    private void tryStart(Playback p) {
        if (tick < p.retryAt) {
            return;
        }
        if (p.event && tick - p.born > EVENT_PENDING_TIMEOUT_TICKS && !p.active) {
            live.remove(p);
            recycle(p);
            return;
        }
        CueSource src = p.src;
        p.clipIndex = pickClip(p);
        p.fadeInTicks = p.firstClip ? FadeEnvelope.msToTicks(src.fadeInMs()) : 0;
        if (!p.event) {
            p.loop = src.cue().mode().loops();
        }
        p.soundId = nextSoundId++;
        StartResult result = listener.start(p);
        switch (result) {
            case STARTED -> {
                p.active = true;
                p.firstClip = false;
                byId.put(p.soundId, p);
                if (src.cue().mode() == PlaybackMode.ONCE_PER_PLAYER_SESSION) {
                    sessionPlayed.add(src.id());
                }
            }
            case PENDING -> {
                p.soundId = -1;
                p.retryAt = tick + PENDING_RETRY_TICKS;
            }
            case FAILED -> {
                p.soundId = -1;
                ended(p, true);
            }
        }
    }

    private int pickClip(Playback p) {
        int n = p.src.cue().clips().size();
        if (n <= 1) {
            return 0;
        }
        PlaybackMode mode = p.src.cue().mode();
        if (mode.loops()) {
            return 0;
        }
        if (mode == PlaybackMode.SHUFFLE_PLAYLIST && !p.event) {
            if (p.bag == null || p.bag.length != n) {
                p.bag = new int[n];
                p.bagPos = n;
            }
            if (p.bagPos >= n) {
                for (int i = 0; i < n; i++) {
                    p.bag[i] = i;
                }
                for (int i = n - 1; i > 0; i--) {
                    int j = random.nextInt(i + 1);
                    int t = p.bag[i];
                    p.bag[i] = p.bag[j];
                    p.bag[j] = t;
                }
                if (p.bag[0] == p.lastClip) {
                    int j = 1 + random.nextInt(n - 1);
                    int t = p.bag[0];
                    p.bag[0] = p.bag[j];
                    p.bag[j] = t;
                }
                p.bagPos = 0;
            }
            p.lastClip = p.bag[p.bagPos++];
            return p.lastClip;
        }
        // one-shots and shuffle stings: a random clip that differs from the previous one of this source
        UUID id = p.src.id();
        int last = lastClipOf.getInt(id);
        int pick = random.nextInt(last >= 0 && last < n ? n - 1 : n);
        if (last >= 0 && last < n && pick >= last) {
            pick++;
        }
        if (lastClipOf.size() >= LAST_FIRE_LIMIT) {
            lastClipOf.clear();
        }
        lastClipOf.put(id, pick);
        return pick;
    }

    private void advanceGaps() {
        for (int i = 0; i < live.size(); i++) {
            Playback p = live.get(i);
            if (p.active && p.soundId < 0 && !p.event && tick >= p.gapUntil) {
                tryStart(p);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ endings

    /** The executor reports that a sound it started has ended (finished, failed, or was stopped). */
    public void soundFinished(int soundId, long tick) {
        this.tick = tick;
        Playback p = byId.remove(soundId);
        if (p == null) {
            for (int i = 0; i < fading.size(); i++) {
                if (fading.get(i).soundId == soundId) {
                    fadingPool.add(fading.remove(i));
                    break;
                }
            }
            return;
        }
        p.soundId = -1;
        ended(p, false);
    }

    /**
     * A playback's current sound is over (it is no longer in {@code byId}). A {@code failed} sound could not even
     * start; the playback then backs off for {@link #FAILED_RETRY_TICKS} instead of retrying every update.
     */
    private void ended(Playback p, boolean failed) {
        if (p.event) {
            live.remove(p);
            recycle(p);
            return;
        }
        PlaybackMode mode = p.src.cue().mode();
        switch (mode) {
            case LOOP, LAYERED -> {
                p.active = false;
                p.retryAt = tick + FAILED_RETRY_TICKS; // a loop only ends abnormally (device change, stream error)
            }
            case ONE_SHOT, ONCE_PER_PLAYER_SESSION, SEQUENCE -> {
                p.active = false;
                consumed.add(p.src.id());
            }
            case SHUFFLE_PLAYLIST, SCATTER -> {
                int min = p.src.cue().minGapTicks();
                int max = Math.max(min, p.src.cue().maxGapTicks());
                p.gapUntil = tick + min + (max > min ? random.nextInt(max - min + 1) : 0);
                if (failed) {
                    p.retryAt = tick + FAILED_RETRY_TICKS;
                }
            }
        }
    }

    /**
     * Stops the active sound of a playback and frees it from the exclusive channel or SFX slot: the sound fades out
     * (its fade is tracked until it ends) and the playback is left inactive.
     */
    private void retire(Playback p) {
        if (p.soundId >= 0) {
            int fadeOut = FadeEnvelope.msToTicks(p.src.fadeOutMs());
            listener.stop(p.soundId, fadeOut);
            byId.remove(p.soundId);
            Fading f = fadingPool.isEmpty() ? new Fading() : fadingPool.remove(fadingPool.size() - 1);
            f.soundId = p.soundId;
            f.endTick = tick + fadeOut + FADE_GRACE_TICKS;
            f.suppressMusic = p.src.channel() == Channel.MUSIC && p.src.suppressVanillaMusic();
            fading.add(f);
            p.soundId = -1;
        }
        p.active = false;
        p.firstClip = true; // a restart after losing the channel fades in again
    }

    private void purgeFading() {
        for (int i = fading.size() - 1; i >= 0; i--) {
            if (tick >= fading.get(i).endTick) {
                fadingPool.add(fading.remove(i));
            }
        }
    }

    /** Fades out and forgets everything (level change, logout). Session memory is kept; see {@link #resetSession}. */
    public void stopAll(long tick) {
        this.tick = tick;
        for (int i = live.size() - 1; i >= 0; i--) {
            Playback p = live.get(i);
            if (p.soundId >= 0) {
                listener.stop(p.soundId, 0);
            }
            live.remove(i);
            recycle(p);
        }
        for (int i = 0; i < fading.size(); i++) {
            listener.stop(fading.get(i).soundId, 0);
        }
        fadingPool.addAll(fading);
        fading.clear();
        continuous.clear();
        byId.clear();
        consumed.clear();
        nowList.clear();
        prevList.clear();
        nowIds.clear();
        prevIds.clear();
    }

    /** Forget which ONCE_PER_PLAYER_SESSION cues already played (logout). */
    public void resetSession() {
        sessionPlayed.clear();
        lastFire.clear();
        lastClipOf.clear();
    }

    // ------------------------------------------------------------------------------------------------ queries

    /** True while a MUSIC playback whose source suppresses vanilla music is playing, in a gap, or still fading out. */
    public boolean isSuppressingVanillaMusic() {
        for (int i = 0; i < live.size(); i++) {
            Playback p = live.get(i);
            if (p.active && p.src.channel() == Channel.MUSIC && p.src.suppressVanillaMusic()) {
                return true;
            }
        }
        for (int i = 0; i < fading.size(); i++) {
            if (fading.get(i).suppressMusic) {
                return true;
            }
        }
        return false;
    }

    /** Playbacks holding a channel or SFX slot (playing or in a shuffle gap) on {@code channel}. */
    public int activeCount(Channel channel) {
        int n = 0;
        for (int i = 0; i < live.size(); i++) {
            Playback p = live.get(i);
            if (p.active && p.src.channel() == channel) {
                n++;
            }
        }
        return n;
    }

    /** Sounds that were told to fade out and have not been reported finished or timed out yet. */
    public int fadingCount() {
        return fading.size();
    }

    /** Playbacks waiting, active or in a gap (events included). */
    public int liveCount() {
        return live.size();
    }

    /** True if a continuous or event playback of this source is active. */
    public boolean isActive(UUID sourceId) {
        for (int i = 0; i < live.size(); i++) {
            Playback p = live.get(i);
            if (p.active && p.src.id().equals(sourceId)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ pool

    private Playback obtain() {
        Playback p = pool.isEmpty() ? new Playback() : pool.remove(pool.size() - 1);
        p.src = null;
        p.event = false;
        p.sting = false;
        p.loop = false;
        p.soundId = -1;
        p.clipIndex = 0;
        p.fadeInTicks = 0;
        p.pitchOverride = Float.NaN;
        p.volumeOverride = Float.NaN;
        p.x = 0;
        p.y = 0;
        p.z = 0;
        p.entityId = -1;
        p.trigger = null;
        p.active = false;
        p.firstClip = true;
        p.gapUntil = 0;
        p.retryAt = 0;
        p.born = 0;
        p.seq = 0;
        p.epoch = 0;
        p.order = 0;
        p.bagPos = Integer.MAX_VALUE; // the (kept) shuffle bag is refilled on first use
        p.lastClip = -1;
        return p;
    }

    private void recycle(Playback p) {
        p.src = null;
        pool.add(p);
    }
}
