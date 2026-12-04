package net.acousticarchitect.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class PackTransformTest {
    @Test
    void shiftThereAndBackRestoresEveryShape() {
        for (ZoneShape shape : Fixtures.allShapes()) {
            ZoneShape moved = PackTransform.shift(shape, 1000, -70, -2500);
            assertNotEquals(shape, moved, shape.type().name());
            assertEquals(shape, PackTransform.shift(moved, -1000, 70, 2500), shape.type().name());
        }
    }

    @Test
    void everyBoundOfEveryShapeMoves() {
        for (ZoneShape shape : Fixtures.allShapes()) {
            ZoneShape moved = PackTransform.shift(shape, 100, 20, -300);
            assertEquals(shape.minX() + 100, moved.minX(), shape.type().name());
            assertEquals(shape.maxX() + 100, moved.maxX(), shape.type().name());
            assertEquals(shape.minY() + 20, moved.minY(), shape.type().name());
            assertEquals(shape.maxY() + 20, moved.maxY(), shape.type().name());
            assertEquals(shape.minZ() - 300, moved.minZ(), shape.type().name());
            assertEquals(shape.maxZ() - 300, moved.maxZ(), shape.type().name());
            assertEquals(shape.volumeBlocks(), moved.volumeBlocks(), shape.type().name());
        }
    }

    @Test
    void containmentMovesWithTheShape() {
        ZoneShape.Sphere sphere = new ZoneShape.Sphere(new net.minecraft.world.phys.Vec3(0.5, 70.5, 0.5), 5f);
        ZoneShape moved = PackTransform.shift(sphere, 200, 0, 200);
        assertTrue(moved.contains(200.5, 70.5, 200.5));
        assertFalse(moved.contains(0.5, 70.5, 0.5));
        ZoneShape.FloodRoom room = (ZoneShape.FloodRoom) Fixtures.allShapes().get(3);
        ZoneShape.FloodRoom movedRoom = (ZoneShape.FloodRoom) PackTransform.shift(room, 50, 10, 60);
        assertTrue(movedRoom.containsBlock(room.minX() + 50, room.minY() + 10, room.minZ() + 60));
        assertEquals(room.blockCount(), movedRoom.blockCount());
    }

    @Test
    void zoneKeepsEverythingButTheShape() {
        AcousticZone zone = Fixtures.richZone(Fixtures.allShapes().get(0));
        AcousticZone moved = PackTransform.shift(zone, 5, 5, 5);
        assertEquals(zone.withShape(moved.shape()), moved);
        assertEquals(zone, PackTransform.shift(moved, -5, -5, -5));
    }

    @Test
    void blockBindingMovesAndOtherTargetsStay() {
        for (BindingTarget target : Fixtures.allTargets()) {
            AcousticBinding binding = Fixtures.richBinding(target);
            AcousticBinding moved = PackTransform.shift(binding, 10, -20, 30);
            if (target instanceof BindingTarget.Block block) {
                BindingTarget.Block m = (BindingTarget.Block) moved.target();
                assertEquals(block.x() + 10, m.x());
                assertEquals(block.y() - 20, m.y());
                assertEquals(block.z() + 30, m.z());
                assertEquals(binding, PackTransform.shift(moved, -10, 20, -30));
            } else {
                assertEquals(binding, moved);
            }
        }
    }

    @Test
    void entityUuidBindingsAreNotPortable() {
        assertFalse(PackTransform.isPortable(Fixtures.richBinding(new BindingTarget.Entity(new UUID(1, 1)))));
        assertTrue(PackTransform.isPortable(Fixtures.richBinding(new BindingTarget.Block(BlockPos.ZERO.asLong()))));
        assertTrue(PackTransform.isPortable(Fixtures.richBinding(Fixtures.allTargets().get(2))));
    }

    @Test
    void reidentifyChangesOnlyIdAndOwner() {
        UUID id = new UUID(7, 7);
        UUID owner = new UUID(8, 8);
        AcousticZone zone = Fixtures.richZone(Fixtures.allShapes().get(1));
        AcousticZone copy = PackTransform.reidentify(zone, id, owner, "Importer");
        assertEquals(id, copy.id());
        assertEquals(owner, copy.ownerUuid());
        assertEquals("Importer", copy.ownerName());
        assertEquals(zone, PackTransform.reidentify(copy, zone.id(), zone.ownerUuid(), zone.ownerName()));
        AcousticBinding binding = Fixtures.richBinding(Fixtures.allTargets().get(0));
        AcousticBinding bcopy = PackTransform.reidentify(binding, id, owner, "Importer");
        assertEquals(id, bcopy.id());
        assertEquals(binding, PackTransform.reidentify(bcopy, binding.id(), binding.ownerUuid(), binding.ownerName()));
    }
}
