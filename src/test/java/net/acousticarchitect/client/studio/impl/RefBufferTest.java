package net.acousticarchitect.client.studio.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

class RefBufferTest {
    private static RefBuffer make() {
        ByteBuffer b = MemoryUtil.memAlloc(16);
        b.put(0, (byte) 7).limit(4);
        return new RefBuffer(b);
    }

    @Test
    void closeWhileBorrowedFreesOnlyAfterTheLastRelease() {
        RefBuffer r = make();
        ByteBuffer view = r.acquire();
        assertNotNull(view);
        assertEquals(7, view.get(0));
        r.close();
        assertFalse(r.isFreed());
        assertNull(r.acquire());
        assertEquals(7, view.get(0)); // still readable
        r.release();
        assertTrue(r.isFreed());
        r.close(); // idempotent
    }

    @Test
    void closeWithNoBorrowersFreesAtOnce() {
        RefBuffer r = make();
        r.close();
        assertTrue(r.isFreed());
        assertNull(r.acquire());
    }

    @Test
    void viewsHaveIndependentPositions() {
        RefBuffer r = make();
        ByteBuffer a = r.acquire();
        ByteBuffer b = r.acquire();
        a.position(2);
        assertEquals(0, b.position());
        r.release();
        r.release();
        r.close();
    }
}
