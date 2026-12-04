package net.acousticarchitect.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

/** The parts of the widgets that are plain logic: value snapping, value text, names, icon bitmaps, colour maths. */
class WidgetLogicTest {
    private static String format(AASlider.Formatter formatter, float value) {
        StringBuilder sb = new StringBuilder();
        formatter.format(value, sb);
        return sb.toString();
    }

    @Test
    void sliderSnapsToStepsFromTheMinimum() {
        assertEquals(0.5f, AASlider.snap(0.2f, 0.5f, 2f, 0.01f));
        assertEquals(2f, AASlider.snap(9f, 0.5f, 2f, 0.01f));
        assertEquals(1.25f, AASlider.snap(1.2549f, 0.5f, 2f, 0.01f), 1e-6f);
        assertEquals(1500f, AASlider.snap(1512f, 0f, 15000f, 50f));
        assertEquals(1550f, AASlider.snap(1526f, 0f, 15000f, 50f));
        // A step that does not divide the range never pushes the value past the maximum.
        assertEquals(10f, AASlider.snap(10f, 0f, 10f, 3f));
        assertEquals(9f, AASlider.snap(8.6f, 0f, 10f, 3f));
        assertEquals(6f, AASlider.snap(6.4f, 4f, 128f, 1f));
    }

    @Test
    void sliderValueFormatters() {
        assertEquals("80%", format(AASlider.percent(), 0.8f));
        assertEquals("200%", format(AASlider.percent(), 2f));
        assertEquals("5%", format(AASlider.percent(), 0.05f));
        assertEquals("1500 ms", format(AASlider.integer(" ms"), 1500f));
        assertEquals("-3 dB", format(AASlider.integer(" dB"), -3.2f));
        assertEquals("1.25x", format(AASlider.decimals(2, "x"), 1.25f));
        assertEquals("1.00x", format(AASlider.decimals(2, "x"), 1f));
        assertEquals("0.05", format(AASlider.decimals(2, ""), 0.05f));
        assertEquals("-3.5 dB", format(AASlider.decimals(1, " dB"), -3.5f));
        assertEquals("0.125", format(AASlider.decimals(3, ""), 0.125f));
        assertEquals("48 blocks", format(AASlider.decimals(0, " blocks"), 48.2f));
    }

    @Test
    void sliderFormattersDoNotAllocate() {
        AASlider.Formatter decimals = AASlider.decimals(2, "x"), percent = AASlider.percent(),
                integer = AASlider.integer(" ms");
        StringBuilder sb = new StringBuilder(32);
        long bytes = Allocations.perCall(200_000, i -> {
            sb.setLength(0);
            decimals.format(0.5f + (i % 150) * 0.01f, sb);
            percent.format((i % 200) * 0.01f, sb);
            integer.format(i % 15000, sb);
        });
        assertEquals(0, bytes, "bytes allocated per slider value text");
    }

    @Test
    void enumConstantsGetReadableNames() {
        assertEquals("Music", AADropdown.prettyName("MUSIC"));
        assertEquals("Block Interact", AADropdown.prettyName("BLOCK_INTERACT"));
        assertEquals("Once Per Player Session", AADropdown.prettyName("ONCE_PER_PLAYER_SESSION"));
        assertEquals("Ui 2d", AADropdown.prettyName("UI_2D"));
        assertEquals("", AADropdown.prettyName(""));
    }

    @Test
    void everyIconHasADistinctNonEmptyBitmap() {
        Set<String> shapes = new HashSet<>();
        for (AAIcon icon : AAIcon.values()) {
            int pixels = icon.pixelCount();
            assertTrue(pixels >= 6 && pixels <= 56, icon + " has " + pixels + " lit pixels");
            assertTrue(shapes.add(icon.signature()), icon + " is identical to another icon");
        }
        // The icons the spec names are all present.
        for (String name : new String[] {"PLAY", "STOP", "LOOP", "SCISSORS", "PLUS", "TRASH", "MUTE", "EYE", "FOLDER"}) {
            AAIcon.valueOf(name);
        }
    }

