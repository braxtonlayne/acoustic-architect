package net.acousticarchitect.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.PlaybackMode;
import org.junit.jupiter.api.Test;

class ZoneRulesTest {
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);

    @Test
    void deathCueIsOnlyStoppedWhenItLoops() {
        assertTrue(ZoneRules.stopsCueWhenEntityDies(PlaybackMode.LOOP));
        assertFalse(ZoneRules.stopsCueWhenEntityDies(PlaybackMode.ONE_SHOT));
        assertFalse(ZoneRules.stopsCueWhenEntityDies(PlaybackMode.ONCE_PER_PLAYER_SESSION));
        assertFalse(ZoneRules.stopsCueWhenEntityDies(PlaybackMode.SHUFFLE_PLAYLIST));
    }

    @Test
    void ownershipAndOps() {
        assertNull(ZoneRules.checkOwnership(null, A, 0));
        assertNull(ZoneRules.checkOwnership(A, A, 0));
        assertEquals(ZoneRules.Denial.NOT_OWNER, ZoneRules.checkOwnership(A, B, 1));
        assertNull(ZoneRules.checkOwnership(A, B, 2));
        assertTrue(ZoneRules.mayModify(A, A, 0));
        assertFalse(ZoneRules.mayModify(A, B, 0));
    }

    @Test
    void volumeLimitExemptsOps() {
        assertNull(ZoneRules.checkVolume(65536, 65536, 0));
        assertEquals(ZoneRules.Denial.TOO_LARGE, ZoneRules.checkVolume(65537, 65536, 0));
        assertNull(ZoneRules.checkVolume(10_000_000, 65536, 2));
    }

    @Test
    void perChunkLimit() {
        assertNull(ZoneRules.checkPerChunk(7, 8));
        assertEquals(ZoneRules.Denial.TOO_MANY_IN_CHUNK, ZoneRules.checkPerChunk(8, 8));
        assertEquals(64, ZoneRules.maxBindingsPerChunk(8));
    }

    @Test
    void customAudioRules() {
        assertNull(ZoneRules.checkCustomAudio(false, false, false));
        assertEquals(ZoneRules.Denial.CUSTOM_AUDIO_DISABLED, ZoneRules.checkCustomAudio(true, false, true));
        assertEquals(ZoneRules.Denial.CUSTOM_AUDIO_MISSING, ZoneRules.checkCustomAudio(true, true, false));
        assertNull(ZoneRules.checkCustomAudio(true, true, true));
    }

    @Test
    void reach() {
        assertNull(ZoneRules.checkReach(64.0 * 64.0));
        assertEquals(ZoneRules.Denial.TOO_FAR, ZoneRules.checkReach(64.0 * 64.0 + 0.01));
    }

    @Test
    void entityRulesNeedOpAndEntityBindingsAreCapped() {
        assertEquals(ZoneRules.Denial.ENTITY_RULE_NEEDS_OP, ZoneRules.checkEntityRule(1));
        assertNull(ZoneRules.checkEntityRule(2));
        assertNull(ZoneRules.checkEntityBindingCount(ZoneRules.MAX_ENTITY_BINDINGS_PER_OWNER - 1, 0));
        assertEquals(ZoneRules.Denial.TOO_MANY_ENTITY_BINDINGS,
                ZoneRules.checkEntityBindingCount(ZoneRules.MAX_ENTITY_BINDINGS_PER_OWNER, 0));
        assertNull(ZoneRules.checkEntityBindingCount(1000, 2));
    }

    @Test
    void triggersAreFilteredByTargetKind() {
        int mixed = BindingTrigger.BLOCK_OPEN.bit() | BindingTrigger.ENTITY_HURT.bit();
        assertEquals(BindingTrigger.BLOCK_OPEN.bit(), ZoneRules.allowedTriggers(mixed, true));
        assertEquals(BindingTrigger.ENTITY_HURT.bit(), ZoneRules.allowedTriggers(mixed, false));
        assertEquals(0, ZoneRules.allowedTriggers(BindingTrigger.ENTITY_DEATH.bit(), true));
    }

    @Test
    void claimSamplingIsBoundedAndCoversTheRange() {
        int cap = ZoneRules.claimColumnCap(65536);
        assertEquals(256, cap);
        assertEquals(1, ZoneRules.claimColumnCap(1));
        assertEquals(ZoneRules.MAX_CLAIM_COLUMNS, ZoneRules.claimColumnCap(Integer.MAX_VALUE));
        assertEquals(10, ZoneRules.probedColumns(10, 256));
        assertEquals(256, ZoneRules.probedColumns(5000, 256));
        assertEquals(3, ZoneRules.sampledColumn(3, 10, 256));
        int last = ZoneRules.sampledColumn(255, 5000, 256);
        assertTrue(last >= 0 && last < 5000);
        assertEquals(0, ZoneRules.sampledColumn(0, 5000, 256));
    }

    @Test
    void distanceToBox() {
        assertEquals(0.0, ZoneRules.distanceSquaredToBlockBox(5, 5, 5, 0, 0, 0, 10, 10, 10));
        assertEquals(4.0, ZoneRules.distanceSquaredToBlockBox(13, 5, 5, 0, 0, 0, 10, 10, 10));
    }

    @Test
    void datapackOwnedEntriesCannotBeChangedByAnyone() {
        UUID nil = ZoneRules.DATAPACK_OWNER;
        assertEquals(new UUID(0, 0), nil);
        for (int level = 0; level <= 4; level++) {
            assertEquals(ZoneRules.Denial.DATAPACK_OWNED, ZoneRules.checkOwnership(nil, A, level), "level " + level);
            assertFalse(ZoneRules.mayModify(nil, A, level), "level " + level);
        }
        assertFalse(ZoneRules.mayModify(nil, nil, 4));
        assertEquals("error.acoustic_architect.datapack_owned", ZoneRules.Denial.DATAPACK_OWNED.key());
        assertNull(ZoneRules.checkOwnership(null, A, 0));
    }
}
