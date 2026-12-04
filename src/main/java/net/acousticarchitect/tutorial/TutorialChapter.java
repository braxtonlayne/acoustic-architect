package net.acousticarchitect.tutorial;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** One parsed chapter file. Immutable; see docs/TUTORIAL_FORMAT.md for the JSON it comes from. */
public record TutorialChapter(String id, String icon, Scene scene, List<Step> steps) {
    /** The stage: an N×N floor at y = 0 and the blocks standing on it when the chapter starts. */
    public record Scene(int size, BlockSpec floor, float yaw, float pitch, float zoom, List<Placement> blocks) {
        public Scene {
            blocks = List.copyOf(blocks);
        }
    }

    public record Placement(int x, int y, int z, BlockSpec spec) {
    }

    /** One step: a caption and the actions that play while it is shown. {@code duration} is in ticks. */
    public record Step(String textKey, int duration, List<TutorialAction> actions) {
        public Step {
            actions = List.copyOf(actions);
        }
    }

    public TutorialChapter {
        steps = List.copyOf(steps);
    }

    public String titleKey() {
        return TutorialParser.KEY_PREFIX + id + ".title";
    }

    /** Every lang key this chapter shows, in file order: title, step captions, callouts and Studio mock text. */
    public Set<String> langKeys() {
        Set<String> keys = new LinkedHashSet<>();
        keys.add(titleKey());
        for (Step step : steps) {
            keys.add(step.textKey());
            for (TutorialAction a : step.actions()) {
                if (a.textKey != null) {
                    keys.add(a.textKey);
                }
                for (TutorialAction.Row row : a.rows) {
                    keys.add(row.labelKey());
                    if (row.valueKey() != null) {
                        keys.add(row.valueKey());
                    }
                }
            }
        }
        return keys;
    }
}
