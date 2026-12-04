package net.acousticarchitect.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TimeFormatTest {
    private static String fmt(long frames, int rate) {
        return TimeFormat.mmssmmm(new StringBuilder(), frames, rate).toString();
    }

    @Test
    void zeroAndNegativePrintAsZero() {
        assertEquals("00:00.000", fmt(0, 44100));
        assertEquals("00:00.000", fmt(-5, 44100));
    }

    @Test
    void wholeSecondsAndMinutes() {
        assertEquals("00:01.000", fmt(44100, 44100));
        assertEquals("01:00.000", fmt(44100L * 60, 44100));
        assertEquals("01:32.400", fmt((long) (44100 * 92.4), 44100));
        assertEquals("59:59.000", fmt(48000L * 3599, 48000));
    }

    @Test
    void millisecondsRoundDown() {
        // One frame short of a millisecond boundary must not show the next millisecond.
        assertEquals("00:00.000", fmt(44, 44100));
        assertEquals("00:00.001", fmt(45, 44100));
        assertEquals("00:00.999", fmt(44099, 44100));
        assertEquals("00:00.500", fmt(11025, 22050));
    }

    @Test
    void minutesGrowPastTwoDigits() {
        assertEquals("100:00.000", fmt(44100L * 6000, 44100));
        assertEquals("1234:05.678", TimeFormat.mmssmmmFromMillis(new StringBuilder(), 1234L * 60000 + 5678).toString());
    }

    @Test
    void hugeFrameCountsDoNotOverflow() {
        long frames = Long.MAX_VALUE / 2;
        long expected = frames / 48000 * 1000 + frames % 48000 * 1000 / 48000;
        assertEquals(expected, TimeFormat.millis(frames, 48000));
        assertTrue(fmt(frames, 48000).matches("\\d+:\\d\\d\\.\\d\\d\\d"));
    }

    @Test
    void badSampleRateDoesNotDivideByZero() {
        assertEquals("00:07.000", fmt(7, 0));
        assertEquals("00:07.000", fmt(7, -44100));
    }

    @Test
    void appendsToExistingText() {
        StringBuilder sb = new StringBuilder("Start  ");
        TimeFormat.mmssmmm(sb, 22050, 44100);
        assertEquals("Start  00:00.500", sb.toString());
    }

    @Test
    void stringConvenienceMatches() {
        assertEquals("00:02.250", TimeFormat.mmssmmm(99225, 44100));
    }

    @Test
    void digitsAndGrouping() {
        assertEquals("0", TimeFormat.digits(new StringBuilder(), 0).toString());
        assertEquals("7", TimeFormat.digits(new StringBuilder(), 7).toString());
        assertEquals("1000", TimeFormat.digits(new StringBuilder(), 1000).toString());
        assertEquals("9223372036854775807", TimeFormat.digits(new StringBuilder(), Long.MAX_VALUE).toString());
        assertEquals("0", TimeFormat.grouped(new StringBuilder(), 0).toString());
        assertEquals("999", TimeFormat.grouped(new StringBuilder(), 999).toString());
        assertEquals("1,000", TimeFormat.grouped(new StringBuilder(), 1000).toString());
        assertEquals("44,100", TimeFormat.grouped(new StringBuilder(), 44100).toString());
        assertEquals("4,074,840", TimeFormat.grouped(new StringBuilder(), 4074840).toString());
        assertEquals("12,345,678,901", TimeFormat.grouped(new StringBuilder(), 12345678901L).toString());
    }

    @Test
    void kiloHertz() {
        assertEquals("44.1 kHz", TimeFormat.kiloHertz(new StringBuilder(), 44100).toString());
        assertEquals("48 kHz", TimeFormat.kiloHertz(new StringBuilder(), 48000).toString());
        assertEquals("22 kHz", TimeFormat.kiloHertz(new StringBuilder(), 22050).toString());
        assertEquals("8 kHz", TimeFormat.kiloHertz(new StringBuilder(), 8000).toString());
        assertEquals("11 kHz", TimeFormat.kiloHertz(new StringBuilder(), 11025).toString());
    }

    @Test
    void formattingIntoAReusedBuilderAllocatesNothing() {
        StringBuilder sb = new StringBuilder(32);
        long bytes = Allocations.perCall(200_000, i -> {
            sb.setLength(0);
            TimeFormat.mmssmmm(sb, 1_000_003L * i, 44100);
            sb.append(' ');
            TimeFormat.grouped(sb, 4_074_840L + i);
        });
        assertEquals(0, bytes, "bytes allocated per formatted readout");
    }
}
