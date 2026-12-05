package net.acousticarchitect.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.acousticarchitect.client.screen.InspectorState.EchoField;
import net.acousticarchitect.client.screen.InspectorState.Kind;
import net.acousticarchitect.core.CoreCodec;
import net.acousticarchitect.core.Fixtures;
import net.acousticarchitect.core.binding.AcousticBinding;
import net.acousticarchitect.core.binding.BindingTarget;
import net.acousticarchitect.core.binding.BindingTrigger;
import net.acousticarchitect.core.cue.AudioSourceRef;
import net.acousticarchitect.core.spatial.MotionPath;
import net.acousticarchitect.core.spatial.PathPoint;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Echo;
import net.acousticarchitect.core.zone.SpatialMode;
import net.acousticarchitect.core.zone.ToneFilter;
import net.acousticarchitect.core.zone.ZoneShape;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/** The wave J controls of the Studio: their visibility rules, the draft edits behind them and their texts. */
class InspectorWaveJTest {
    private static InspectorState worldState(BindingTarget.World target, int triggers) {
        InspectorState state = new InspectorState();
        state.load(AcousticBinding.create(Fixtures.OWNER, "owner", target, triggers));
        return state;
    }

    // ---- rules --------------------------------------------------------------------------------------------------

    @Test
    void motionBelongsToPositionalSound() {
        assertTrue(InspectorRules.showsMotion(SpatialMode.POSITIONAL_3D));
        assertFalse(InspectorRules.showsMotion(SpatialMode.UI_2D), "a sound without a position cannot move");
        assertFalse(InspectorRules.routeDetailsEnabled(MotionPath.NONE));
        assertTrue(InspectorRules.routeDetailsEnabled(
                new MotionPath(List.of(PathPoint.ORIGIN), MotionPath.DEFAULT_SPEED, MotionPath.Mode.ONCE)));
    }

    @Test
    void echoAndFilterDetailsWaitForTheirSwitch() {
        assertFalse(InspectorRules.echoDetailsEnabled(Echo.OFF), "mix 0 is off");
        assertTrue(InspectorRules.echoDetailsEnabled(Echo.OFF.withMix(0.2f)));
        assertFalse(InspectorRules.filterAmountEnabled(ToneFilter.NONE));
        for (ToneFilter filter : ToneFilter.values()) {
            assertEquals(filter != ToneFilter.NONE, InspectorRules.filterAmountEnabled(filter), filter.name());
        }
    }

    @Test
    void onlyTheOwnerOrAnOperatorChangesTheEditors() {
        assertTrue(InspectorRules.canChangeEditors(true, false, false), "nothing is saved yet: it will be theirs");
        assertTrue(InspectorRules.canChangeEditors(false, true, false));
        assertTrue(InspectorRules.canChangeEditors(false, false, true));
        assertFalse(InspectorRules.canChangeEditors(false, false, false), "a trusted editor cannot pass it on");
    }

    @Test
    void worldAreaAndAdvancementRules() {
        assertFalse(InspectorRules.showsWorldArea(null));
        assertFalse(InspectorRules.showsWorldArea(BindingTarget.World.dimensionWide()));
        assertTrue(InspectorRules.showsWorldArea(new BindingTarget.World(BlockPos.asLong(1, 2, 3), 8)));
        assertTrue(InspectorRules.worldAdvancementEnabled(BindingTrigger.ADVANCEMENT_EARNED.bit()
                | BindingTrigger.RAID_START.bit()));
        assertFalse(InspectorRules.worldAdvancementEnabled(BindingTrigger.RAID_START.bit()));
    }

    @Test
    void onlyStoredTracksCanBeBurned() {
        assertFalse(InspectorRules.canBurn(null));
        assertFalse(InspectorRules.canBurn(new AudioSourceRef.Vanilla(CoreCodec.parseId("minecraft:music_disc.cat"))));
        AudioSourceRef custom = Fixtures.richCue().clips().stream().map(c -> c.source())
                .filter(s -> s instanceof AudioSourceRef.Custom).findFirst().orElse(null);
        assertNotNull(custom, "the rich cue has a custom clip");
        assertTrue(InspectorRules.canBurn(custom));
    }

    // ---- draft edits --------------------------------------------------------------------------------------------

    @Test
    void pickingAToneFilterStartsItAtHalf() {
        InspectorState state = new InspectorState();
        state.setToneFilter(ToneFilter.RADIO);
        assertEquals(InspectorState.DEFAULT_FILTER_AMOUNT, state.filterAmount);
        state.filterAmount = 0.8f;
        state.setToneFilter(ToneFilter.THIN);
        assertEquals(0.8f, state.filterAmount, "an amount that was set is kept");
        state.setToneFilter(ToneFilter.NONE);
        assertEquals(0.8f, state.filterAmount);
        state.filterAmount = 0f;
        state.setToneFilter(ToneFilter.NONE);
        assertEquals(0f, state.filterAmount, "no filter, nothing to start");
    }

