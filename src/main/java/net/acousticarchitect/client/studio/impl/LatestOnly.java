package net.acousticarchitect.client.studio.impl;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * "Newest request wins": {@link #next()} starts a request and thereby cancels every older one, which sees it through
 * {@link #cancelled(long, BooleanSupplier)} and checks {@link #isCurrent(long)} before publishing. Thread-safe.
 */
final class LatestOnly {
    private final AtomicLong latest = new AtomicLong();

    /** Starts a new request and returns its id; all earlier requests are now cancelled. */
    long next() {
        return latest.incrementAndGet();
    }

    boolean isCurrent(long id) {
        return latest.get() == id;
    }

    /** Cancels everything that is running without starting anything. */
    void cancelAll() {
        latest.incrementAndGet();
    }

    /** A cancellation check for request {@code id}: true once it is superseded or {@code also} turns true. */
    BooleanSupplier cancelled(long id, BooleanSupplier also) {
        return () -> latest.get() != id || also.getAsBoolean();
    }
}
