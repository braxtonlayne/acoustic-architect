package net.acousticarchitect.client.studio.impl;

import java.nio.ByteBuffer;
import javax.annotation.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * A native (memAlloc) buffer that worker threads borrow while it is in use and that is freed only after it was
 * closed and the last borrower has returned it, so closing the editor can never free memory a decode is reading.
 */
final class RefBuffer {
    private final ByteBuffer buffer;
    private int users;
    private boolean closed;
    private boolean freed;

    RefBuffer(ByteBuffer memAllocated) {
        this.buffer = memAllocated;
    }

    /** A read-only-by-convention view with its own position, or null once closed. Every non-null result must be released. */
    @Nullable
    synchronized ByteBuffer acquire() {
        if (closed) {
            return null;
        }
        users++;
        return buffer.duplicate();
    }

    synchronized void release() {
        users--;
        freeIfDone();
    }

    /** Idempotent; the memory is freed now or when the last borrower releases. */
    synchronized void close() {
        closed = true;
        freeIfDone();
    }

    synchronized boolean isFreed() {
        return freed;
    }

    private void freeIfDone() {
        if (closed && users <= 0 && !freed) {
            freed = true;
            MemoryUtil.memFree(buffer);
        }
    }
}
