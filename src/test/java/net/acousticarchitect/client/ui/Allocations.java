package net.acousticarchitect.client.ui;

import java.lang.management.ManagementFactory;
import java.util.function.IntConsumer;

/** Measures heap allocation of a hot path with {@code ThreadMXBean#getThreadAllocatedBytes}, as the mandate asks. */
final class Allocations {
    private Allocations() {}

    /**
     * Runs {@code body} enough to warm it up, then {@code calls} more times, and returns the bytes allocated per
     * call (rounded down, so a few stray bytes from the measurement itself do not count as a leak per call).
     */
    static long perCall(int calls, IntConsumer body) {
        com.sun.management.ThreadMXBean bean =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        for (int i = 0; i < 20_000; i++) {
            body.accept(i);
        }
        long before = bean.getThreadAllocatedBytes(thread);
        for (int i = 0; i < calls; i++) {
            body.accept(i);
        }
        long after = bean.getThreadAllocatedBytes(thread);
        return (after - before) / calls;
    }
}
