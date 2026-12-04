package net.acousticarchitect.core.zone;

import javax.annotation.Nullable;

/**
 * The reverb of a zone. {@link #NONE} is dry; {@link #AUTO} picks a concrete preset from the zone's volume (a flood
 * room's filled-block count, i.e. its bitset cardinality; the block volume of other shapes) with
 * {@link #forVolume(long)}; every other constant carries the standard EFX preset values of OpenAL Soft's
 * {@code efx-presets.h} (ROOM, STONEROOM, CONCERTHALL, CAVE, CHAPEL, UNDERWATER).
 */
public enum ReverbPreset {
    NONE(null),
    AUTO(null),
    SMALL_ROOM(new ReverbParams(0.4287f, 1.0f, 0.3162f, 0.5929f, 1.0f, 0.40f, 0.83f, 1.0f, 0.1503f, 0.002f,
            1.0629f, 0.003f, 0.25f, 0.0f, 0.25f, 0.0f, 0.9943f, 5000f, 250f, 0.0f, true)),
    STONE_ROOM(new ReverbParams(1.0f, 1.0f, 0.3162f, 0.7079f, 1.0f, 2.31f, 0.64f, 1.0f, 0.4411f, 0.012f,
            1.1003f, 0.017f, 0.25f, 0.0f, 0.25f, 0.0f, 0.9943f, 5000f, 250f, 0.0f, true)),
    HALL(new ReverbParams(1.0f, 1.0f, 0.3162f, 0.5623f, 1.0f, 3.92f, 0.70f, 1.0f, 0.2427f, 0.020f,
            0.9977f, 0.029f, 0.25f, 0.0f, 0.25f, 0.0f, 0.9943f, 5000f, 250f, 0.0f, true)),
    CAVE(new ReverbParams(1.0f, 1.0f, 0.3162f, 1.0f, 1.0f, 2.91f, 1.30f, 1.0f, 0.5f, 0.015f,
            0.7063f, 0.022f, 0.25f, 0.0f, 0.25f, 0.0f, 0.9943f, 5000f, 250f, 0.0f, false)),
    CHAPEL(new ReverbParams(1.0f, 0.84f, 0.3162f, 0.5623f, 1.0f, 4.62f, 0.64f, 1.0f, 0.4467f, 0.032f,
            0.7943f, 0.049f, 0.25f, 0.0f, 0.25f, 0.11f, 0.9943f, 5000f, 250f, 0.0f, true)),
    UNDERWATER(new ReverbParams(0.3645f, 1.0f, 0.3162f, 0.01f, 1.0f, 1.49f, 0.10f, 1.0f, 0.5963f, 0.007f,
            7.0795f, 0.011f, 0.25f, 0.0f, 1.18f, 0.348f, 0.9943f, 5000f, 250f, 0.0f, true));

    /** AUTO: rooms up to this many blocks are a {@link #SMALL_ROOM}. */
    public static final long AUTO_SMALL_MAX = 128L;
    /** AUTO: rooms up to this many blocks are a {@link #STONE_ROOM}. */
    public static final long AUTO_STONE_MAX = 1024L;
    /** AUTO: rooms up to this many blocks (a full flood room) are a {@link #HALL}; larger shapes a {@link #CHAPEL}. */
    public static final long AUTO_HALL_MAX = 4096L;

    private static final ReverbPreset[] VALUES = values();

    @Nullable
    private final ReverbParams params;

    ReverbPreset(@Nullable ReverbParams params) {
        this.params = params;
    }

    /** The EFX parameters; null for {@link #NONE} and {@link #AUTO}. */
    @Nullable
    public ReverbParams params() {
        return params;
    }

    /** True for a preset with parameters (not NONE or AUTO). */
    public boolean isConcrete() {
        return params != null;
    }

    /** The preset AUTO picks for an enclosed volume of {@code blocks} blocks. Pure, O(1). */
    public static ReverbPreset forVolume(long blocks) {
        if (blocks <= AUTO_SMALL_MAX) {
            return SMALL_ROOM;
        }
        if (blocks <= AUTO_STONE_MAX) {
            return STONE_ROOM;
        }
        return blocks <= AUTO_HALL_MAX ? HALL : CHAPEL;
    }

    /** The preset with this ordinal, or NONE when it is out of range. */
    public static ReverbPreset byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : NONE;
    }
}
