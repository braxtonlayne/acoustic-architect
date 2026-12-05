package net.acousticarchitect.client.screen;

import javax.annotation.Nullable;
import net.acousticarchitect.client.screen.InspectorState.Kind;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ToneFilter;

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

    // ---- wave J -------------------------------------------------------------------------------------------------

    /** The route and Doppler controls: only a sound with a position can move (UI_2D ignores both). */
    public static boolean showsMotion(SpatialMode space) {
        return space == SpatialMode.POSITIONAL_3D;
    }

    /** Speed, mode and the point's coordinates mean something once the route has a point. */
    public static boolean routeDetailsEnabled(MotionPath path) {
        return !path.isStationary();
    }

    /** The echo's delay, feedback and the rest are greyed out while its mix is 0 (off). */
    public static boolean echoDetailsEnabled(Echo echo) {
        return echo.isActive();
    }

    /** The tone filter's amount needs a filter. */
    public static boolean filterAmountEnabled(ToneFilter filter) {
        return filter != ToneFilter.NONE;
    }

    /**
     * Who may change the trusted-editor list: the owner (anyone, for something not created yet) or an operator.
     * A trusted editor sees the list greyed out; the server refuses the change anyway.
     */
    public static boolean canChangeEditors(boolean isNew, boolean isOwner, boolean operator) {
        return isNew || isOwner || operator;
    }

    /** Centre and radius of a world binding: only when it listens in an area, not in the whole dimension. */
    public static boolean showsWorldArea(@Nullable BindingTarget.World target) {
        return target != null && !target.isDimensionWide();
    }

    /** The advancement filter of a world binding is used by its ADVANCEMENT_EARNED trigger only. */
    public static boolean worldAdvancementEnabled(int triggersMask) {
        return (triggersMask & BindingTrigger.ADVANCEMENT_EARNED.bit()) != 0;
    }

    /** Burn to disc is offered for a stored (custom) track; a vanilla sound already has its own discs. */
    public static boolean canBurn(@Nullable AudioSourceRef source) {
        return source instanceof AudioSourceRef.Custom;
    }
}