    @Test
    void echoSlidersEditOneValueAndStayInTheEfxRanges() {
        InspectorState state = new InspectorState();
        assertEquals(0f, state.echoValue(EchoField.MIX));
        state.setEcho(EchoField.MIX, 0.4f);
        assertTrue(state.echo.isActive());
        assertEquals(Echo.OFF.withMix(0.4f), state.echo, "only the mix changed");
        state.setEcho(EchoField.DELAY, 5f);
        assertEquals(Echo.MAX_DELAY, state.echoValue(EchoField.DELAY));
        state.setEcho(EchoField.LR_DELAY, 5f);
        assertEquals(Echo.MAX_LR_DELAY, state.echoValue(EchoField.LR_DELAY));
        state.setEcho(EchoField.DAMPING, 5f);
        assertEquals(Echo.MAX_DAMPING, state.echoValue(EchoField.DAMPING));
        state.setEcho(EchoField.FEEDBACK, 0.25f);
        assertEquals(0.25f, state.echoValue(EchoField.FEEDBACK));
        state.setEcho(EchoField.SPREAD, -3f);
        assertEquals(-1f, state.echoValue(EchoField.SPREAD));
        assertEquals(0.4f, state.echoValue(EchoField.MIX));
        assertEquals(state.echo, state.echo.sanitized());
        for (EchoField field : EchoField.values()) {
            InspectorState one = new InspectorState();
            one.setEcho(field, 0.05f);
            for (EchoField other : EchoField.values()) {
                assertEquals(other == field ? 0.05f : new InspectorState().echoValue(other), one.echoValue(other),
                        field + " must not touch " + other);
            }
        }
    }

    @Test
    void theGroupIsStoredAsTheServerWouldStoreIt() {
        InspectorState state = new InspectorState();
        state.setGroup("  Haunted House! ");
        assertEquals("haunted_house", state.group);
        state.setGroup("");
        assertEquals("", state.group);
        AcousticZone zone = AcousticZone.create(Fixtures.OWNER, "owner",
                new ZoneShape.Box(BlockPos.ZERO, new BlockPos(3, 3, 3)));
        state.load(zone);
        state.setGroup("Night Shift");
        assertEquals("night_shift", state.toZone().group());
        assertEquals(state.toZone(), state.toZone().sanitized());
    }

    @Test
    void aWorldBindingSwitchesBetweenTheDimensionAndAnArea() {
        InspectorState state = worldState(BindingTarget.World.dimensionWide(), BindingTrigger.THUNDER_START.bit());
        assertEquals(Kind.WORLD, state.kind);
        assertNotNull(state.worldTarget());
        assertTrue(state.worldTarget().isDimensionWide());

        state.setWorldCenter(1, 2, 3);
        state.setWorldRadius(40);
        assertTrue(state.worldTarget().isDimensionWide(), "a dimension-wide target has no centre or radius to set");

        state.setWorldArea(true, new BlockPos(10, 70, -20));
        BindingTarget.World area = state.worldTarget();
        assertEquals(InspectorState.DEFAULT_WORLD_RADIUS, area.radius());
        assertEquals(10, area.x());
        assertEquals(70, area.y());
        assertEquals(-20, area.z());
        state.setWorldArea(true, BlockPos.ZERO);
        assertEquals(area, state.worldTarget(), "already an area: unchanged");

        state.setWorldCenter(-5, 64, 9);
        state.setWorldRadius(9999);
        assertEquals(BindingTarget.MAX_WORLD_RADIUS, state.worldTarget().radius());
        state.setWorldRadius(0);
        assertEquals(1, state.worldTarget().radius(), "radius 0 would mean the whole dimension");
        assertEquals(-5, state.worldTarget().x());
        assertEquals(9, state.worldTarget().z());

        state.setWorldAdvancement(CoreCodec.parseId("minecraft:story/mine_diamond"));
        state.setWorldArea(false, BlockPos.ZERO);
        assertTrue(state.worldTarget().isDimensionWide());
        assertEquals(CoreCodec.parseId("minecraft:story/mine_diamond"), state.worldTarget().advancement(),
                "the advancement filter survives the switch");
        state.setWorldAdvancement(null);
        assertNull(state.worldTarget().advancement());
        assertEquals(BindingTarget.World.dimensionWide(), state.toBinding().target());
    }

    @Test
    void worldEditsDoNothingToOtherTargets() {
        InspectorState state = new InspectorState();
        state.load(AcousticBinding.create(Fixtures.OWNER, "owner", new BindingTarget.Block(BlockPos.asLong(1, 2, 3)),
                BindingTrigger.BLOCK_OPEN.bit()));
        BindingTarget before = state.target;
        assertNull(state.worldTarget());
        state.setWorldArea(true, BlockPos.ZERO);
        state.setWorldCenter(4, 5, 6);
        state.setWorldRadius(7);
        state.setWorldAdvancement(CoreCodec.parseId("minecraft:story/root"));
        assertEquals(before, state.target);
    }

