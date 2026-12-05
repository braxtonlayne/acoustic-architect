package net.acousticarchitect.client.screen;

import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/**
 * What the Studio was opened on.
 *
 * @param mode        which editor: the library alone, a zone, a block binding, an entity binding or a world-event
 *                    binding
 * @param zone        the zone being edited or the new zone's starting values ({@link Mode#ZONE})
 * @param binding     the binding being edited or the new binding's starting values (block, entity and world modes)
 * @param isNew       true when {@code zone}/{@code binding} does not exist on the server yet
 * @param subject     what is being edited, for the header ("Oak Door at 12, 64, -3")
 * @param floodOrigin where a Flood Room fill starts: the selection's PosA, else the player's block position
 * @param entityUuid  the clicked mob (entity mode)
 * @param entityType  its type id
 * @param entityName  its custom name, or null when it has none
 */
public record StudioContext(Mode mode, @Nullable AcousticZone zone, @Nullable AcousticBinding binding, boolean isNew,
                            String subject, BlockPos floodOrigin, @Nullable UUID entityUuid,
                            @Nullable ResourceLocation entityType, @Nullable String entityName) {
    public enum Mode { LIBRARY, ZONE, BLOCK, ENTITY, WORLD }

    public static StudioContext library(BlockPos floodOrigin) {
        return new StudioContext(Mode.LIBRARY, null, null, false, "", floodOrigin, null, null, null);
    }

    public static StudioContext zone(AcousticZone zone, boolean isNew, BlockPos floodOrigin) {
        return new StudioContext(Mode.ZONE, zone, null, isNew, "", floodOrigin, null, null, null);
    }

    public static StudioContext block(AcousticBinding binding, boolean isNew, String subject) {
        return new StudioContext(Mode.BLOCK, null, binding, isNew, subject, BlockPos.ZERO, null, null, null);
    }

    public static StudioContext entity(AcousticBinding binding, boolean isNew, String subject, UUID entityUuid,
                                       @Nullable ResourceLocation entityType, @Nullable String entityName) {
        return new StudioContext(Mode.ENTITY, null, binding, isNew, subject, BlockPos.ZERO, entityUuid, entityType,
                entityName);
    }

    /** A binding to world events (raids, thunder, deaths, advancements); {@code binding} has a world target. */
    public static StudioContext world(AcousticBinding binding, boolean isNew, String subject) {
        return new StudioContext(Mode.WORLD, null, binding, isNew, subject, BlockPos.ZERO, null, null, null);
    }
}
