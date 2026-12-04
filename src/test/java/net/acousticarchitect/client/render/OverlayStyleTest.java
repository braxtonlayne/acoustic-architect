package net.acousticarchitect.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.acousticarchitect.core.cue.Conditions;
import net.acousticarchitect.core.cue.TimeOfDay;
import net.acousticarchitect.core.cue.Weather;
import net.acousticarchitect.core.zone.AcousticZone;
import net.acousticarchitect.core.zone.Channel;
import net.acousticarchitect.core.zone.ZoneShape;
import net.acousticarchitect.core.zone.ZoneTrigger;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class OverlayStyleTest {

    private static final UUID OWNER = new UUID(1L, 2L);

    private static AcousticZone zone() {
        return AcousticZone.create(OWNER, "tester", new ZoneShape.Box(BlockPos.ZERO, new BlockPos(3, 3, 3)));
    }

    private static int r(int rgb) {
        return (rgb >> 16) & 0xFF;
    }

    private static int g(int rgb) {
        return (rgb >> 8) & 0xFF;
    }

    private static int b(int rgb) {
        return rgb & 0xFF;
    }

    /** Cyan or blue: blue-dominant with green at least as high as red. */
    private static boolean isCyanFamily(int rgb) {
        return b(rgb) >= 0xC0 && g(rgb) >= r(rgb) && r(rgb) <= 0x40;
    }

    /** Amber or gold: strong red, medium-high green, little blue. */
    private static boolean isAmberFamily(int rgb) {
        return r(rgb) >= 0xE0 && g(rgb) >= 0x80 && g(rgb) < r(rgb) && b(rgb) <= 0x40;
    }

    /** Crimson: red-dominant with little green or blue. */
    private static boolean isCrimsonFamily(int rgb) {
        return r(rgb) >= 0xB0 && g(rgb) <= 0x40 && b(rgb) <= 0x60;
    }

    @Test
    void musicZoneIsCyan() {
        AcousticZone music = zone();
        assertEquals(Channel.MUSIC, music.channel());
        assertTrue(isCyanFamily(OverlayStyle.colourFor(music, false)));
    }

    @Test
    void ambientZoneIsBlue() {
        AcousticZone ambient = zone().withChannel(Channel.AMBIENT);
        assertTrue(isCyanFamily(OverlayStyle.colourFor(ambient, false)));
        assertTrue(b(OverlayStyle.colourFor(ambient, false)) == 0xFF);
    }

    @Test
    void eventDrivenZoneIsAmber() {
        AcousticZone event = zone().withTriggersMask(ZoneTrigger.ON_ENTER.bit());
        assertTrue(event.isEventDriven());
        assertTrue(isAmberFamily(OverlayStyle.colourFor(event, false)));
    }

    @Test
    void zoneWithConditionsIsAmber() {
        AcousticZone plain = zone();
        assertFalse(plain.isEventDriven(), "default WHILE_INSIDE zone with no conditions is not event-driven");
        Conditions night = new Conditions(TimeOfDay.NIGHT, Weather.ANY, 15, 15, null,
                Conditions.Y_MIN, Conditions.Y_MAX);
        AcousticZone conditional = plain.withConditions(night);
        assertTrue(conditional.isEventDriven());
        assertTrue(isAmberFamily(OverlayStyle.colourFor(conditional, false)));
    }

    @Test
    void silenceZoneIsCrimson() {
        AcousticZone silence = zone().withSilence(true, AcousticZone.ALL_CATEGORIES_MASK);
        assertTrue(isCrimsonFamily(OverlayStyle.colourFor(silence, false)));
    }

    @Test
    void vanillaMuteZoneIsCrimson() {
        AcousticZone mute = zone().withMuteVanillaSound(true);
        assertTrue(isCrimsonFamily(OverlayStyle.colourFor(mute, false)));
    }

    @Test
    void crimsonOutranksEventDrivenAndChannel() {
        AcousticZone both = zone().withTriggersMask(ZoneTrigger.ON_ENTER.bit())
                .withSilence(true, AcousticZone.ALL_CATEGORIES_MASK);
        assertTrue(isCrimsonFamily(OverlayStyle.colourFor(both, false)),
                "silence beats event-driven amber");
        AcousticZone muteAndMusic = zone().withMuteVanillaSound(true);
        assertEquals(Channel.MUSIC, muteAndMusic.channel());
        assertTrue(isCrimsonFamily(OverlayStyle.colourFor(muteAndMusic, false)),
                "mute beats the music channel colour");
    }

    @Test
    void selectedZoneIsBrighterThanUnselected() {
        AcousticZone music = zone();
        int normal = OverlayStyle.colourFor(music, false);
        int selected = OverlayStyle.colourFor(music, true);
        assertTrue(r(selected) >= r(normal) && g(selected) >= g(normal) && b(selected) >= b(normal));
        assertTrue(r(selected) + g(selected) + b(selected) > r(normal) + g(normal) + b(normal));
    }

    @Test
    void packedAlphaFollowsSpec() {
        int rgb = 0x00E5FF;
        assertEquals(64, OverlayStyle.faceArgb(rgb) >>> 24, "faces at about 0.25 alpha");
        assertEquals(230, OverlayStyle.lineArgb(rgb) >>> 24, "lines at about 0.9 alpha");
        assertEquals(rgb, OverlayStyle.lineArgb(rgb) & 0xFFFFFF);
    }
}
