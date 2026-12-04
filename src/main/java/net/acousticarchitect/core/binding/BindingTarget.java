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

/** What a binding is attached to: a block position, one entity, or every entity matching a rule. */
public sealed interface BindingTarget permits BindingTarget.Block, BindingTarget.Entity, BindingTarget.EntityRule {
    int MAX_CUSTOM_NAME = 48;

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
}
