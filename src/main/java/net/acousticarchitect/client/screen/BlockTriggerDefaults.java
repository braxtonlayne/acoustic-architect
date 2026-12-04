package net.acousticarchitect.client.screen;

import net.acousticarchitect.core.binding.BindingTrigger;

/**
 * Which triggers a new block binding starts with, by what kind of block it is on. Works from block ids so it needs
 * no game classes; the Studio refines {@link BlockKind#OTHER} with the block's class for modded blocks whose ids do
 * not follow vanilla's naming.
 */
public final class BlockTriggerDefaults {
    /** What a block does when a player or redstone uses it. */
    public enum BlockKind {
        /** Doors, trapdoors, fence gates. */
        OPENABLE,
        /** Buttons and levers. */
        SWITCH,
        PRESSURE_PLATE,
        /** Chests, barrels, shulker boxes. */
        CONTAINER,
        NOTE_BLOCK,
        /** Anything else: treated as a redstone-receiving block. */
        OTHER
    }

    private BlockTriggerDefaults() {
    }

    /** Classifies a block id such as {@code minecraft:oak_door} (the namespace is optional). */
    public static BlockKind classify(String blockId) {
        int colon = blockId.indexOf(':');
        String path = colon < 0 ? blockId : blockId.substring(colon + 1);
        if (is(path, "trapdoor") || is(path, "door") || is(path, "fence_gate")) {
            return BlockKind.OPENABLE;
        }
        if (is(path, "button") || path.equals("lever")) {
            return BlockKind.SWITCH;
        }
        if (is(path, "pressure_plate")) {
            return BlockKind.PRESSURE_PLATE;
        }
        if (is(path, "chest") || is(path, "barrel") || is(path, "shulker_box")) {
            return BlockKind.CONTAINER;
        }
        if (path.equals("note_block")) {
            return BlockKind.NOTE_BLOCK;
        }
        return BlockKind.OTHER;
    }

    /** True when {@code path} is {@code word} or ends with {@code _word}. */
    private static boolean is(String path, String word) {
        return path.equals(word) || path.endsWith("_" + word);
    }

    /** The trigger mask a new binding on a block of this kind starts with. */
    public static int defaultTriggers(BlockKind kind) {
        return switch (kind) {
            case OPENABLE, CONTAINER -> BindingTrigger.BLOCK_OPEN.bit();
            case SWITCH, NOTE_BLOCK -> BindingTrigger.BLOCK_INTERACT.bit();
            case PRESSURE_PLATE -> BindingTrigger.BLOCK_STEP.bit();
            case OTHER -> BindingTrigger.REDSTONE_RISING.bit();
        };
    }

    public static int defaultTriggers(String blockId) {
        return defaultTriggers(classify(blockId));
    }
}