    @Test
    void aWorldBindingKeepsItsWorldTriggersThroughTheDraft() {
        int triggers = BindingTrigger.RAID_START.bit() | BindingTrigger.ADVANCEMENT_EARNED.bit();
        BindingTarget.World target = new BindingTarget.World(BlockPos.asLong(0, 64, 0), 24,
                CoreCodec.parseId("minecraft:adventure/hero_of_the_village"));
        InspectorState state = worldState(target, triggers);
        AcousticBinding out = state.toBinding();
        assertEquals(target, out.target());
        assertEquals(triggers, out.triggersMask());
        assertEquals(out, out.sanitized());
        assertEquals(BindingTrigger.WORLD_MASK, InspectorState.allowedBindingTriggers(Kind.WORLD));
    }

    // ---- texts --------------------------------------------------------------------------------------------------

    private static JsonObject lang() throws IOException {
        InputStream in = InspectorWaveJTest.class.getResourceAsStream("/assets/acoustic_architect/lang/en_us.json");
        assertNotNull(in, "en_us.json is on the classpath");
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static void assertTranslated(JsonObject lang, String key) {
        assertTrue(lang.has(key), "missing translation: " + key);
        assertFalse(lang.get(key).getAsString().isBlank(), "empty translation: " + key);
    }

    @Test
    void everyWaveJControlHasANameAndATooltip() throws IOException {
        JsonObject lang = lang();
        for (String key : List.of("clipper.burn", "inspector.chance", "inspector.synced_start", "inspector.doppler",
                "inspector.route_point", "inspector.route_add", "inspector.route_add_here", "inspector.route_remove",
                "inspector.route_speed", "inspector.route_mode", "inspector.echo_mix", "inspector.echo_delay",
                "inspector.echo_lr_delay", "inspector.echo_feedback", "inspector.echo_damping",
                "inspector.echo_spread", "inspector.tone_filter", "inspector.filter_amount", "inspector.group",
                "inspector.editor_add", "inspector.world_area", "inspector.world_radius", "inspector.world_here",
                "inspector.world_advancement", "inspector.tab.world", "world.new", "world.pick")) {
            assertTranslated(lang, StudioKeys.SCREEN + key);
            assertTranslated(lang, StudioKeys.TOOLTIP + key);
        }
        for (String key : List.of("inspector.section.motion", "inspector.section.echo", "inspector.section.sharing",
                "inspector.section.world", "inspector.route_none", "inspector.route_point.entry",
                "inspector.route_x", "inspector.route_y", "inspector.route_z", "inspector.group.hint",
                "inspector.group.none", "inspector.group.on", "inspector.group.off", "inspector.editors.none",
                "inspector.editors.count", "inspector.editor_name", "inspector.editor_name.hint",
                "inspector.world_area.dimension", "inspector.world_area.radius",
                "inspector.world_advancement.hint", "subject.world", "default.world_label", "world.pick.none",
                "world.pick.count", "toast.burned", "toast.burn_failed", "toast.editor.empty",
                "toast.editor.unknown", "toast.editor.unknown.detail", "toast.editor.owner",
                "toast.editor.listed", "toast.editor.full", "unit.per_second")) {
            assertTranslated(lang, StudioKeys.SCREEN + key);
        }
        for (String key : List.of("inspector.editors", "inspector.editor_remove", "inspector.route_xyz",
                "inspector.route_full", "inspector.route_add_here.no_anchor", "world.op_only")) {
            assertTranslated(lang, StudioKeys.TOOLTIP + key);
        }
        for (ToneFilter filter : ToneFilter.values()) {
            assertTranslated(lang, StudioKeys.enumKey(filter));
        }
        for (MotionPath.Mode mode : MotionPath.Mode.values()) {
            assertTranslated(lang, StudioKeys.enumKey(mode));
        }
        for (BindingTrigger trigger : BindingTrigger.values()) {
            if (trigger.isWorldTrigger()) {
                assertTranslated(lang, StudioKeys.enumKey(trigger));
                assertTranslated(lang, StudioKeys.TOOLTIP + "trigger." + trigger.name().toLowerCase(java.util.Locale.ROOT));
            }
        }
    }

    @Test
    void theChanceTooltipSaysWhereItAppliesAndWhereNot() throws IOException {
        String chance = lang().get(StudioKeys.TOOLTIP + "inspector.chance").getAsString();
        assertTrue(chance.contains("server"), "bindings roll on the server");
        assertTrue(chance.contains("Loop") && chance.contains("Layered"), "the modes that ignore it are named");
        String group = lang().get(StudioKeys.SCREEN + "inspector.group.off").getAsString();
        assertEquals("Group cave is off: silent until an operator runs /acoustic group cave on",
                String.format(java.util.Locale.ROOT, group, "cave"));
    }
}
