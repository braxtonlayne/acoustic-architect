package net.acousticarchitect.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.access.Editor;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.AnalogMapping;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.ClipRange;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.CueClip;
import net.acousticarchitect.core.cue.LayerRule;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.cue.SoundCueProfile;
import net.acousticarchitect.core.cue.Tempo;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.acousticarchitect.core.group.GroupState;
import net.acousticarchitect.core.predicate.ScoreCondition;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.core.zone.ZoneAcoustics;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.core.zone.ZoneTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Everything the Studio's inspector edits, as plain mutable fields: a draft of one zone or one binding and its cue.
 * {@link #load(AcousticZone)} / {@link #load(AcousticBinding)} fill it from a record and {@link #toZone()} /
 * {@link #toBinding()} build the record back, so a record survives the round trip unchanged. No client classes.
 */
public final class InspectorState {
    /** What is being edited. */
    public enum Kind { ZONE, BLOCK, ENTITY, WORLD }

    /** What an entity binding applies to. The two rules need operator permission on the server. */
    public enum EntityScope { THIS_MOB, EVERY_OF_TYPE, CUSTOM_NAME }

    private static final int BLOCK_TRIGGERS = BindingTrigger.BLOCK_OPEN.bit() | BindingTrigger.BLOCK_CLOSE.bit()
            | BindingTrigger.BLOCK_INTERACT.bit() | BindingTrigger.BLOCK_STEP.bit()
            | BindingTrigger.REDSTONE_RISING.bit() | BindingTrigger.REDSTONE_FALLING.bit()
            | BindingTrigger.REDSTONE_ANALOG.bit();
    private static final int ENTITY_TRIGGERS = BindingTrigger.ENTITY_AGGRO.bit() | BindingTrigger.ENTITY_HURT.bit()
            | BindingTrigger.ENTITY_DEATH.bit() | BindingTrigger.ENTITY_PROXIMITY.bit();

    public Kind kind = Kind.ZONE;
    public UUID id = new UUID(0L, 0L);
    public UUID ownerUuid = new UUID(0L, 0L);
    public String ownerName = "";
    public String label = "";

    // ---- zone shape ---------------------------------------------------------------------------------------------
    public ShapeType shapeType = ShapeType.BOX;
    public int minX, minY, minZ, maxX, maxY, maxZ;
    /** Centre of a sphere or cylinder. */
    public double centerX, centerY, centerZ;
    public float radius = 8f;
    public float bottomY, topY = 1f;
    /** The solved room of an existing flood-room zone; null for a room the server has not filled yet. */
    @Nullable
    public ZoneShape.FloodRoom floodRoom;
    /** Where a flood fill starts. */
    public BlockPos floodOrigin = BlockPos.ZERO;
    /** Ask the server to fill the room again from {@link #floodOrigin} even though a solved room exists. */
    public boolean reflood;

    // ---- routing, shared by zones and bindings ------------------------------------------------------------------
    public Channel channel = Channel.MUSIC;
    public int priority = 50;
    public int fadeInMs, fadeOutMs;
    public SpatialMode spatialMode = SpatialMode.UI_2D;
    public float attenuationDistance = 16f;
    public boolean muteVanillaSound;
    public int triggersMask;

    // ---- zone only ----------------------------------------------------------------------------------------------
    public boolean suppressVanillaMusic;
    public boolean silenceZone;
    public int silencedCategoriesMask;
    public boolean occlusion;
    /** Reverb of the zone ({@link ReverbPreset#AUTO} picks one from the room size); bind a dropdown here. */
    public ReverbPreset reverbPreset = ReverbPreset.NONE;
    /** Reverb send level {@code 0..1}; bind a slider here. */
    public float reverbMix;
    /** Distance falloff of a zone or binding; bind a dropdown here. */
    public Falloff falloff = Falloff.LINEAR;
    /** Echo of the zone ({@link Echo#OFF} = none). */
    public Echo echo = Echo.OFF;
    /** Tone filter of the zone and its amount {@code 0..1}. */
    public ToneFilter toneFilter = ToneFilter.NONE;
    public float filterAmount;
    /** Synced playback of the zone; the anchor tick is the server's and is only carried along. */
    public boolean syncedStart;
    public long syncAnchorTick;

    // ---- wave J, shared by zones and bindings -------------------------------------------------------------------
    /** Route the sound moves along, relative to the anchor ({@link MotionPath#NONE} = stationary). */
    public MotionPath motion = MotionPath.NONE;
    /** Doppler factor {@code 0..}{@link AcousticZone#MAX_DOPPLER}. */
    public float doppler;
    /** Group name ({@code ""} = none). */
    public String group = "";
    /** Players the owner lets edit this entry (at most {@link Editor#MAX_EDITORS}). */
    public final List<Editor> editors = new ArrayList<>();

    // ---- binding only -------------------------------------------------------------------------------------------
    @Nullable
    public BindingTarget target;
    public float proximityRadius = 16f;
    /** Sound cone of a binding. */
    public Directivity directivity = Directivity.OFF;
    /** The mob the Studio was opened on, so the scope can go back to it from a rule. */
    @Nullable
    public UUID entityUuid;
    @Nullable
    public ResourceLocation entityType;
    @Nullable
    public String entityName;

    // ---- conditions ---------------------------------------------------------------------------------------------
    public TimeOfDay time = TimeOfDay.ANY;
    public Weather weather = Weather.ANY;
    public int maxSkyLight = 15, maxBlockLight = 15;
    @Nullable
    public ResourceLocation dimension;
    public int minConditionY = Conditions.Y_MIN, maxConditionY = Conditions.Y_MAX;
    /** Biome ids / #tags the player must be in (empty = any); at most {@link Conditions#MAX_BIOMES}. */
    public final List<String> biomes = new ArrayList<>();
    /** A scoreboard score that must be in a range (the server checks it); null for none. */
    @Nullable
    public ScoreCondition scoreCondition;
    /** An advancement the player must have completed or, with {@link #advancementDone} off, must not have. */
    @Nullable
    public ResourceLocation advancementCondition;
    public boolean advancementDone = true;

    // ---- cue ----------------------------------------------------------------------------------------------------
    public String cueName = "";
    public final List<CueClip> clips = new ArrayList<>();
    public int selectedClip;
    public PlaybackMode mode = PlaybackMode.ONE_SHOT;
    public float volume = 1f, basePitch = 1f, pitchVariance, volumeVariance;
    public int cooldownTicks, minGapTicks, maxGapTicks;
    public AnalogMapping analogMapping = AnalogMapping.NONE;
    /** SCATTER radius around a binding's target. */
    public float scatterRadius = SoundCueProfile.DEFAULT_SCATTER_RADIUS;
    public Tempo tempo = Tempo.OFF;
    /** Probability {@code 0..1} that a trigger plays (1 = always). */
    public float chance = SoundCueProfile.ALWAYS;

    public InspectorState() {
        loadCue(SoundCueProfile.DEFAULT);
    }

    // ---- zones --------------------------------------------------------------------------------------------------

    public void load(AcousticZone zone) {
        kind = Kind.ZONE;
        id = zone.id();
        ownerUuid = zone.ownerUuid();
        ownerName = zone.ownerName();
        label = zone.label();
        loadShape(zone.shape());
        channel = zone.channel();
        priority = zone.priority();
        fadeInMs = zone.fadeInMs();
        fadeOutMs = zone.fadeOutMs();
        suppressVanillaMusic = zone.suppressVanillaMusic();
        muteVanillaSound = zone.muteVanillaSound();
        silenceZone = zone.silenceZone();
        silencedCategoriesMask = zone.silencedCategoriesMask();
        spatialMode = zone.spatialMode();
        attenuationDistance = zone.attenuationDistance();
        occlusion = zone.occlusion();
        reverbPreset = zone.acoustics().reverb();
        reverbMix = zone.acoustics().reverbMix();
        falloff = zone.falloff();
        echo = zone.acoustics().echo();
        toneFilter = zone.acoustics().filter();
        filterAmount = zone.acoustics().filterAmount();
        syncedStart = zone.syncedStart();
        syncAnchorTick = zone.syncAnchorTick();
        motion = zone.motion();
        doppler = zone.doppler();
        group = zone.group();
        refill(editors, zone.editors());
        triggersMask = zone.triggersMask();
        target = null;
        loadCue(zone.cue());
        loadConditions(zone.conditions());
    }

    public AcousticZone toZone() {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape(), channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, toCue(), toConditions(),
                new ZoneAcoustics(reverbPreset, reverbMix, echo, toneFilter, filterAmount), falloff, motion, doppler,
                group, syncedStart, syncAnchorTick, editors);
    }

    /**
     * Chooses a reverb preset for the zone; picking a reverb while the send is 0 starts it at
     * {@link ZoneAcoustics#DEFAULT_MIX}, so the choice is audible at once.
     */
    public void setReverbPreset(ReverbPreset preset) {
        reverbPreset = preset;
        if (preset != ReverbPreset.NONE && reverbMix <= 0f) {
            reverbMix = ZoneAcoustics.DEFAULT_MIX;
        }
    }

    private void loadShape(ZoneShape shape) {
        shapeType = shape.type();
        reflood = false;
        floodRoom = null;
        if (shape instanceof ZoneShape.Box box) {
            setBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
            deriveRound();
        } else if (shape instanceof ZoneShape.Sphere sphere) {
            centerX = sphere.center().x;
            centerY = sphere.center().y;
            centerZ = sphere.center().z;
            radius = sphere.radius();
            bottomY = (float) (centerY - radius);
            topY = (float) (centerY + radius);
            setBox(shape.minX(), shape.minY(), shape.minZ(), shape.maxX(), shape.maxY(), shape.maxZ());
        } else if (shape instanceof ZoneShape.Cylinder cylinder) {
            centerX = cylinder.center().x;
            centerY = cylinder.center().y;
            centerZ = cylinder.center().z;
            radius = cylinder.radius();
            bottomY = cylinder.bottomY();
            topY = cylinder.topY();
            setBox(shape.minX(), shape.minY(), shape.minZ(), shape.maxX(), shape.maxY(), shape.maxZ());
        } else if (shape instanceof ZoneShape.FloodRoom room) {
            floodRoom = room;
            floodOrigin = room.origin();
            setBox(shape.minX(), shape.minY(), shape.minZ(), shape.maxX(), shape.maxY(), shape.maxZ());
            deriveRound();
        }
    }

    private void setBox(int x0, int y0, int z0, int x1, int y1, int z1) {
        minX = x0;
        minY = y0;
        minZ = z0;
        maxX = x1;
        maxY = y1;
        maxZ = z1;
    }

    /** Sets the sphere/cylinder fields to the round shape that best fills the box fields. */
    private void deriveRound() {
        double sizeX = maxX - minX + 1.0, sizeY = maxY - minY + 1.0, sizeZ = maxZ - minZ + 1.0;
        centerX = minX + sizeX * 0.5;
        centerY = minY + sizeY * 0.5;
        centerZ = minZ + sizeZ * 0.5;
        radius = clampRadius((float) (Math.max(sizeX, sizeZ) * 0.5));
        bottomY = minY;
        topY = maxY + 1f;
    }

    private static float clampRadius(float r) {
        return Math.max(ZoneShape.MIN_RADIUS, Math.min(ZoneShape.MAX_RADIUS, r));
    }

    /**
     * Switches the shape, carrying the size over: a box becomes the sphere or cylinder that fills it, and a round
     * shape becomes the box around it. Choosing Flood Room keeps a solved room if there is one.
     */
    public void setShapeType(ShapeType next) {
        if (next == shapeType) {
            return;
        }
        ShapeType previous = shapeType;
        if (previous == ShapeType.BOX) {
            deriveRound();
            if (next == ShapeType.SPHERE) {
                radius = clampRadius((float) (Math.max(Math.max(maxX - minX, maxY - minY), maxZ - minZ) + 1) * 0.5f);
            }
        } else if (previous == ShapeType.SPHERE || previous == ShapeType.CYLINDER) {
            if (previous == ShapeType.SPHERE) {
                bottomY = (float) (centerY - radius);
                topY = (float) (centerY + radius);
            } else if (next == ShapeType.SPHERE) {
                centerY = (bottomY + topY) * 0.5;
            }
            ZoneShape round = previous == ShapeType.SPHERE ? new ZoneShape.Sphere(center(), radius)
                    : new ZoneShape.Cylinder(center(), radius, bottomY, topY);
            setBox(round.minX(), round.minY(), round.minZ(), round.maxX(), round.maxY(), round.maxZ());
        }
        shapeType = next;
        reflood = next == ShapeType.FLOOD_ROOM && floodRoom == null;
    }

    private Vec3 center() {
        return new Vec3(centerX, centerY, centerZ);
    }

    /**
     * The shape as edited. A flood room that still has to be filled by the server is a one-block box at its origin:
     * the server ignores the template's shape (see {@link #needsFloodSolve()}).
     */
    public ZoneShape shape() {
        return switch (shapeType) {
            case BOX -> new ZoneShape.Box(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
            case SPHERE -> new ZoneShape.Sphere(center(), radius);
            case CYLINDER -> new ZoneShape.Cylinder(center(), radius, bottomY, topY);
            case FLOOD_ROOM -> floodRoom != null ? floodRoom : new ZoneShape.Box(floodOrigin, floodOrigin);
        };
    }

    /** True when saving must go through the server's flood fill instead of a plain zone upsert. */
    public boolean needsFloodSolve() {
        return kind == Kind.ZONE && shapeType == ShapeType.FLOOD_ROOM && (floodRoom == null || reflood);
    }

    public boolean hasZoneTrigger(ZoneTrigger trigger) {
        return (triggersMask & trigger.bit()) != 0;
    }

    // ---- bindings -----------------------------------------------------------------------------------------------

    public void load(AcousticBinding binding) {
        kind = binding.target() instanceof BindingTarget.Block ? Kind.BLOCK
                : binding.target() instanceof BindingTarget.World ? Kind.WORLD : Kind.ENTITY;
        id = binding.id();
        ownerUuid = binding.ownerUuid();
        ownerName = binding.ownerName();
        label = binding.label();
        target = binding.target();
        if (target instanceof BindingTarget.Entity entity) {
            entityUuid = entity.uuid();
        }
        triggersMask = binding.triggersMask();
        channel = binding.channel();
        priority = binding.priority();
        fadeInMs = binding.fadeInMs();
        fadeOutMs = binding.fadeOutMs();
        spatialMode = binding.spatialMode();
        attenuationDistance = binding.attenuationDistance();
        muteVanillaSound = binding.muteVanillaSound();
        proximityRadius = binding.proximityRadius();
        directivity = binding.directivity();
        falloff = binding.falloff();
        motion = binding.motion();
        doppler = binding.doppler();
        group = binding.group();
        refill(editors, binding.editors());
        loadCue(binding.cue());
        loadConditions(binding.conditions());
    }

    public AcousticBinding toBinding() {
        if (target == null) {
            throw new IllegalStateException("not editing a binding");
        }
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, toCue(), toConditions(),
                channel, priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound,
                proximityRadius, directivity, falloff, motion, doppler, group, editors);
    }

    public boolean hasBindingTrigger(BindingTrigger trigger) {
        return (triggersMask & trigger.bit()) != 0;
    }

    /** The triggers that make sense for what is being edited (the server drops the others). */
    public static int allowedBindingTriggers(Kind kind) {
        return switch (kind) {
            case BLOCK -> BLOCK_TRIGGERS;
            case ENTITY -> ENTITY_TRIGGERS;
            case WORLD -> BindingTrigger.WORLD_MASK;
            case ZONE -> 0;
        };
    }

    public void setTrigger(int bit, boolean on) {
        triggersMask = on ? triggersMask | bit : triggersMask & ~bit;
    }

    public EntityScope entityScope() {
        if (target instanceof BindingTarget.EntityRule rule) {
            return rule.customName() != null ? EntityScope.CUSTOM_NAME : EntityScope.EVERY_OF_TYPE;
        }
        return EntityScope.THIS_MOB;
    }

    /** Whether the mob the Studio was opened on can be the subject of {@code scope}. */
    public boolean canUseScope(EntityScope scope) {
        return switch (scope) {
            case THIS_MOB -> entityUuid != null;
            case EVERY_OF_TYPE -> entityType != null;
            case CUSTOM_NAME -> entityName != null && !entityName.isEmpty();
        };
    }

    /** Points the binding at one mob, at every mob of its type, or at every mob with its custom name. */
    public void setEntityScope(EntityScope scope) {
        if (kind != Kind.ENTITY || !canUseScope(scope)) {
            return;
        }
        target = switch (scope) {
            case THIS_MOB -> new BindingTarget.Entity(entityUuid);
            case EVERY_OF_TYPE -> new BindingTarget.EntityRule(entityType, null);
            case CUSTOM_NAME -> new BindingTarget.EntityRule(null, entityName);
        };
    }

    // ---- conditions ---------------------------------------------------------------------------------------------

    private void loadConditions(Conditions c) {
        time = c.time();
        weather = c.weather();
        maxSkyLight = c.maxSkyLight();
        maxBlockLight = c.maxBlockLight();
        dimension = c.dimension();
        minConditionY = c.minY();
        maxConditionY = c.maxY();
        setBiomes(c.biomes());
        scoreCondition = c.score();
        advancementCondition = c.advancement();
        advancementDone = c.advancement() == null || c.advancementDone();
    }

    public Conditions toConditions() {
        return new Conditions(time, weather, maxSkyLight, maxBlockLight, dimension, minConditionY, maxConditionY,
                biomes).withScore(scoreCondition).withAdvancement(advancementCondition, advancementDone);
    }

    // ---- cue ----------------------------------------------------------------------------------------------------

    public void loadCue(SoundCueProfile cue) {
        cueName = cue.cueName();
        clips.clear();
        clips.addAll(cue.clips());
        selectedClip = Math.max(0, Math.min(clips.size() - 1, selectedClip));
        mode = cue.mode();
        volume = cue.volume();
        basePitch = cue.basePitch();
        pitchVariance = cue.pitchVariance();
        volumeVariance = cue.volumeVariance();
        cooldownTicks = cue.cooldownTicks();
        minGapTicks = cue.minGapTicks();
        maxGapTicks = cue.maxGapTicks();
        analogMapping = cue.analogMapping();
        scatterRadius = cue.scatterRadius();
        tempo = cue.tempo();
        chance = cue.chance();
    }

    public SoundCueProfile toCue() {
        return new SoundCueProfile(cueName, clips, mode, volume, basePitch, pitchVariance, volumeVariance,
                cooldownTicks, minGapTicks, maxGapTicks, analogMapping, scatterRadius, tempo, chance);
    }

    public CueClip clip() {
        return clips.get(selectedClip);
    }

    /** Replaces the selected clip's sound, starting from the whole file. */
    public void setSelectedSource(AudioSourceRef source) {
        CueClip old = clips.get(selectedClip);
        clips.set(selectedClip, new CueClip(source, ClipRange.FULL, old.layer(), old.delayTicks()));
    }

    public void setSelectedClip(CueClip clip) {
        clips.set(selectedClip, clip);
    }

    /** Sets when the selected clip is audible in a LAYERED cue (other modes ignore it). */
    public void setSelectedLayer(LayerRule layer) {
        clips.set(selectedClip, clips.get(selectedClip).withLayer(layer));
    }

    /** Stores the clipper's handles into the selected clip. */
    public void setSelectedRange(ClipRange range) {
        CueClip current = clips.get(selectedClip);
        if (!current.range().equals(range)) {
            clips.set(selectedClip, current.withRange(range));
        }
    }

    /**
     * Adds {@code source} as a new clip after the selected one and selects it; false when the cue is full for its
     * mode (a layered cue holds {@link SoundCueProfile#MAX_LAYERS} clips).
     */
    public boolean addClip(AudioSourceRef source) {
        int at = Playlist.insertAfter(clips, selectedClip, new CueClip(source, ClipRange.FULL),
                Playlist.clipCap(mode));
        if (at < 0) {
            return false;
        }
        selectedClip = at;
        return true;
    }

    public void removeSelectedClip() {
        selectedClip = Playlist.remove(clips, selectedClip);
    }

    public void moveSelectedClip(int delta) {
        selectedClip = Playlist.move(clips, selectedClip, delta);
    }

    // ---- snapshots (undo) ---------------------------------------------------------------------------------------

    /** A separate draft equal to this one. */
    public InspectorState copy() {
        InspectorState c = new InspectorState();
        c.copyFrom(this);
        return c;
    }

    /**
     * Makes this draft equal to {@code o}. Allocates nothing (the lists are refilled in place), so a snapshot can
     * follow a slider drag tick by tick. Every field must be listed here and in {@link #sameAs}: the tests go through
     * the fields by reflection and fail for one that is missing.
     */
    public void copyFrom(InspectorState o) {
        kind = o.kind;
        id = o.id;
        ownerUuid = o.ownerUuid;
        ownerName = o.ownerName;
        label = o.label;
        shapeType = o.shapeType;
        minX = o.minX;
        minY = o.minY;
        minZ = o.minZ;
        maxX = o.maxX;
        maxY = o.maxY;
        maxZ = o.maxZ;
        centerX = o.centerX;
        centerY = o.centerY;
        centerZ = o.centerZ;
        radius = o.radius;
        bottomY = o.bottomY;
        topY = o.topY;
        floodRoom = o.floodRoom;
        floodOrigin = o.floodOrigin;
        reflood = o.reflood;
        channel = o.channel;
        priority = o.priority;
        fadeInMs = o.fadeInMs;
        fadeOutMs = o.fadeOutMs;
        spatialMode = o.spatialMode;
        attenuationDistance = o.attenuationDistance;
        muteVanillaSound = o.muteVanillaSound;
        triggersMask = o.triggersMask;
        suppressVanillaMusic = o.suppressVanillaMusic;
        silenceZone = o.silenceZone;
        silencedCategoriesMask = o.silencedCategoriesMask;
        occlusion = o.occlusion;
        reverbPreset = o.reverbPreset;
        reverbMix = o.reverbMix;
        falloff = o.falloff;
        echo = o.echo;
        toneFilter = o.toneFilter;
        filterAmount = o.filterAmount;
        syncedStart = o.syncedStart;
        syncAnchorTick = o.syncAnchorTick;
        motion = o.motion;
        doppler = o.doppler;
        group = o.group;
        refill(editors, o.editors);
        target = o.target;
        proximityRadius = o.proximityRadius;
        directivity = o.directivity;
        entityUuid = o.entityUuid;
        entityType = o.entityType;
        entityName = o.entityName;
        time = o.time;
        weather = o.weather;
        maxSkyLight = o.maxSkyLight;
        maxBlockLight = o.maxBlockLight;
        dimension = o.dimension;
        minConditionY = o.minConditionY;
        maxConditionY = o.maxConditionY;
        refill(biomes, o.biomes);
        scoreCondition = o.scoreCondition;
        advancementCondition = o.advancementCondition;
        advancementDone = o.advancementDone;
        cueName = o.cueName;
        refill(clips, o.clips);
        selectedClip = o.selectedClip;
        mode = o.mode;
        volume = o.volume;
        basePitch = o.basePitch;
        pitchVariance = o.pitchVariance;
        volumeVariance = o.volumeVariance;
        cooldownTicks = o.cooldownTicks;
        minGapTicks = o.minGapTicks;
        maxGapTicks = o.maxGapTicks;
        analogMapping = o.analogMapping;
        scatterRadius = o.scatterRadius;
        tempo = o.tempo;
        chance = o.chance;
    }

    private static <T> void refill(List<T> into, List<T> from) {
        if (into == from) {
            return;
        }
        into.clear();
        for (int i = 0; i < from.size(); i++) {
            into.add(from.get(i));
        }
    }

    /** True if every field equals {@code o}'s. Allocation-free. */
    public boolean sameAs(InspectorState o) {
        return kind == o.kind && id.equals(o.id) && ownerUuid.equals(o.ownerUuid) && ownerName.equals(o.ownerName)
                && label.equals(o.label) && shapeType == o.shapeType
                && minX == o.minX && minY == o.minY && minZ == o.minZ
                && maxX == o.maxX && maxY == o.maxY && maxZ == o.maxZ
                && Double.compare(centerX, o.centerX) == 0 && Double.compare(centerY, o.centerY) == 0
                && Double.compare(centerZ, o.centerZ) == 0 && Float.compare(radius, o.radius) == 0
                && Float.compare(bottomY, o.bottomY) == 0 && Float.compare(topY, o.topY) == 0
                // A solved room is only ever replaced by another one: the same room is the same object.
                && floodRoom == o.floodRoom && floodOrigin.equals(o.floodOrigin) && reflood == o.reflood
                && channel == o.channel && priority == o.priority && fadeInMs == o.fadeInMs
                && fadeOutMs == o.fadeOutMs && spatialMode == o.spatialMode
                && Float.compare(attenuationDistance, o.attenuationDistance) == 0
                && muteVanillaSound == o.muteVanillaSound && triggersMask == o.triggersMask
                && suppressVanillaMusic == o.suppressVanillaMusic && silenceZone == o.silenceZone
                && silencedCategoriesMask == o.silencedCategoriesMask && occlusion == o.occlusion
                && reverbPreset == o.reverbPreset && Float.compare(reverbMix, o.reverbMix) == 0
                && falloff == o.falloff && echo.equals(o.echo) && toneFilter == o.toneFilter
                && Float.compare(filterAmount, o.filterAmount) == 0 && syncedStart == o.syncedStart
                && syncAnchorTick == o.syncAnchorTick && motion.equals(o.motion) && Float.compare(doppler, o.doppler) == 0
                && group.equals(o.group) && sameList(editors, o.editors) && Objects.equals(target, o.target)
                && Float.compare(proximityRadius, o.proximityRadius) == 0 && directivity.equals(o.directivity)
                && Objects.equals(entityUuid, o.entityUuid) && Objects.equals(entityType, o.entityType)
                && Objects.equals(entityName, o.entityName) && time == o.time && weather == o.weather
                && maxSkyLight == o.maxSkyLight && maxBlockLight == o.maxBlockLight
                && Objects.equals(dimension, o.dimension) && minConditionY == o.minConditionY
                && maxConditionY == o.maxConditionY && sameList(biomes, o.biomes)
                && Objects.equals(scoreCondition, o.scoreCondition)
                && Objects.equals(advancementCondition, o.advancementCondition)
                && advancementDone == o.advancementDone && cueName.equals(o.cueName) && sameList(clips, o.clips)
                && selectedClip == o.selectedClip && mode == o.mode && Float.compare(volume, o.volume) == 0
                && Float.compare(basePitch, o.basePitch) == 0 && Float.compare(pitchVariance, o.pitchVariance) == 0
                && Float.compare(volumeVariance, o.volumeVariance) == 0 && cooldownTicks == o.cooldownTicks
                && minGapTicks == o.minGapTicks && maxGapTicks == o.maxGapTicks && analogMapping == o.analogMapping
                && Float.compare(scatterRadius, o.scatterRadius) == 0 && tempo.equals(o.tempo)
                && Float.compare(chance, o.chance) == 0;
    }

    private static <T> boolean sameList(List<T> a, List<T> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            // Clips are records over more records: unchanged ones are the same objects, so compare by identity first.
            if (a.get(i) != b.get(i) && !a.get(i).equals(b.get(i))) {
                return false;
            }
        }
        return true;
    }

    // ---- wave J data --------------------------------------------------------------------------------------------

    /** The amount a tone filter starts at when it is picked while the amount is 0, so the choice is audible. */
    public static final float DEFAULT_FILTER_AMOUNT = 0.5f;
    /** The radius a new world area starts with. */
    public static final int DEFAULT_WORLD_RADIUS = 32;

    /** Which value of the zone's {@link Echo} a slider edits. */
    public enum EchoField { DELAY, LR_DELAY, DAMPING, FEEDBACK, SPREAD, MIX }

    /** Chooses the zone's tone filter; picking one while the amount is 0 starts it at half. */
    public void setToneFilter(ToneFilter filter) {
        toneFilter = filter;
        if (filter != ToneFilter.NONE && filterAmount <= 0f) {
            filterAmount = DEFAULT_FILTER_AMOUNT;
        }
    }

    public float echoValue(EchoField field) {
        return switch (field) {
            case DELAY -> echo.delay();
            case LR_DELAY -> echo.lrDelay();
            case DAMPING -> echo.damping();
            case FEEDBACK -> echo.feedback();
            case SPREAD -> echo.spread();
            case MIX -> echo.mix();
        };
    }

    /** Sets one value of the zone's echo, kept within the EFX range the server would clamp it to. */
    public void setEcho(EchoField field, float value) {
        Echo e = echo;
        echo = new Echo(field == EchoField.DELAY ? value : e.delay(), field == EchoField.LR_DELAY ? value : e.lrDelay(),
                field == EchoField.DAMPING ? value : e.damping(), field == EchoField.FEEDBACK ? value : e.feedback(),
                field == EchoField.SPREAD ? value : e.spread(), field == EchoField.MIX ? value : e.mix()).sanitized();
    }

    /** Stores the group as the server would: lower case, spaces as underscores, other characters dropped. */
    public void setGroup(String typed) {
        group = GroupState.sanitizeName(typed.strip());
    }

    /** The target of a world-event binding; null while something else is edited. */
    @Nullable
    public BindingTarget.World worldTarget() {
        return target instanceof BindingTarget.World world ? world : null;
    }

    /**
     * Switches a world binding between the whole dimension and an area. A new area is centred on {@code here} with
     * {@link #DEFAULT_WORLD_RADIUS}; the advancement filter is kept.
     */
    public void setWorldArea(boolean area, BlockPos here) {
        BindingTarget.World world = worldTarget();
        if (world == null || area != world.isDimensionWide()) {
            return;
        }
        target = area ? new BindingTarget.World(here.asLong(), DEFAULT_WORLD_RADIUS, world.advancement())
                : new BindingTarget.World(0L, 0, world.advancement());
    }

    /** Moves a world binding's area; nothing happens for a dimension-wide one. */
    public void setWorldCenter(int x, int y, int z) {
        BindingTarget.World world = worldTarget();
        if (world != null && !world.isDimensionWide()) {
            target = new BindingTarget.World(BlockPos.asLong(x, y, z), world.radius(), world.advancement());
        }
    }

    /** Sets a world area's radius, kept in 1..{@link BindingTarget#MAX_WORLD_RADIUS}. */
    public void setWorldRadius(int radius) {
        BindingTarget.World world = worldTarget();
        if (world != null && !world.isDimensionWide()) {
            target = new BindingTarget.World(world.center(),
                    Math.max(1, Math.min(BindingTarget.MAX_WORLD_RADIUS, radius)), world.advancement());
        }
    }

    /** The one advancement an ADVANCEMENT_EARNED world binding listens for; null for any. */
    public void setWorldAdvancement(@Nullable ResourceLocation advancement) {
        BindingTarget.World world = worldTarget();
        if (world != null) {
            target = new BindingTarget.World(world.center(), world.radius(), advancement);
        }
    }

    // ---- wave I data --------------------------------------------------------------------------------------------

    /** Replaces the biome list (at most {@link Conditions#MAX_BIOMES} entries are kept). */
    public void setBiomes(List<String> entries) {
        biomes.clear();
        for (int i = 0; i < entries.size() && i < Conditions.MAX_BIOMES; i++) {
            biomes.add(entries.get(i));
        }
    }

    /** Sets how long the selected clip of a SEQUENCE waits (ticks, kept in 0..{@link CueClip#MAX_DELAY_TICKS}). */
    public void setSelectedDelay(int ticks) {
        int clamped = Math.max(0, Math.min(CueClip.MAX_DELAY_TICKS, ticks));
        CueClip current = clips.get(selectedClip);
        if (current.delayTicks() != clamped) {
            clips.set(selectedClip, current.withDelayTicks(clamped));
        }
    }

    /**
     * Sets the tempo of a LAYERED cue: 0 (or less) switches the grid off, anything else is kept within
     * {@link Tempo#MIN_BPM}..{@link Tempo#MAX_BPM}.
     */
    public void setTempoBpm(float bpm) {
        float b = bpm <= 0f ? 0f : Math.max(Tempo.MIN_BPM, Math.min(Tempo.MAX_BPM, bpm));
        tempo = new Tempo(b, tempo.beatsPerBar(), tempo.quantize());
    }

    /** Switches the score condition on (any score of {@code objective} counts until a range is set) or off. */
    public void setScoreEnabled(boolean on, String objective) {
        if (!on) {
            scoreCondition = null;
        } else if (scoreCondition == null) {
            scoreCondition = new ScoreCondition(objective, "", Integer.MIN_VALUE, Integer.MAX_VALUE);
        }
    }

    /** Sets the cone's inner angle and keeps the outer angle at least as wide, as the server would. */
    public void setConeInner(float inner) {
        Directivity d = directivity;
        directivity = new Directivity(d.enabled(), d.followFacing(), d.yaw(), d.pitch(), inner,
                Math.max(inner, d.outerAngle()), d.outerGain());
    }

    /** Sets the cone's outer angle and keeps the inner angle no wider. */
    public void setConeOuter(float outer) {
        Directivity d = directivity;
        directivity = new Directivity(d.enabled(), d.followFacing(), d.yaw(), d.pitch(),
                Math.min(d.innerAngle(), outer), outer, d.outerGain());
    }

    /**
     * Switches the cone on or off. A cone that was never set up (both angles 360) starts as a 90 degree beam inside
     * a 180 degree falloff with a quarter of the volume behind, so switching it on is audible at once.
     */
    public void setDirectivityEnabled(boolean on) {
        Directivity d = directivity;
        if (on && d.innerAngle() >= 360f && d.outerAngle() >= 360f) {
            directivity = new Directivity(true, d.followFacing(), d.yaw(), d.pitch(), 90f, 180f, 0.25f);
        } else {
            directivity = new Directivity(on, d.followFacing(), d.yaw(), d.pitch(), d.innerAngle(), d.outerAngle(),
                    d.outerGain());
        }
    }
}
