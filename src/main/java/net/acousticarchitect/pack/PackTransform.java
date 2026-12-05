package net.acousticarchitect.pack;

import java.util.UUID;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Pure position and identity transforms for pack contents. Everything except the changed field goes through the
 * existing {@code with...} copies or {@code save()}/{@code load()}, so fields added to zones and bindings later are
 * carried along without touching this class.
 */
public final class PackTransform {
    private PackTransform() {
    }

    /** The shape moved by (dx, dy, dz) blocks; every position inside it moves, including a flood room's bounds. */
    public static ZoneShape shift(ZoneShape shape, int dx, int dy, int dz) {
        if (shape instanceof ZoneShape.Box box) {
            return new ZoneShape.Box(box.min().offset(dx, dy, dz), box.max().offset(dx, dy, dz));
        }
        if (shape instanceof ZoneShape.Sphere sphere) {
            return new ZoneShape.Sphere(shift(sphere.center(), dx, dy, dz), sphere.radius());
        }
        if (shape instanceof ZoneShape.Cylinder cyl) {
            return new ZoneShape.Cylinder(shift(cyl.center(), dx, dy, dz), cyl.radius(), cyl.bottomY() + dy,
                    cyl.topY() + dy);
        }
        ZoneShape.FloodRoom room = (ZoneShape.FloodRoom) shape;
        return new ZoneShape.FloodRoom(room.origin().offset(dx, dy, dz), room.minX() + dx, room.minY() + dy,
                room.minZ() + dz, room.sizeX(), room.sizeY(), room.sizeZ(), room.bits(), room.blockCount());
    }

    private static Vec3 shift(Vec3 v, int dx, int dy, int dz) {
        return new Vec3(v.x + dx, v.y + dy, v.z + dz);
    }

    public static AcousticZone shift(AcousticZone zone, int dx, int dy, int dz) {
        return zone.withShape(shift(zone.shape(), dx, dy, dz));
    }

    /** The binding moved by (dx, dy, dz): block targets and the centre of an area-limited world target move. */
    public static AcousticBinding shift(AcousticBinding binding, int dx, int dy, int dz) {
        if (binding.target() instanceof BindingTarget.Block block) {
            BlockPos moved = BlockPos.of(block.pos()).offset(dx, dy, dz);
            return binding.withTarget(new BindingTarget.Block(moved.asLong()));
        }
        if (binding.target() instanceof BindingTarget.World world && !world.isDimensionWide()) {
            BlockPos moved = BlockPos.of(world.center()).offset(dx, dy, dz);
            return binding.withTarget(new BindingTarget.World(moved.asLong(), world.radius(), world.advancement()));
        }
        return binding;
    }

    /** True if the binding can be carried to another world: block, entity-rule and world targets, never one entity's uuid. */
    public static boolean isPortable(AcousticBinding binding) {
        return !(binding.target() instanceof BindingTarget.Entity);
    }

    /** Copy with a new id and owner; nothing else changes. */
    public static AcousticZone reidentify(AcousticZone zone, UUID id, UUID owner, String ownerName) {
        var tag = zone.save();
        tag.putUUID("id", id);
        tag.putUUID("owner", owner);
        tag.putString("ownerName", ownerName);
        return AcousticZone.load(tag);
    }

    /** Copy with a new id and owner; nothing else changes. */
    public static AcousticBinding reidentify(AcousticBinding binding, UUID id, UUID owner, String ownerName) {
        var tag = binding.save();
        tag.putUUID("id", id);
        tag.putUUID("owner", owner);
        tag.putString("ownerName", ownerName);
        return AcousticBinding.load(tag);
    }
}
