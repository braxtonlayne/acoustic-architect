package net.acousticarchitect.audio;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import org.lwjgl.system.MemoryUtil;

/** Releases direct buffers the audio package was given ownership of. */
final class NativeBuffers {
    private static final Object UNSAFE;
    private static final Method INVOKE_CLEANER;

    static {
        Object unsafe = null;
        Method cleaner = null;
        try {
            Class<?> cls = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field f = cls.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            unsafe = f.get(null);
            cleaner = cls.getMethod("invokeCleaner", ByteBuffer.class);
        } catch (ReflectiveOperationException | RuntimeException e) {
            unsafe = null;
            cleaner = null;
        }
        UNSAFE = unsafe;
        INVOKE_CLEANER = cleaner;
    }

    private NativeBuffers() {
    }

    /**
     * Frees a buffer: file mappings are unmapped immediately (so the file can be deleted on Windows), other direct
     * buffers must come from {@link MemoryUtil#memAlloc}. If unmapping is unavailable the GC unmaps later.
     */
    static void release(ByteBuffer buffer) {
        if (buffer == null) {
            return;
        }
        if (buffer instanceof MappedByteBuffer) {
            if (INVOKE_CLEANER != null) {
                try {
                    INVOKE_CLEANER.invoke(UNSAFE, buffer);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // left for the garbage collector
                }
            }
        } else {
            MemoryUtil.memFree(buffer);
        }
    }
}
