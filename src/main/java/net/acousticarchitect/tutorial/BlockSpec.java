package net.acousticarchitect.tutorial;

import java.util.Map;
import java.util.TreeMap;

/**
 * A block in a tutorial scene: its id and the blockstate properties that differ from the block's default state.
 * Kept as strings so the format can be parsed and tested without the game's registries; the screen resolves it.
 */
public record BlockSpec(String block, Map<String, String> props) {
    public BlockSpec {
        props = Map.copyOf(props);
    }

    /** This block with some properties changed (the {@code blockstate} action). */
    public BlockSpec with(Map<String, String> changes) {
        Map<String, String> merged = new TreeMap<>(props);
        merged.putAll(changes);
        return new BlockSpec(block, merged);
    }
}