    @Test
    void colourMaths() {
        assertEquals(0x80112233, AATheme.withAlpha(0xFF112233, 0x80));
        assertEquals(0xFF000000, AATheme.mix(0xFF000000, 0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, AATheme.mix(0xFF000000, 0xFFFFFFFF, 1f));
        assertEquals(0xFF7F7F7F, AATheme.mix(0xFF000000, 0xFFFFFFFF, 0.5f));
        assertEquals(0xFF000000, AATheme.mix(0xFF000000, 0xFFFFFFFF, -3f));
        assertEquals(0x7F102030, AATheme.mix(0x00102030, 0xFF102030, 0.5f));
    }

    @Test
    void paletteKeepsTheSpecsSemanticColoursApart() {
        // Start green, Loop yellow, End red; zones cyan/blue, amber, crimson: dominant channels as specified.
        assertTrue(green(AATheme.START) > red(AATheme.START) && green(AATheme.START) > blue(AATheme.START));
        assertTrue(red(AATheme.LOOP) > 200 && green(AATheme.LOOP) > 180 && blue(AATheme.LOOP) < 80);
        assertTrue(red(AATheme.END) > green(AATheme.END) + 100 && red(AATheme.END) > blue(AATheme.END) + 100);
        assertTrue(blue(AATheme.ZONE_MUSIC) > 200 && green(AATheme.ZONE_MUSIC) > 180 && red(AATheme.ZONE_MUSIC) < 80);
        assertTrue(blue(AATheme.ZONE_AMBIENT) > 200 && red(AATheme.ZONE_AMBIENT) < 100);
        assertTrue(red(AATheme.ZONE_CONDITIONAL) > 220 && blue(AATheme.ZONE_CONDITIONAL) < 80);
        assertTrue(red(AATheme.ZONE_SILENCE) > 200 && green(AATheme.ZONE_SILENCE) < 60);
        // The accent is none of them.
        for (int c : new int[] {AATheme.START, AATheme.LOOP, AATheme.END, AATheme.ZONE_MUSIC, AATheme.ZONE_AMBIENT,
                AATheme.ZONE_CONDITIONAL, AATheme.ZONE_SILENCE}) {
            assertNotEquals(AATheme.ACCENT, c);
            assertTrue(distance(AATheme.ACCENT, c) > 90, "accent too close to " + Integer.toHexString(c));
        }
    }

    @Test
    void textIsReadableOnEverySurface() {
        // WCAG contrast: body text at least 7:1, dimmed text at least 4.5:1, muted captions at least 3:1.
        for (int surface : new int[] {AATheme.BG, AATheme.PANEL, AATheme.RAISED, AATheme.WELL}) {
            assertTrue(contrast(AATheme.TEXT, surface) >= 7.0, "text on " + Integer.toHexString(surface));
            assertTrue(contrast(AATheme.TEXT_DIM, surface) >= 4.5, "dim text on " + Integer.toHexString(surface));
            assertTrue(contrast(AATheme.TEXT_MUTED, surface) >= 3.0, "muted text on " + Integer.toHexString(surface));
        }
        assertTrue(contrast(AATheme.TEXT_ON_ACCENT, AATheme.ACCENT) >= 7.0, "label on the primary button");
        assertTrue(contrast(AATheme.TEXT, AATheme.ACCENT_DIM) >= 7.0, "text on a selected row");
        assertTrue(contrast(AATheme.DANGER_TEXT, AATheme.DANGER_DIM) >= 4.5, "label on the danger button");
        assertTrue(contrast(AATheme.BORDER_DARK, AATheme.START) >= 4.5, "letter on the Start flag");
        assertTrue(contrast(AATheme.BORDER_DARK, AATheme.LOOP) >= 4.5, "letter on the Loop flag");
        assertTrue(contrast(AATheme.BORDER_DARK, AATheme.END) >= 4.5, "letter on the End flag");
    }

    @Test
    void textBufferFeedsTheFontItsCharacters() {
        AATextBuf buf = new AATextBuf(8);
        assertTrue(buf.isEmpty());
        TimeFormat.mmssmmm(buf.clear().sb, 44100 * 61L + 22050, 44100);
        StringBuilder seen = new StringBuilder();
        assertTrue(buf.accept((index, style, codePoint) -> {
            assertEquals(seen.length(), index);
            assertEquals(Style.EMPTY, style);
            seen.appendCodePoint(codePoint);
            return true;
        }));
        assertEquals("01:01.500", seen.toString());
        // The sink can stop the walk early.
        int[] count = {0};
        assertTrue(!buf.accept((index, style, codePoint) -> ++count[0] < 3));
        assertEquals(3, count[0]);
        buf.clear();
        assertTrue(buf.isEmpty());
    }

    private static int red(int argb) {
        return (argb >> 16) & 0xFF;
    }

    private static int green(int argb) {
        return (argb >> 8) & 0xFF;
    }

    private static int blue(int argb) {
        return argb & 0xFF;
    }

    private static double distance(int a, int b) {
        int dr = red(a) - red(b), dg = green(a) - green(b), db = blue(a) - blue(b);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    private static double luminance(int argb) {
        return 0.2126 * channel(red(argb)) + 0.7152 * channel(green(argb)) + 0.0722 * channel(blue(argb));
    }

    private static double channel(int value) {
        double c = value / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }
}
