package net.acousticarchitect.core;

import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Entity type to registry id without allocating: the registry lookup itself allocates on every call (measured at 32
 * to 48 bytes), and entity rules are matched on every hurt/death event and in the client's proximity scan. Each type
 * is looked up once; later calls are one map read. Safe to call from the server and client threads.
 */
public final class EntityTypeIds {
    private static final ConcurrentHashMap<EntityType<?>, ResourceLocation> IDS = new ConcurrentHashMap<>(256);

    private EntityTypeIds() {
    }

    @Nullable
    public static ResourceLocation of(EntityType<?> type) {
        ResourceLocation id = IDS.get(type);
        if (id == null) {
            id = ForgeRegistries.ENTITY_TYPES.getKey(type);
            if (id != null) {
                IDS.put(type, id);
            }
        }
        return id;
    }
}
