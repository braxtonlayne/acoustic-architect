package net.acousticarchitect.storage;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenBucketTest {
    private static final long MS = 1_000_000L;

    @Test
    void burstThenRefill() {
        AtomicLong now = new AtomicLong(0);
        TokenBucket bucket = new TokenBucket(1000, 500, now::get);

        assertTrue(bucket.tryConsume(500));
        assertFalse(bucket.tryConsume(1));

        now.addAndGet(100 * MS);
        assertFalse(bucket.tryConsume(101));
        assertTrue(bucket.tryConsume(100));
        assertFalse(bucket.tryConsume(1));
    }

    @Test
    void refillIsCappedAtBurst() {
        AtomicLong now = new AtomicLong(0);
        TokenBucket bucket = new TokenBucket(1000, 500, now::get);
        assertTrue(bucket.tryConsume(10));

        now.addAndGet(60_000 * MS);
        assertFalse(bucket.tryConsume(501));
        assertTrue(bucket.tryConsume(500));
    }

    @Test
    void failedConsumeTakesNothing() {
        AtomicLong now = new AtomicLong(0);
        TokenBucket bucket = new TokenBucket(1000, 100, now::get);
        assertFalse(bucket.tryConsume(150));
        assertTrue(bucket.tryConsume(100));
    }

    @Test
    void rejectsBadArguments() {
        AtomicLong now = new AtomicLong(0);
        assertThrows(IllegalArgumentException.class, () -> new TokenBucket(0, 10, now::get));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucket(10, 0, now::get));
        TokenBucket bucket = new TokenBucket(10, 10, now::get);
        assertThrows(IllegalArgumentException.class, () -> bucket.tryConsume(-1));
    }
}
