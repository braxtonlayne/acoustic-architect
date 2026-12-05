package net.acousticarchitect.client.ui;

import net.minecraft.client.gui.GuiGraphics;

/**
 * 8×8 pixel icons drawn with colour quads.
 *
 * <p>Why not a sprite sheet: these are one-colour glyphs that have to take any state colour (text, dimmed,
 * accent, danger, the three handle colours), sit on the pixel grid at every GUI scale, and survive resource packs
 * that retexture GUIs. Drawn as fills they do all three with no asset to load, and each icon is 6–16 quads in the
 * batch its widget is already drawing.
 *
 * <p>Each icon is written as eight rows of {@code #} and {@code .}, then reduced once to horizontal runs.
 */
public enum AAIcon {
    PLAY(
            ".#......",
            ".###....",
            ".#####..",
            ".#######",
            ".#######",
            ".#####..",
            ".###....",
            ".#......"),
    STOP(
            "........",
            ".######.",
            ".######.",
            ".######.",
            ".######.",
            ".######.",
            ".######.",
            "........"),
    LOOP(
            ".....#..",
            ".######.",
            "#....#.#",
            "#......#",
            "#......#",
            "#.#....#",
            ".######.",
            "..#....."),
    SCISSORS(
            "#.....#.",
            ".#...#..",
            "..#.#...",
            "...#....",
            "..#.#...",
            ".#...#..",
            "#.#.#.#.",
            ".#...#.."),
    PLUS(
            "........",
            "...##...",
            "...##...",
            ".######.",
            ".######.",
            "...##...",
            "...##...",
            "........"),
    MINUS(
            "........",
            "........",
            "........",
            ".######.",
            ".######.",
            "........",
            "........",
            "........"),
    TRASH(
            "...##...",
            "########",
            "........",
            ".######.",
            ".#.##.#.",
            ".#.##.#.",
            ".#.##.#.",
            ".######."),
    SPEAKER(
            "...#....",
            "..##..#.",
            "####...#",
            "####.#.#",
            "####...#",
            "..##..#.",
            "...#....",
            "........"),
    MUTE(
            "...#....",
            "..##....",
            "####.#.#",
            "####..#.",
            "####.#.#",
            "..##....",
            "...#....",
            "........"),
    EYE(
            "........",
            "..####..",
            ".#....#.",
            "#..##..#",
            "#..##..#",
            ".#....#.",
            "..####..",
            "........"),
    FOLDER(
            "........",
            "###.....",
            "########",
            "#......#",
            "#......#",
            "#......#",
            "########",
            "........"),
    CLOSE(
            "........",
            ".#....#.",
            "..#..#..",
            "...##...",
            "...##...",
            "..#..#..",
            ".#....#.",
            "........"),
    CHECK(
            "........",
            ".......#",
            "......#.",
            "#....#..",
            ".#..#...",
            "..##....",
            "........",
            "........"),
    SEARCH(
            ".###....",
            "#...#...",
            "#...#...",
            "#...#...",
            ".###....",
            "....##..",
            ".....##.",
            "........"),
    CHEVRON_DOWN(
            "........",
            "........",
            ".#....#.",
            "..#..#..",
            "...##...",
            "........",
            "........",
            "........"),
    CHEVRON_LEFT(
            "........",
            "....#...",
            "...#....",
            "..#.....",
            "..#.....",
            "...#....",
            "....#...",
            "........"),
    CHEVRON_RIGHT(
            "........",
            "...#....",
            "....#...",
            ".....#..",
            ".....#..",
            "....#...",
            "...#....",
            "........"),
    /** Bars under a ceiling line: normalise to a peak. */
    NORMALIZE(
            "########",
            "........",
            "...#....",
            "...#..#.",
            "#..#..#.",
            "#..#..#.",
            "#..#..#.",
            "........"),
    /** Arrow into a tray: bake to a file. */
    BAKE(
            "...##...",
            "...##...",
            ".######.",
            "..####..",
            "...##...",
            "........",
            "########",
            "........"),
    NOTE(
            "..#####.",
            "..#...#.",
            "..#...#.",
            "..#...#.",
            ".##..##.",
            "###.###.",
            ".#...#..",
            "........"),
    WARNING(
            "...##...",
            "...##...",
            "..####..",
            "..#..#..",
            ".##..##.",
            ".######.",
            "###..###",
            "########"),
    INFO(
            "..####..",
            ".######.",
            "###..###",
            "########",
            "###..###",
            "###..###",
            ".######.",
            "..####.."),
    /** A user silhouette: "this creator". */
    PERSON(
            "..####..",
            "..####..",
            "..####..",
            "...##...",
            ".######.",
            "########",
            "########",
            "........"),
    /** An arrow curling back to the left: undo. */
    UNDO(
            "........",
            "..#.....",
            ".##.....",
            "######..",
            ".##...#.",
            "..#...#.",
            "......#.",
            "...###.."),
    /** An arrow curling forward to the right: redo. */
    REDO(
            "........",
            ".....#..",
            ".....##.",
            "..######",
            ".#...##.",
            ".#...#..",
            ".#......",
            "..###...");

    public static final int SIZE = 8;

    /** Runs packed as {@code x | y << 4 | length << 8}. */
    private final short[] runs;

    AAIcon(String... rows) {
        if (rows.length != SIZE) {
            throw new IllegalArgumentException(name() + " needs " + SIZE + " rows");
        }
        short[] tmp = new short[SIZE * SIZE];
        int n = 0;
        for (int y = 0; y < SIZE; y++) {
            String row = rows[y];
            if (row.length() != SIZE) {
                throw new IllegalArgumentException(name() + " row " + y + " is not " + SIZE + " wide");
            }
            int x = 0;
            while (x < SIZE) {
                if (row.charAt(x) != '#') {
                    x++;
                    continue;
                }
                int start = x;
                while (x < SIZE && row.charAt(x) == '#') {
                    x++;
                }
                tmp[n++] = (short) (start | y << 4 | (x - start) << 8);
            }
        }
        runs = java.util.Arrays.copyOf(tmp, n);
    }

    /** Draws the icon with its top-left corner at {@code x, y}. */
    public void draw(GuiGraphics g, int x, int y, int argb) {
        for (short run : runs) {
            int rx = x + (run & 0xF), ry = y + ((run >> 4) & 0xF);
            AATheme.rect(g, rx, ry, rx + ((run >> 8) & 0xF), ry + 1, argb);
        }
    }

    /** Draws the icon centred in a box. */
    public void drawCentered(GuiGraphics g, int x, int y, int w, int h, int argb) {
        draw(g, x + (w - SIZE) / 2, y + (h - SIZE) / 2, argb);
    }

    /** The bitmap as text, for tests that compare icons. */
    String signature() {
        return java.util.Arrays.toString(runs);
    }

    /** Number of lit pixels, for tests. */
    int pixelCount() {
        int count = 0;
        for (short run : runs) {
            count += (run >> 8) & 0xF;
        }
        return count;
    }
}
