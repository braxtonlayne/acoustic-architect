package net.acousticarchitect.storage;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuotaLedgerTest {
    private static final UUID ALICE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BOB = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private static String sha(String text) {
        return Sha256.hex(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void underAndOverQuota() {
        QuotaLedger ledger = new QuotaLedger();
        String a = sha("a");
        String b = sha("b");
        assertEquals(QuotaLedger.CheckResult.OK, ledger.check(ALICE, a, 100, 150));
        ledger.claim(ALICE, a, 100);
        assertEquals(100, ledger.usage(ALICE));
        assertEquals(QuotaLedger.CheckResult.OVER_QUOTA, ledger.check(ALICE, b, 60, 150));
        assertEquals(QuotaLedger.CheckResult.OK, ledger.check(ALICE, b, 50, 150));
    }

    @Test
    void alreadyOwnedIsNotCharged() {
        QuotaLedger ledger = new QuotaLedger();
        String a = sha("a");
        ledger.claim(ALICE, a, 100);
        assertEquals(QuotaLedger.CheckResult.ALREADY_OWNED, ledger.check(ALICE, a, 100, 0));
        ledger.claim(ALICE, a, 100);
        assertEquals(100, ledger.usage(ALICE));
    }

    @Test
    void sameFileChargedToEveryClaimant() {
        QuotaLedger ledger = new QuotaLedger();
        String shared = sha("shared");
        ledger.claim(ALICE, shared, 100);
        ledger.claim(BOB, shared, 100);
        assertEquals(100, ledger.usage(ALICE));
        assertEquals(100, ledger.usage(BOB));
        assertEquals(100, ledger.sizeOf(shared));
        assertTrue(ledger.isReferenced(shared));
    }

    @Test
    void purgeReturnsOnlyUnreferencedHashes() {
        QuotaLedger ledger = new QuotaLedger();
        String s1 = sha("s1");
        String s2 = sha("s2");
        ledger.claim(ALICE, s1, 10);
        ledger.claim(ALICE, s2, 20);
        ledger.claim(BOB, s2, 20);

        Set<String> freed = ledger.purge(ALICE);
        assertEquals(Set.of(s1), freed);
        assertEquals(0, ledger.usage(ALICE));
        assertFalse(ledger.isReferenced(s1));
        assertTrue(ledger.isReferenced(s2));
        assertEquals(20, ledger.usage(BOB));

        assertEquals(Set.of(s2), ledger.purge(BOB));
        assertFalse(ledger.isReferenced(s2));
        assertEquals(0, ledger.sizeOf(s2));
        assertTrue(ledger.purge(BOB).isEmpty());
    }

    @Test
    void saveLoadRoundTrip() {
        QuotaLedger ledger = new QuotaLedger();
        String s1 = sha("s1");
        String s2 = sha("s2");
        ledger.claim(ALICE, s1, 10);
        ledger.claim(ALICE, s2, 20);
        ledger.claim(BOB, s2, 20);

        CompoundTag tag = ledger.save();
        QuotaLedger loaded = QuotaLedger.load(tag);
        assertEquals(30, loaded.usage(ALICE));
        assertEquals(20, loaded.usage(BOB));
        assertEquals(Set.of(s1, s2), loaded.filesOf(ALICE));
        assertEquals(10, loaded.sizeOf(s1));
        assertEquals(Set.of(s1), loaded.purge(ALICE));
    }

    @Test
    void rejectsMalformedInput() {
        QuotaLedger ledger = new QuotaLedger();
        assertThrows(IllegalArgumentException.class, () -> ledger.claim(ALICE, "../evil", 1));
        assertThrows(IllegalArgumentException.class, () -> ledger.claim(ALICE, sha("x"), -1));
        String s = sha("x");
        ledger.claim(ALICE, s, 5);
        assertThrows(IllegalArgumentException.class, () -> ledger.claim(BOB, s, 6));
        assertThrows(IllegalArgumentException.class, () -> ledger.check(null, s, 1, 10));
    }

    @Test
    void releaseRefundsEveryHolderAndForgetsTheFile() {
        QuotaLedger ledger = new QuotaLedger();
        String a = sha("a");
        String b = sha("b");
        ledger.claim(ALICE, a, 100);
        ledger.claim(BOB, a, 100);
        ledger.claim(ALICE, b, 40);
        assertEquals(Set.of(a, b), ledger.claimedFiles());
        assertEquals(Set.of(ALICE, BOB), ledger.release(a));
        assertEquals(40, ledger.usage(ALICE));
        assertEquals(0, ledger.usage(BOB));
        assertEquals(Set.of(b), ledger.claimedFiles());
        assertFalse(ledger.isReferenced(a));
        assertEquals(0, ledger.sizeOf(a));
        assertEquals(Set.of(b), ledger.filesOf(ALICE));
        assertTrue(ledger.release(a).isEmpty());
        assertTrue(ledger.filesOf(BOB).isEmpty());
    }
}
