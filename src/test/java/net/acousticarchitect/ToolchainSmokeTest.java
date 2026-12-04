package net.acousticarchitect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.lwjgl.stb.STBVorbis;

/** Proves the unit-test classpath can use NBT, FriendlyByteBuf and LWJGL's native STB without booting the game. */
class ToolchainSmokeTest {
    @Test
    void nbtAndBufWork() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("a", 7);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeNbt(tag);
        assertEquals(7, buf.readNbt().getInt("a"));
    }

    @Test
    void stbVorbisNativeLoads() {
        int[] err = new int[1];
        // Garbage input: we only care that the native library links and returns an error instead of crashing.
        java.nio.ByteBuffer junk = org.lwjgl.BufferUtils.createByteBuffer(64);
        long h = STBVorbis.stb_vorbis_open_memory(junk, err, null);
        assertEquals(0L, h);
        assertNotNull(err);
    }
}
