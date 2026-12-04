package net.acousticarchitect.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.core.binding.BindingTrigger;
import org.junit.jupiter.api.Test;

class CommandArgsTest {
    @Test
    void prefersBlockInteractThenFirstConfiguredTrigger() {
        int both = BindingTrigger.BLOCK_OPEN.bit() | BindingTrigger.BLOCK_INTERACT.bit();
        assertEquals(BindingTrigger.BLOCK_INTERACT, CommandArgs.pickTrigger(both));
        int other = BindingTrigger.ENTITY_DEATH.bit() | BindingTrigger.BLOCK_STEP.bit();
        assertEquals(BindingTrigger.BLOCK_STEP, CommandArgs.pickTrigger(other));
        assertEquals(BindingTrigger.ENTITY_AGGRO, CommandArgs.pickTrigger(BindingTrigger.ENTITY_AGGRO.bit()));
        assertEquals(BindingTrigger.BLOCK_INTERACT, CommandArgs.pickTrigger(0));
    }

    @Test
    void analogPowerOnlyForAnalogTrigger() {
        assertEquals(15, CommandArgs.analogPower(BindingTrigger.REDSTONE_ANALOG));
        assertEquals(-1, CommandArgs.analogPower(BindingTrigger.BLOCK_INTERACT));
    }

    @Test
    void prefixMatchAndShortHash() {
        assertTrue(CommandArgs.matchesPrefix("ABCDEF-1", "abc"));
        assertTrue(CommandArgs.matchesPrefix("abc", ""));
        assertFalse(CommandArgs.matchesPrefix("ab", "abc"));
        assertEquals("12345678", CommandArgs.shortHash("1234567890abcdef"));
        assertEquals("abc", CommandArgs.shortHash("abc"));
    }
}
