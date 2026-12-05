package net.acousticarchitect.core.binding;

import io.netty.handler.codec.DecoderException;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

/**
 * What a binding is attached to: a block position, one entity, every entity matching a rule, or a world event.
 *
 * <p>Storage and sync: block bindings live in their chunk column; every other kind (entity, entity rule, world) is
 * dimension-wide data kept in {@code BindingIndex} and sent to every player of the dimension.
 */
public sealed interface BindingTarget
        permits BindingTarget.Block, BindingTarget.Entity, BindingTarget.EntityRule, BindingTarget.World {
    int MAX_CUSTOM_NAME = 48;
    /** Largest world-target radius in blocks. */
    int MAX_WORLD_RADIUS = 512;

    void write(FriendlyByteBuf buf);

    CompoundTag save();

    BindingTarget sanitized();

    static BindingTarget read(FriendlyByteBuf buf) {
        int kind = buf.readUnsignedByte();
        return switch (kind) {
            case 0 -> new Block(buf.readLong());
            case 1 -> new Entity(buf.readUUID());
            case 2 -> {
                ResourceLocation type = CoreCodec.readNullableId(buf);
                String name = buf.readBoolean() ? buf.readUtf(MAX_CUSTOM_NAME) : null;
                try {
                    yield new EntityRule(type, name);
                } catch (IllegalArgumentException e) {
                    throw new DecoderException(e.getMessage(), e);
                }
            }
            case 3 -> {
                long center = buf.readLong();
                int radius = buf.readVarInt();
                ResourceLocation advancement = CoreCodec.readNullableId(buf);
                yield new World(center, radius, advancement);
            }
            default -> throw new DecoderException("Unknown binding target kind " + kind);
        };
    }

    static BindingTarget load(CompoundTag tag) {
        String kind = tag.getString("kind");
        return switch (kind) {
            case "block" -> new Block(tag.getLong("pos"));
            case "entity" -> new Entity(CoreCodec.loadUuid(tag, "uuid"));
            case "rule" -> new EntityRule(tag.contains("type") ? CoreCodec.parseId(tag.getString("type")) : null,
                    tag.contains("name") ? tag.getString("name") : null);
            case "world" -> new World(tag.getLong("center"), tag.getInt("radius"),
                    tag.contains("advancement") ? CoreCodec.parseId(tag.getString("advancement")) : null);
            default -> throw new IllegalArgumentException("Unknown binding target kind '" + kind + "'");
        };
    }

    /** A block position stored as {@link BlockPos#asLong()}. */
    record Block(long pos) implements BindingTarget {
        public int x() {
            return BlockPos.getX(pos);
        }

        public int y() {
            return BlockPos.getY(pos);
        }

        public int z() {
            return BlockPos.getZ(pos);
        }

        /** Key of the chunk column containing this block, as {@code ChunkPos.asLong}. */
        public long chunkKey() {
            return ChunkPos.asLong(x() >> 4, z() >> 4);
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(0);
            buf.writeLong(pos);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", "block");
            tag.putLong("pos", pos);
            return tag;
        }

        @Override
        public Block sanitized() {
            return this;
        }
    }

    /** One specific entity. */
    record Entity(UUID uuid) implements BindingTarget {
        public Entity {
            Objects.requireNonNull(uuid, "uuid");
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(1);
            buf.writeUUID(uuid);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", "entity");
            tag.putUUID("uuid", uuid);
            return tag;
        }

        @Override
        public Entity sanitized() {
            return this;
        }
    }

    /** Every entity of a type and/or with a custom name; at least one must be set. */
    record EntityRule(@Nullable ResourceLocation entityType, @Nullable String customName) implements BindingTarget {
        public EntityRule {
            if (entityType == null && customName == null) {
                throw new IllegalArgumentException("An entity rule needs a type or a custom name");
            }
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(2);
            CoreCodec.writeNullableId(buf, entityType);
            buf.writeBoolean(customName != null);
            if (customName != null) {
                buf.writeUtf(customName, MAX_CUSTOM_NAME);
            }
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", "rule");
            if (entityType != null) {
                tag.putString("type", entityType.toString());
            }
            if (customName != null) {
                tag.putString("name", customName);
            }
            return tag;
        }

        @Override
        public EntityRule sanitized() {
            return customName == null ? this
                    : new EntityRule(entityType, CoreCodec.truncate(customName, MAX_CUSTOM_NAME));
        }
    }

    /**
     * A world event (raid, thunder, player death or respawn, night skipped, advancement earned) near a point.
     *
     * @param center      a {@link BlockPos#asLong()}; only used when {@code radius > 0}
     * @param radius      blocks around {@code center} the event must happen in; 0 is the whole dimension, else
     *                    1..{@link #MAX_WORLD_RADIUS}
     * @param advancement only for {@link BindingTrigger#ADVANCEMENT_EARNED}: the one advancement that counts, or null
     *                    for any advancement (cleared by {@link AcousticBinding#sanitized()} when the binding has no
     *                    such trigger)
     */
    record World(long center, int radius, @Nullable ResourceLocation advancement) implements BindingTarget {
        /** A world target that matches any advancement. */
        public World(long center, int radius) {
            this(center, radius, null);
        }

        /** The whole dimension. */
        public static World dimensionWide() {
            return new World(0L, 0, null);
        }

        public int x() {
            return BlockPos.getX(center);
        }

        public int y() {
            return BlockPos.getY(center);
        }

        public int z() {
            return BlockPos.getZ(center);
        }

        public boolean isDimensionWide() {
            return radius <= 0;
        }

        /** True if (px, py, pz) is inside the area (always for a dimension-wide target). Allocation-free. */
        public boolean covers(double px, double py, double pz) {
            if (radius <= 0) {
                return true;
            }
            double dx = px - (x() + 0.5);
            double dy = py - (y() + 0.5);
            double dz = pz - (z() + 0.5);
            return dx * dx + dy * dy + dz * dz <= (double) radius * radius;
        }

        /** True if the advancement filter lets {@code earned} through (no filter lets everything through). */
        public boolean acceptsAdvancement(ResourceLocation earned) {
            return advancement == null || advancement.equals(earned);
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeByte(3);
            buf.writeLong(center);
            buf.writeVarInt(radius);
            CoreCodec.writeNullableId(buf, advancement);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", "world");
            tag.putLong("center", center);
            tag.putInt("radius", radius);
            if (advancement != null) {
                tag.putString("advancement", advancement.toString());
            }
            return tag;
        }

        @Override
        public World sanitized() {
            int r = CoreCodec.clamp(radius, 0, MAX_WORLD_RADIUS);
            return r == radius ? this : new World(center, r, advancement);
        }

        /** Copy without the advancement filter. */
        public World withoutAdvancement() {
            return advancement == null ? this : new World(center, radius, null);
        }
    }
}
