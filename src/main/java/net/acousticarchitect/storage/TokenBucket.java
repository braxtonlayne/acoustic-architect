package net.acousticarchitect.storage;

import java.util.function.LongSupplier;

/**
 * Byte-based token bucket. Starts full with {@code burstBytes} tokens and refills at {@code bytesPerSecond}.
 * Time comes from an injected nanosecond clock so tests can drive it. Not thread-safe.
 */
public final class TokenBucket {
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private final long bytesPerSecond;
    private final long burstBytes;
    private final long fullRefillNanos;
    private final LongSupplier nanoClock;
    private long tokens;
    private long lastNanos;

    /**
     * @param bytesPerSecond sustained rate, at least 1
     * @param burstBytes     bucket capacity, at least 1
     * @param nanoClock      monotonic nanosecond clock
     */
    public TokenBucket(long bytesPerSecond, long burstBytes, LongSupplier nanoClock) {
        if (bytesPerSecond < 1) {
            throw new IllegalArgumentException("bytesPerSecond must be at least 1");
        }
        if (burstBytes < 1) {
            throw new IllegalArgumentException("burstBytes must be at least 1");
        }
        if (nanoClock == null) {
            throw new IllegalArgumentException("nanoClock is required");
        }
        this.bytesPerSecond = bytesPerSecond;
        this.burstBytes = burstBytes;
        this.fullRefillNanos = ceilDiv(burstBytes * NANOS_PER_SECOND, bytesPerSecond);
        this.nanoClock = nanoClock;
        this.tokens = burstBytes;
        this.lastNanos = nanoClock.getAsLong();
    }

    /**
     * Takes {@code bytes} tokens if available. Returns false (and takes nothing) when the bucket is short.
     *
     * @throws IllegalArgumentException if {@code bytes} is negative
     */
    public boolean tryConsume(long bytes) {
        if (bytes < 0) {
            throw new IllegalArgumentException("bytes must not be negative");
        }
        refill();
        if (bytes <= tokens) {
            tokens -= bytes;
            return true;
        }
        return false;
    }

    private void refill() {
        long now = nanoClock.getAsLong();
        long elapsed = now - lastNanos;
        lastNanos = now;
        if (elapsed <= 0) {
            return;
        }
        if (elapsed >= fullRefillNanos) {
            tokens = burstBytes;
            return;
        }
        long added = elapsed * bytesPerSecond / NANOS_PER_SECOND;
        tokens = Math.min(burstBytes, tokens + added);
    }

    private static long ceilDiv(long a, long b) {
        return (a + b - 1) / b;
    }
}
