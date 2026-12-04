package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.acousticarchitect.client.screen.BlockTriggerDefaults.BlockKind;
import net.acousticarchitect.core.binding.BindingTrigger;
import org.junit.jupiter.api.Test;

class BlockTriggerDefaultsTest {
    private static void expect(BindingTrigger trigger, String... blockIds) {
        for (String id : blockIds) {
            assertEquals(trigger.bit(), BlockTriggerDefaults.defaultTriggers(id), id);
        }
    }

    @Test
    void doorsTrapdoorsAndGatesOpen() {
        expect(BindingTrigger.BLOCK_OPEN, "minecraft:oak_door", "minecraft:iron_door", "minecraft:spruce_trapdoor",
                "minecraft:iron_trapdoor", "minecraft:bamboo_fence_gate", "somemod:door");
    }

    @Test
    void containersOpen() {
        expect(BindingTrigger.BLOCK_OPEN, "minecraft:chest", "minecraft:trapped_chest", "minecraft:ender_chest",
                "minecraft:barrel", "minecraft:shulker_box", "minecraft:light_blue_shulker_box");
    }

    @Test
    void buttonsLeversAndNoteBlocksAreUsed() {
        expect(BindingTrigger.BLOCK_INTERACT, "minecraft:stone_button", "minecraft:oak_button", "minecraft:lever",
                "minecraft:note_block");
    }

    @Test
    void pressurePlatesAreSteppedOn() {
        expect(BindingTrigger.BLOCK_STEP, "minecraft:stone_pressure_plate",
                "minecraft:heavy_weighted_pressure_plate", "minecraft:oak_pressure_plate");
    }

    @Test
    void everythingElseListensForRedstone() {
        expect(BindingTrigger.REDSTONE_RISING, "minecraft:redstone_lamp", "minecraft:stone", "minecraft:piston",
                "minecraft:dispenser", "minecraft:oak_fence", "minecraft:doorknob", "minecraft:bookshelf");
    }

    @Test
    void theNamespaceIsOptionalAndWordsMustBeWhole() {
        assertEquals(BlockKind.OPENABLE, BlockTriggerDefaults.classify("oak_door"));
        assertEquals(BlockKind.OPENABLE, BlockTriggerDefaults.classify("minecraft:oak_trapdoor"));
        assertEquals(BlockKind.SWITCH, BlockTriggerDefaults.classify("lever"));
        assertEquals(BlockKind.PRESSURE_PLATE, BlockTriggerDefaults.classify("pressure_plate"));
        assertEquals(BlockKind.CONTAINER, BlockTriggerDefaults.classify("mod:iron_chest"));
        assertEquals(BlockKind.NOTE_BLOCK, BlockTriggerDefaults.classify("minecraft:note_block"));
        assertEquals(BlockKind.OTHER, BlockTriggerDefaults.classify("minecraft:chestnut_log"));
        assertEquals(BlockKind.OTHER, BlockTriggerDefaults.classify("minecraft:indoor_plant"));
        assertEquals(BlockKind.OTHER, BlockTriggerDefaults.classify("mod:clever"));
    }

    @Test
    void everyKindHasExactlyOneDefaultTrigger() {
        for (BlockKind kind : BlockKind.values()) {
            assertEquals(1, Integer.bitCount(BlockTriggerDefaults.defaultTriggers(kind)), kind.name());
        }
    }
}
