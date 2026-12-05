package net.acousticarchitect.client.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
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
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.Falloff;
import net.acousticarchitect.core.zone.ReverbPreset;
import net.acousticarchitect.core.zone.ShapeType;
import net.acousticarchitect.core.zone.SpatialMode;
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
    public enum Kind { ZONE, BLOCK, ENTITY }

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
    public List<String> biomes = new ArrayList<>();
    /**
     * Score and advancement conditions are set with commands or data packs, not in the Studio; they are kept here
     * so editing a zone or binding does not drop them.
     */
    @Nullable
    public net.acousticarchitect.core.predicate.ScoreCondition scoreCondition;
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
        triggersMask = zone.triggersMask();
        target = null;
        loadCue(zone.cue());
        loadConditions(zone.conditions());
    }

    public AcousticZone toZone() {
        return new AcousticZone(id, ownerUuid, ownerName, label, shape(), channel, priority, fadeInMs, fadeOutMs,
                suppressVanillaMusic, muteVanillaSound, silenceZone, silencedCategoriesMask, spatialMode,
                attenuationDistance, occlusion, triggersMask, toCue(), toConditions(),
                new ZoneAcoustics(reverbPreset, reverbMix), falloff);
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
        kind = binding.target() instanceof BindingTarget.Block ? Kind.BLOCK : Kind.ENTITY;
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
        loadCue(binding.cue());
        loadConditions(binding.conditions());
    }

    public AcousticBinding toBinding() {
        if (target == null) {
            throw new IllegalStateException("not editing a binding");
        }
        return new AcousticBinding(id, ownerUuid, ownerName, label, target, triggersMask, toCue(), toConditions(),
                channel, priority, fadeInMs, fadeOutMs, spatialMode, attenuationDistance, muteVanillaSound,
                proximityRadius, directivity, falloff);
    }

    public boolean hasBindingTrigger(BindingTrigger trigger) {
        return (triggersMask & trigger.bit()) != 0;
    }

    /** The triggers that make sense for what is being edited (the server drops the others). */
    public static int allowedBindingTriggers(Kind kind) {
        return kind == Kind.BLOCK ? BLOCK_TRIGGERS : kind == Kind.ENTITY ? ENTITY_TRIGGERS : 0;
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
        biomes = new ArrayList<>(c.biomes());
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
    }

    public SoundCueProfile toCue() {
        return new SoundCueProfile(cueName, clips, mode, volume, basePitch, pitchVariance, volumeVariance,
                cooldownTicks, minGapTicks, maxGapTicks, analogMapping, scatterRadius, tempo);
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
}
