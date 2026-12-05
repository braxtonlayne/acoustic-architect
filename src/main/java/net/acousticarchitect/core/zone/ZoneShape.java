package net.acousticarchitect.core.zone;

import io.netty.handler.codec.DecoderException;
import java.util.Arrays;
import java.util.Objects;
import net.acousticarchitect.core.CoreCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Geometry of a zone. {@code contains} is zero-allocation. The integer bounds are the inclusive block coordinates of
 * the box enclosing the shape.
 */
public sealed interface ZoneShape permits ZoneShape.Box, ZoneShape.Sphere, ZoneShape.Cylinder, ZoneShape.FloodRoom {
    int MAX_COORD = 30_000_000;
    int MAX_Y = 2048;
    float MIN_RADIUS = 0.5f;
    float MAX_RADIUS = 256f;

    ShapeType type();

    boolean contains(double x, double y, double z);

    int minX();

    int minY();

    int minZ();

    int maxX();

    int maxY();

    int maxZ();

    /** Approximate number of blocks the shape covers (used for the max zone volume limit). */
    long volumeBlocks();

    /** Copy with all values clamped to legal ranges. */
    ZoneShape sanitized();

    /** Writes the type tag followed by the shape body. */
    void write(FriendlyByteBuf buf);

    /** Saves the shape including its type tag. */
    CompoundTag save();

    static void write(FriendlyByteBuf buf, ZoneShape shape) {
        shape.write(buf);
    }

    static CompoundTag save(ZoneShape shape) {
        return shape.save();
    }

    static ZoneShape read(FriendlyByteBuf buf) {
        ShapeType type = CoreCodec.readEnum(buf, ShapeType.values());
        return switch (type) {
            case BOX -> new Box(buf.readBlockPos(), buf.readBlockPos());
            case SPHERE -> new Sphere(readVec(buf), buf.readFloat());
            case CYLINDER -> new Cylinder(readVec(buf), buf.readFloat(), buf.readFloat(), buf.readFloat());
            case FLOOD_ROOM -> FloodRoom.read(buf);
        };
    }

    static ZoneShape load(CompoundTag tag) {
        ShapeType type = CoreCodec.loadEnum(tag, "type", ShapeType.values());
        return switch (type) {
            case BOX -> new Box(BlockPos.of(tag.getLong("min")), BlockPos.of(tag.getLong("max")));
            case SPHERE -> new Sphere(loadVec(tag, "center"), tag.getFloat("radius"));
            case CYLINDER -> new Cylinder(loadVec(tag, "center"), tag.getFloat("radius"), tag.getFloat("minY"),
                    tag.getFloat("maxY"));
            case FLOOD_ROOM -> FloodRoom.load(tag);
        };
    }

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    private static void writeVec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static void saveVec(CompoundTag tag, String key, Vec3 v) {
        ListTag list = new ListTag();
        list.add(DoubleTag.valueOf(v.x));
        list.add(DoubleTag.valueOf(v.y));
        list.add(DoubleTag.valueOf(v.z));
        tag.put(key, list);
    }

    private static Vec3 loadVec(CompoundTag tag, String key) {
        ListTag list = tag.getList(key, Tag.TAG_DOUBLE);
        if (list.size() != 3) {
            throw new IllegalArgumentException("Vector '" + key + "' needs 3 components");
        }
        return new Vec3(list.getDouble(0), list.getDouble(1), list.getDouble(2));
    }
    private static Vec3 clampCenter(Vec3 c) {
        return new Vec3(CoreCodec.clamp(c.x, -MAX_COORD, MAX_COORD), CoreCodec.clamp(c.y, -MAX_Y, MAX_Y),
                CoreCodec.clamp(c.z, -MAX_COORD, MAX_COORD));
    }

