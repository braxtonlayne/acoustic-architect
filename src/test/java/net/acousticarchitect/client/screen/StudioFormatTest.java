package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.CoreCodec;
import org.junit.jupiter.api.Test;

class StudioFormatTest {
    @Test
    void ticksReadAsSecondsWithOneDecimal() {
        assertEquals("0.0", StudioFormat.seconds(0));
        assertEquals("0.1", StudioFormat.seconds(1), "a wait is never shown as none");
        assertEquals("0.1", StudioFormat.seconds(2));
        assertEquals("0.5", StudioFormat.seconds(10));
        assertEquals("1.0", StudioFormat.seconds(20));
        assertEquals("1.5", StudioFormat.seconds(30));
        assertEquals("12.3", StudioFormat.seconds(246));
        assertEquals("300.0", StudioFormat.seconds(6000));
        assertEquals("0.0", StudioFormat.seconds(-40));
    }

    @Test
    void idsAreTrimmedLoweredAndNamespaced() {
        assertEquals(CoreCodec.parseId("minecraft:story/mine_diamond"), StudioFormat.parseId(" Story/Mine_Diamond "));
        assertEquals(CoreCodec.parseId("mod:adv"), StudioFormat.parseId("mod:adv"));
        assertNull(StudioFormat.parseId(""));
        assertNull(StudioFormat.parseId("   "));
        assertNull(StudioFormat.parseId("not an id"));
        assertNull(StudioFormat.parseId("a:b:c"));
        assertNull(StudioFormat.parseId("a".repeat(CoreCodec.MAX_ID_LEN + 1)));
    }

    @Test
    void anEmptyIdFieldIsFine() {
        assertTrue(StudioFormat.idFieldOk(""));
        assertTrue(StudioFormat.idFieldOk("  "));
        assertTrue(StudioFormat.idFieldOk("minecraft:story/root"));
        assertFalse(StudioFormat.idFieldOk("story root"));
    }
}
