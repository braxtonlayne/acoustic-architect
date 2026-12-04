package net.acousticarchitect.client.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.zone.Channel;
import org.junit.jupiter.api.Test;

class MutesTest {
    private static final UUID A = PlannerFixtures.OWNER_A;
    private static final UUID B = UUID.fromString("0000000b-0000-0000-0000-00000000000b");
    private static final UUID Z1 = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final UUID Z2 = UUID.fromString("00000000-0000-0000-0000-0000000000f2");

    private static CueSource zoneOf(UUID owner) {
        return PlannerFixtures.zone(1, owner, Channel.MUSIC, 10, PlannerFixtures.cue(PlaybackMode.LOOP, 1, 0, 0, 0), 4,
                0, 0, false);
    }

    @Test
    void unmuteCreatorRemovesOnlyThatCreator() {
        Mutes mutes = new Mutes();
        mutes.muteCreator(A);
        mutes.muteCreator(B);
        assertTrue(mutes.unmuteCreator(A));
        assertFalse(mutes.isCreatorMuted(A));
        assertTrue(mutes.isCreatorMuted(B));
        assertEquals(1, mutes.creatorCount());
        assertFalse(mutes.unmuteCreator(A), "already unmuted");
    }

    @Test
    void unmuteZoneRemovesOnlyThatZone() {
        Mutes mutes = new Mutes();
        mutes.muteZone(Z1);
        mutes.muteZone(Z2);
        assertTrue(mutes.unmuteZone(Z2));
        assertTrue(mutes.isZoneMuted(Z1));
        assertFalse(mutes.isZoneMuted(Z2));
        assertEquals(1, mutes.zoneCount());
        assertFalse(mutes.unmuteZone(Z2));
    }

    @Test
    void creatorsAndZonesAreSeparateLists() {
        Mutes mutes = new Mutes();
        mutes.muteCreator(A);
        assertFalse(mutes.unmuteZone(A), "A is muted as a creator, not as a zone");
        assertTrue(mutes.isCreatorMuted(A));
    }

    @Test
    void anUnmutedCreatorsSoundsAreHeardAgain() {
        Mutes mutes = new Mutes();
        CueSource src = zoneOf(A);
        assertFalse(mutes.isMuted(src));
        mutes.muteCreator(A);
        assertTrue(mutes.isMuted(src));
        mutes.unmuteCreator(A);
        assertFalse(mutes.isMuted(src));
        mutes.muteZone(src.id());
        assertTrue(mutes.isMuted(src));
        mutes.unmuteZone(src.id());
        assertFalse(mutes.isMuted(src));
    }

    @Test
    void aSoundMutedBothWaysStaysMutedUntilBothAreLifted() {
        Mutes mutes = new Mutes();
        CueSource src = zoneOf(A);
        mutes.muteCreator(A);
        mutes.muteZone(src.id());
        mutes.unmuteCreator(A);
        assertTrue(mutes.isMuted(src), "still muted as a zone");
        mutes.unmuteZone(src.id());
        assertFalse(mutes.isMuted(src));
    }

    @Test
    void withoutDropsEverySpellingOfTheIdAndKeepsTheRestInOrder() {
        List<String> list = List.of(B.toString(), A.toString(), "junk", A.toString().toUpperCase(), Z1.toString());
        assertEquals(List.of(B.toString(), "junk", Z1.toString()), Mutes.without(list, A));
        assertEquals(list, Mutes.without(list, Z2), "an id that is not listed changes nothing");
        assertEquals(List.of(), Mutes.without(List.of(), A));
    }

    @Test
    void theListWithoutAnIdLoadsBackWithoutIt() {
        Mutes mutes = new Mutes();
        List<String> creators = List.of(A.toString(), B.toString());
        mutes.load(Mutes.without(creators, A), List.of(Z1.toString()));
        assertFalse(mutes.isCreatorMuted(A));
        assertTrue(mutes.isCreatorMuted(B));
        assertTrue(mutes.isZoneMuted(Z1));
    }

    @Test
    void parseAcceptsUuidsOnly() {
        assertEquals(A, Mutes.parse(A.toString()));
        assertEquals(A, Mutes.parse(A.toString().toUpperCase()));
        assertNull(Mutes.parse("junk"));
        assertNull(Mutes.parse(""));
        assertNull(Mutes.parse(null));
    }
}
