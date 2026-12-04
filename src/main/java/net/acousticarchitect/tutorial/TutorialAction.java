package net.acousticarchitect.tutorial;

import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * One keyframed action of a tutorial step. A single flat class for every action type: only the fields named in
 * docs/TUTORIAL_FORMAT.md for {@link #type} are meaningful, the rest keep their defaults. Built by
 * {@link TutorialParser}, which has already validated it.
 */
public final class TutorialAction {
    /** The action vocabulary. The JSON name is the constant in lower case. */
    public enum Type {
        PLACE(false), REMOVE(false), BLOCKSTATE(false), CAMERA(false), CLEAR(false),
        HIGHLIGHT_BOX(true), HIGHLIGHT_SPHERE(true), HIGHLIGHT_CYLINDER(true), HIGHLIGHT_ROOM(true),
        CALLOUT(true), ITEM(true), ENTITY(true), SOUND(true), STUDIO(true);

        /** True for things that are drawn for a while (and may be kept); false for instant changes to the scene. */
        public final boolean visual;

        Type(boolean visual) {
            this.visual = visual;
        }
    }

    /** The mouse hint shown next to an {@code item}. */
    public enum Click { NONE, LEFT, RIGHT, SNEAK_RIGHT }

    /** How a {@code sound}'s rings change over its life. */
    public enum Fade { NONE, IN, OUT }

    /** The widget a row of a {@code studio} mock looks like. */
    public enum RowKind { SECTION, TAB, BUTTON, DROPDOWN, SLIDER, TOGGLE, FIELD, LIST_ROW }

    /** One row of a {@code studio} mock: a widget's real name and, if it shows one, its value. */
    public record Row(RowKind kind, String labelKey, @Nullable String valueKey) {
    }

    public final Type type;
    /** Tick within the step at which the action starts. */
    public final int at;
    /** Ticks it lasts; -1 when not given (visuals: until the step is left; camera: 20). */
    public final int duration;
    /** Name for a later {@code clear}; null if none. */
    @Nullable
    public final String id;
    /** A visual that stays through the following steps until cleared. */
    public final boolean keep;
    /** {@code pos}, {@code from}, {@code point} or {@code center}. Boxes run from here to {@link #x1} (exclusive). */
    public final float x, y, z;
    /** {@code to} of a box (already +1, so it is the far corner) or of an entity's walk. */
    public final float x1, y1, z1;
    public final boolean hasTo;
    /** {@code seed} of a room: where the fill animation starts. */
    public final float seedX, seedY, seedZ;
    public final float radius, height;
    /** Ticks an entity takes to walk to {@code to}. */
    public final int walk;
    @Nullable
    public final BlockSpec block;
    /** Property changes of a {@code blockstate}. */
    public final Map<String, String> state;
    /** Callout text or Studio mock title (a full lang key). */
    @Nullable
    public final String textKey;
    /** Item id, entity id ({@code player} for the viewer), sound id to play, or the id a {@code clear} removes. */
    @Nullable
    public final String target;
    /** 0xRRGGBB. */
    public final int color;
    public final Click click;
    public final Fade fade;
    /** Camera angles and zoom, NaN where unchanged; {@code yaw} is also an entity's facing. */
    public final float yaw, pitch, zoom;
    public final List<Row> rows;
    /** Index of the row the pointer marks, -1 for none. */
    public final int pointer;

    TutorialAction(Builder b) {
        type = b.type;
        at = b.at;
        duration = b.duration;
        id = b.id;
        keep = b.keep;
        x = b.x;
        y = b.y;
        z = b.z;
        x1 = b.x1;
        y1 = b.y1;
        z1 = b.z1;
        hasTo = b.hasTo;
        seedX = b.seedX;
        seedY = b.seedY;
        seedZ = b.seedZ;
        radius = b.radius;
        height = b.height;
        walk = b.walk;
        block = b.block;
        state = Map.copyOf(b.state);
        textKey = b.textKey;
        target = b.target;
        color = b.color;
        click = b.click;
        fade = b.fade;
        yaw = b.yaw;
        pitch = b.pitch;
        zoom = b.zoom;
        rows = List.copyOf(b.rows);
        pointer = b.pointer;
    }

    /** Integer block coordinates of {@code pos}. */
    public int blockX() {
        return (int) x;
    }

    public int blockY() {
        return (int) y;
    }

    public int blockZ() {
        return (int) z;
    }

    static final class Builder {
        Type type;
        int at;
        int duration = -1;
        String id;
        boolean keep;
        float x, y, z, x1, y1, z1, seedX, seedY, seedZ, radius, height;
        boolean hasTo;
        BlockSpec block;
        Map<String, String> state = Map.of();
        String textKey;
        String target;
        int color = TutorialColors.ACCENT;
        Click click = Click.NONE;
        Fade fade = Fade.NONE;
        float yaw = Float.NaN, pitch = Float.NaN, zoom = Float.NaN;
        List<Row> rows = List.of();
        int pointer = -1;
        int walk = 40;
    }
}
