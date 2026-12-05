package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.acousticarchitect.client.screen.InspectorState.Kind;
import net.acousticarchitect.core.binding.Directivity;
import net.acousticarchitect.core.cue.PlaybackMode;
import net.acousticarchitect.core.zone.SpatialMode;
import org.junit.jupiter.api.Test;

class InspectorRulesTest {
    private static final Directivity ON = new Directivity(true, false, 0f, 0f, 90f, 180f, 0.25f);
    private static final Directivity FOLLOWING = new Directivity(true, true, 0f, 0f, 90f, 180f, 0.25f);

    @Test
    void gapsBelongToPlaylistsAndScatterZones() {
        for (PlaybackMode mode : PlaybackMode.values()) {
            for (Kind kind : Kind.values()) {
                boolean expected = mode == PlaybackMode.SHUFFLE_PLAYLIST
                        || (mode == PlaybackMode.SCATTER && kind == Kind.ZONE);
                assertEquals(expected, InspectorRules.showsGaps(mode, kind), mode + " " + kind);
            }
        }
    }

    @Test
    void scatterRadiusBelongsToScatterBindings() {
        for (PlaybackMode mode : PlaybackMode.values()) {
            assertFalse(InspectorRules.showsScatterRadius(mode, Kind.ZONE), mode + ": a zone scatters in its shape");
            assertEquals(mode == PlaybackMode.SCATTER, InspectorRules.showsScatterRadius(mode, Kind.BLOCK));
            assertEquals(mode == PlaybackMode.SCATTER, InspectorRules.showsScatterRadius(mode, Kind.ENTITY));
        }
    }

    @Test
    void aScatterCueNeverShowsBothGapsAndRadiusForABinding() {
        for (Kind kind : Kind.values()) {
            assertTrue(InspectorRules.showsGaps(PlaybackMode.SCATTER, kind)
                    != InspectorRules.showsScatterRadius(PlaybackMode.SCATTER, kind), kind.toString());
        }
    }

    @Test
    void clipDelayIsForSequencesLayerRuleAndTempoForLayers() {
        for (PlaybackMode mode : PlaybackMode.values()) {
            assertEquals(mode == PlaybackMode.SEQUENCE, InspectorRules.showsClipDelay(mode), mode.toString());
            assertEquals(mode == PlaybackMode.LAYERED, InspectorRules.showsLayerRule(mode), mode.toString());
            assertEquals(mode == PlaybackMode.LAYERED, InspectorRules.showsTempo(mode), mode.toString());
        }
    }

    @Test
    void tempoDetailsNeedATempo() {
        assertFalse(InspectorRules.tempoDetailsEnabled(0f));
        assertFalse(InspectorRules.tempoDetailsEnabled(-1f));
        assertTrue(InspectorRules.tempoDetailsEnabled(20f));
        assertTrue(InspectorRules.tempoDetailsEnabled(300f));
    }

    @Test
    void falloffNeedsAPosition() {
        assertTrue(InspectorRules.showsFalloff(SpatialMode.POSITIONAL_3D));
        assertFalse(InspectorRules.showsFalloff(SpatialMode.UI_2D));
    }

    @Test
    void theConeIsForPositionalBindings() {
        for (SpatialMode space : SpatialMode.values()) {
            assertFalse(InspectorRules.showsDirectivity(Kind.ZONE, space, ON), "zones have no cone");
            assertFalse(InspectorRules.showsCone(Kind.ZONE, space, ON));
        }
        for (Kind kind : new Kind[] {Kind.BLOCK, Kind.ENTITY}) {
            assertTrue(InspectorRules.showsDirectivity(kind, SpatialMode.POSITIONAL_3D, Directivity.OFF));
            assertFalse(InspectorRules.showsCone(kind, SpatialMode.POSITIONAL_3D, Directivity.OFF),
                    "angles appear once the cone is on");
            assertTrue(InspectorRules.showsCone(kind, SpatialMode.POSITIONAL_3D, ON));
            assertFalse(InspectorRules.showsDirectivity(kind, SpatialMode.UI_2D, Directivity.OFF),
                    "2D sound ignores the cone");
            assertTrue(InspectorRules.showsDirectivity(kind, SpatialMode.UI_2D, ON),
                    "a cone that is on stays so it can be switched off");
            assertTrue(InspectorRules.showsCone(kind, SpatialMode.UI_2D, ON));
        }
    }

    @Test
    void followFacingIsForBlocksAndTakesOverTheAim() {
        assertTrue(InspectorRules.showsFollowFacing(Kind.BLOCK));
        assertFalse(InspectorRules.showsFollowFacing(Kind.ENTITY));
        assertFalse(InspectorRules.showsFollowFacing(Kind.ZONE));
        assertTrue(InspectorRules.aimEnabled(Kind.BLOCK, ON));
        assertFalse(InspectorRules.aimEnabled(Kind.BLOCK, FOLLOWING));
        assertTrue(InspectorRules.aimEnabled(Kind.ENTITY, FOLLOWING),
                "an entity binding has no switch for it, so its aim is never locked");
    }
}