    /** Axis-aligned box of blocks, inclusive of both corners. */
    record Box(BlockPos min, BlockPos max) implements ZoneShape {
        public Box {
            Objects.requireNonNull(min, "min");
            Objects.requireNonNull(max, "max");
            BlockPos a = min;
            BlockPos b = max;
            min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()),
                    Math.min(a.getZ(), b.getZ()));
            max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()),
                    Math.max(a.getZ(), b.getZ()));
        }

        @Override
        public ShapeType type() {
            return ShapeType.BOX;
        }

        @Override
        public boolean contains(double x, double y, double z) {
            return x >= min.getX() && x < max.getX() + 1.0 && y >= min.getY() && y < max.getY() + 1.0
                    && z >= min.getZ() && z < max.getZ() + 1.0;
        }

        @Override
        public int minX() {
            return min.getX();
        }

        @Override
        public int minY() {
            return min.getY();
        }

        @Override
        public int minZ() {
            return min.getZ();
        }

        @Override
        public int maxX() {
            return max.getX();
        }

        @Override
        public int maxY() {
            return max.getY();
        }

        @Override
        public int maxZ() {
            return max.getZ();
        }

        @Override
        public long volumeBlocks() {
            return (long) (max.getX() - min.getX() + 1) * (max.getY() - min.getY() + 1)
                    * (max.getZ() - min.getZ() + 1);
        }

        @Override
        public Box sanitized() {
            return new Box(clampPos(min), clampPos(max));
        }

        private static BlockPos clampPos(BlockPos p) {
            return new BlockPos(CoreCodec.clamp(p.getX(), -MAX_COORD, MAX_COORD), CoreCodec.clamp(p.getY(), -MAX_Y, MAX_Y),
                    CoreCodec.clamp(p.getZ(), -MAX_COORD, MAX_COORD));
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            CoreCodec.writeEnum(buf, ShapeType.BOX);
            buf.writeBlockPos(min);
            buf.writeBlockPos(max);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            CoreCodec.saveEnum(tag, "type", ShapeType.BOX);
            tag.putLong("min", min.asLong());
            tag.putLong("max", max.asLong());
            return tag;
        }
    }

    /** Sphere around a centre point. */
    record Sphere(Vec3 center, float radius) implements ZoneShape {
        public Sphere {
            Objects.requireNonNull(center, "center");
        }

        @Override
        public ShapeType type() {
            return ShapeType.SPHERE;
        }

        @Override
        public boolean contains(double x, double y, double z) {
            double dx = x - center.x;
            double dy = y - center.y;
            double dz = z - center.z;
            double r = radius;
            return dx * dx + dy * dy + dz * dz <= r * r;
        }

        @Override
        public int minX() {
            return Mth.floor(center.x - radius);
        }

        @Override
        public int minY() {
            return Mth.floor(center.y - radius);
        }

        @Override
        public int minZ() {
            return Mth.floor(center.z - radius);
        }

        @Override
        public int maxX() {
            return Mth.floor(center.x + radius);
        }

        @Override
        public int maxY() {
            return Mth.floor(center.y + radius);
        }

        @Override
        public int maxZ() {
            return Mth.floor(center.z + radius);
        }

        @Override
        public long volumeBlocks() {
            double r = radius;
            return Math.max(1L, Math.round(4.0 / 3.0 * Math.PI * r * r * r));
        }

        @Override
        public Sphere sanitized() {
            return new Sphere(clampCenter(center), CoreCodec.clamp(radius, MIN_RADIUS, MAX_RADIUS));
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            CoreCodec.writeEnum(buf, ShapeType.SPHERE);
            writeVec(buf, center);
            buf.writeFloat(radius);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            CoreCodec.saveEnum(tag, "type", ShapeType.SPHERE);
            saveVec(tag, "center", center);
            tag.putFloat("radius", radius);
            return tag;
        }
    }

    /** Vertical cylinder: radius around the centre's X/Z, between {@code minY} and {@code maxY} (inclusive). */
    record Cylinder(Vec3 center, float radius, float bottomY, float topY) implements ZoneShape {
        public Cylinder {
            Objects.requireNonNull(center, "center");
        }

        @Override
        public ShapeType type() {
            return ShapeType.CYLINDER;
        }

        @Override
        public boolean contains(double x, double y, double z) {
            if (y < bottomY || y > topY) {
                return false;
            }
            double dx = x - center.x;
            double dz = z - center.z;
            double r = radius;
            return dx * dx + dz * dz <= r * r;
        }

        @Override
        public int minX() {
            return Mth.floor(center.x - radius);
        }

        @Override
        public int minY() {
            return Mth.floor(bottomY);
        }

        @Override
        public int minZ() {
            return Mth.floor(center.z - radius);
        }

        @Override
        public int maxX() {
            return Mth.floor(center.x + radius);
        }

        @Override
        public int maxY() {
            return Mth.floor(topY);
        }

        @Override
        public int maxZ() {
            return Mth.floor(center.z + radius);
        }

        @Override
        public long volumeBlocks() {
            double r = radius;
            return Math.max(1L, Math.round(Math.PI * r * r * Math.max(1.0, (double) topY - bottomY)));
        }

        @Override
        public Cylinder sanitized() {
            float lo = CoreCodec.clamp(bottomY, -MAX_Y, MAX_Y - 0.5f);
            float hi = CoreCodec.clamp(topY, lo + 0.5f, MAX_Y);
            return new Cylinder(clampCenter(center), CoreCodec.clamp(radius, MIN_RADIUS, MAX_RADIUS), lo, hi);
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            CoreCodec.writeEnum(buf, ShapeType.CYLINDER);
            writeVec(buf, center);
            buf.writeFloat(radius);
            buf.writeFloat(bottomY);
            buf.writeFloat(topY);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            CoreCodec.saveEnum(tag, "type", ShapeType.CYLINDER);
            saveVec(tag, "center", center);
            tag.putFloat("radius", radius);
            tag.putFloat("minY", bottomY);
            tag.putFloat("maxY", topY);
            return tag;
        }
    }

    /**
     * An irregular enclosed room: a bitset of filled blocks inside a tight bounding box. Bit index of block
     * (x, y, z) is {@code ((y - minY) * sizeZ + (z - minZ)) * sizeX + (x - minX)}. Construction validates the sizes,
     * the bit array length and that {@code blockCount} equals the number of set bits.
     */
    record FloodRoom(BlockPos origin, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, long[] bits,
                     int blockCount) implements ZoneShape {
        /** Maximum number of filled blocks. */
        public static final int MAX_BLOCKS = 4096;
        /** Maximum bounding box volume (bits) of a room. */
        public static final int MAX_BOUNDS_VOLUME = 65536;

        public FloodRoom {
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(bits, "bits");
            int words = wordCount(sizeX, sizeY, sizeZ);
            if (bits.length != words) {
                throw new IllegalArgumentException("Flood room needs " + words + " bit words, got " + bits.length);
            }
            if (Math.abs(minX) > MAX_COORD || Math.abs(minZ) > MAX_COORD || Math.abs(minY) > MAX_Y) {
                throw new IllegalArgumentException("Flood room bounds out of range");
            }
            if (blockCount < 1 || blockCount > MAX_BLOCKS) {
                throw new IllegalArgumentException("Flood room block count " + blockCount + " out of range");
            }
            int set = 0;
            for (long w : bits) {
                set += Long.bitCount(w);
            }
            long volume = (long) sizeX * sizeY * sizeZ;
            int tail = (int) (volume & 63L);
            if (set != blockCount || (tail != 0 && (bits[words - 1] >>> tail) != 0L)) {
                throw new IllegalArgumentException("Flood room bits do not match block count / bounds");
            }
            bits = bits.clone();
        }

        /** Validates the dimensions and returns the required number of 64-bit words. */
        private static int wordCount(int sizeX, int sizeY, int sizeZ) {
            if (sizeX < 1 || sizeY < 1 || sizeZ < 1 || sizeX > MAX_BOUNDS_VOLUME || sizeY > MAX_BOUNDS_VOLUME
                    || sizeZ > MAX_BOUNDS_VOLUME) {
                throw new IllegalArgumentException("Flood room size out of range");
            }
            long volume = (long) sizeX * sizeY * sizeZ;
            if (volume > MAX_BOUNDS_VOLUME) {
                throw new IllegalArgumentException("Flood room bounds volume " + volume + " exceeds " + MAX_BOUNDS_VOLUME);
            }
            return (int) ((volume + 63L) >>> 6);
        }

        /** Defensive copy of the bitset. */
        @Override
        public long[] bits() {
            return bits.clone();
        }

        /** Number of 64-bit words of the bitset; with {@link #bitWord} this reads it without copying. */
        public int bitWords() {
            return bits.length;
        }

        /** Word {@code i} of the bitset (allocation-free, unlike {@link #bits()}). */
        public long bitWord(int i) {
            return bits[i];
        }

        /** True if the block at the given integer coordinates is part of the room. */
        public boolean containsBlock(int x, int y, int z) {
            int rx = x - minX;
            int ry = y - minY;
            int rz = z - minZ;
            if (rx < 0 || ry < 0 || rz < 0 || rx >= sizeX || ry >= sizeY || rz >= sizeZ) {
                return false;
            }
            int index = (ry * sizeZ + rz) * sizeX + rx;
            return (bits[index >>> 6] & (1L << (index & 63))) != 0L;
        }

        @Override
        public ShapeType type() {
            return ShapeType.FLOOD_ROOM;
        }

        @Override
        public boolean contains(double x, double y, double z) {
            return containsBlock(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        }

        @Override
        public int maxX() {
            return minX + sizeX - 1;
        }

        @Override
        public int maxY() {
            return minY + sizeY - 1;
        }

        @Override
        public int maxZ() {
            return minZ + sizeZ - 1;
        }

        @Override
        public long volumeBlocks() {
            return blockCount;
        }

        /** Always valid by construction. */
        @Override
        public FloodRoom sanitized() {
            return this;
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            CoreCodec.writeEnum(buf, ShapeType.FLOOD_ROOM);
            buf.writeBlockPos(origin);
            buf.writeVarInt(minX);
            buf.writeVarInt(minY);
            buf.writeVarInt(minZ);
            buf.writeVarInt(sizeX);
            buf.writeVarInt(sizeY);
            buf.writeVarInt(sizeZ);
            buf.writeVarInt(blockCount);
            buf.writeLongArray(bits);
        }

        private static FloodRoom read(FriendlyByteBuf buf) {
            BlockPos origin = buf.readBlockPos();
            int minX = buf.readVarInt();
            int minY = buf.readVarInt();
            int minZ = buf.readVarInt();
            int sizeX = buf.readVarInt();
            int sizeY = buf.readVarInt();
            int sizeZ = buf.readVarInt();
            int blockCount = buf.readVarInt();
            int words;
            try {
                words = wordCount(sizeX, sizeY, sizeZ);
            } catch (IllegalArgumentException e) {
                throw new DecoderException(e.getMessage(), e);
            }
            int length = buf.readVarInt();
            if (length != words) {
                throw new DecoderException("Flood room bit length " + length + " != expected " + words);
            }
            if (buf.readableBytes() < (long) length * 8L) {
                throw new DecoderException("Flood room bits truncated");
            }
            long[] bits = new long[length];
            for (int i = 0; i < length; i++) {
                bits[i] = buf.readLong();
            }
            return new FloodRoom(origin, minX, minY, minZ, sizeX, sizeY, sizeZ, bits, blockCount);
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            CoreCodec.saveEnum(tag, "type", ShapeType.FLOOD_ROOM);
            tag.putLong("origin", origin.asLong());
            tag.putIntArray("bounds", new int[] {minX, minY, minZ, sizeX, sizeY, sizeZ});
            tag.putInt("count", blockCount);
            tag.put("bits", new LongArrayTag(bits));
            return tag;
        }

        private static FloodRoom load(CompoundTag tag) {
            int[] b = tag.getIntArray("bounds");
            if (b.length != 6) {
                throw new IllegalArgumentException("Flood room bounds need 6 ints");
            }
            if (!tag.contains("bits", Tag.TAG_LONG_ARRAY)) {
                throw new IllegalArgumentException("Flood room bits missing");
            }
            return new FloodRoom(BlockPos.of(tag.getLong("origin")), b[0], b[1], b[2], b[3], b[4], b[5],
                    tag.getLongArray("bits"), tag.getInt("count"));
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof FloodRoom r)) {
                return false;
            }
            return minX == r.minX && minY == r.minY && minZ == r.minZ && sizeX == r.sizeX && sizeY == r.sizeY
                    && sizeZ == r.sizeZ && blockCount == r.blockCount && origin.equals(r.origin)
                    && Arrays.equals(bits, r.bits);
        }

        @Override
        public int hashCode() {
            int h = Objects.hash(origin, minX, minY, minZ, sizeX, sizeY, sizeZ, blockCount);
            return 31 * h + Arrays.hashCode(bits);
        }

        @Override
        public String toString() {
            return "FloodRoom[origin=" + origin + ", min=(" + minX + "," + minY + "," + minZ + "), size=(" + sizeX + ","
                    + sizeY + "," + sizeZ + "), blocks=" + blockCount + "]";
        }
    }
}
