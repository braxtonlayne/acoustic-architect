package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.acousticarchitect.client.screen.StudioEdits.ZoneRoute;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class StudioEditsTest {
    private static final ZoneShape.FloodRoom ROOM = (ZoneShape.FloodRoom) Fixtures.allShapes().get(3);

    private static ZoneShape.FloodRoom room(BlockPos origin, long bits) {
        return new ZoneShape.FloodRoom(origin, ROOM.minX(), ROOM.minY(), ROOM.minZ(), ROOM.sizeX(), ROOM.sizeY(),
                ROOM.sizeZ(), new long[] {bits}, Long.bitCount(bits));
    }

    @Test
    void plainShapesAreSentAsTheyAre() {
        for (int i = 0; i < 3; i++) {
            AcousticZone zone = Fixtures.richZone(Fixtures.allShapes().get(i));
            assertEquals(ZoneRoute.UPSERT, StudioEdits.routeFor(zone, null));
            assertEquals(ZoneRoute.UPSERT, StudioEdits.routeFor(zone, zone.withLabel("now")));
            assertEquals(ZoneRoute.UPSERT, StudioEdits.routeFor(zone, Fixtures.richZone(ROOM)));
        }
    }

    @Test
    void aRoomTheServerLostIsFilledAgain() {
        AcousticZone zone = Fixtures.richZone(ROOM);
        assertEquals(ZoneRoute.REFILL, StudioEdits.routeFor(zone, null));
        assertEquals(ZoneRoute.REFILL, StudioEdits.routeFor(zone, Fixtures.richZone(Fixtures.allShapes().get(0))),
                "the zone is a box now: the server would not take the old room from a client");
    }

    @Test
    void anUnchangedRoomGoesBackWithItsZone() {
        AcousticZone zone = Fixtures.richZone(ROOM);
        assertEquals(ZoneRoute.UPSERT, StudioEdits.routeFor(zone, zone.withLabel("renamed")));
        assertEquals(ZoneRoute.UPSERT, StudioEdits.routeFor(zone,
                zone.withShape(room(ROOM.origin(), 0b1011L))), "an equal room is the same room");
    }

    @Test
    void aRoomFilledDifferentlyFromTheSameBlockIsKept() {
        AcousticZone zone = Fixtures.richZone(ROOM);
        AcousticZone now = zone.withShape(room(ROOM.origin(), 0b0011L));
        assertEquals(ZoneRoute.KEEP_ROOM, StudioEdits.routeFor(zone, now));
    }

    @Test
    void aRoomFilledFromAnotherBlockIsFilledAgain() {
        AcousticZone zone = Fixtures.richZone(ROOM);
        AcousticZone now = zone.withShape(room(ROOM.origin().above(), 0b1011L));
        assertEquals(ZoneRoute.REFILL, StudioEdits.routeFor(zone, now));
    }

    @Test
    void recordsAnswerForTheirIdAndLabel() {
        AcousticZone zone = Fixtures.richZone(ROOM);
        AcousticBinding binding = Fixtures.richBinding(Fixtures.allTargets().get(0));
        assertEquals(zone.id(), StudioEdits.idOf(zone));
        assertEquals("Cave", StudioEdits.labelOf(zone));
        assertEquals(binding.id(), StudioEdits.idOf(binding));
        assertEquals("Door", StudioEdits.labelOf(binding));
    }
}
