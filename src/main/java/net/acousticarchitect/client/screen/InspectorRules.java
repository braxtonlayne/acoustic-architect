package net.acousticarchitect.client.screen;

import net.acousticarchitect.client.screen.InspectorState.Kind;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.zone.SpatialMode;

/**
 * Which of the inspector's controls are shown for the mode, target and space being edited. A control that would do
 * nothing is left out rather than greyed, so the form only ever shows what the cue uses. No client classes.
 */
public final class InspectorRules {
    private InspectorRules() {
    }

    /**
     * The random gap between sounds: between the clips of a shuffle playlist, and between the voices a SCATTER zone
     * starts while the player is inside (a SCATTER binding plays one voice each time it fires, so it has no gap).
     */
    public static boolean showsGaps(PlaybackMode mode, Kind kind) {
        return mode == PlaybackMode.SHUFFLE_PLAYLIST || (mode == PlaybackMode.SCATTER && kind == Kind.ZONE);
    }

    /** How far from a binding's target a SCATTER voice may land; a zone scatters inside its own shape. */
    public static boolean showsScatterRadius(PlaybackMode mode, Kind kind) {
        return mode == PlaybackMode.SCATTER && kind != Kind.ZONE;
    }

    /** The wait before each clip of a SEQUENCE. */
    public static boolean showsClipDelay(PlaybackMode mode) {
        return mode == PlaybackMode.SEQUENCE;
    }

    /** The rule that makes a stem of a LAYERED cue audible. */
    public static boolean showsLayerRule(PlaybackMode mode) {
        return mode == PlaybackMode.LAYERED;
    }

    /** The beat grid layer fades wait for: LAYERED cues only. */
    public static boolean showsTempo(PlaybackMode mode) {
        return mode == PlaybackMode.LAYERED;
    }

    /** Beats per bar and the beat/bar choice mean something only while a tempo is set. */
    public static boolean tempoDetailsEnabled(float bpm) {
        return bpm > 0f;
    }

    /** The falloff curve editor: a sound without a position has no distance to fall off over. */
    public static boolean showsFalloff(SpatialMode space) {
        return space == SpatialMode.POSITIONAL_3D;
    }

    /**
     * The sound cone: bindings only, and only for positional sound (UI_2D ignores it). A cone that is already on
     * stays visible so it can be switched off.
     */
    public static boolean showsDirectivity(Kind kind, SpatialMode space, Directivity directivity) {
        return kind != Kind.ZONE && (space == SpatialMode.POSITIONAL_3D || directivity.enabled());
    }

    /** The cone's angles and diagram appear once the cone is on. */
    public static boolean showsCone(Kind kind, SpatialMode space, Directivity directivity) {
        return showsDirectivity(kind, space, directivity) && directivity.enabled();
    }

    /** "Follow the block's facing" is offered for block targets (doors, dispensers, speakers that face a way). */
    public static boolean showsFollowFacing(Kind kind) {
        return kind == Kind.BLOCK;
    }

    /** Yaw and pitch are set by hand unless a block binding follows its block. */
    public static boolean aimEnabled(Kind kind, Directivity directivity) {
        return !(kind == Kind.BLOCK && directivity.followFacing());
    }
}
