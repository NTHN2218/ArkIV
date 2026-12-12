package Markdown.Extensions.ColorTag;

/**
 * Single source of truth for the VIBGYOR letter <-> digit mapping and order, shared between
 * ColorTagPreprocessor (letter -> digit), ColorTagDelimiterProcessor (digit -> letter), and
 * AutoHotkey.ColorCycle (next/previous letter in the spectrum).
 *
 * Public so ColorCycle (package AutoHotkey) can use it.
 */
public final class VibgyorMapping {

    private VibgyorMapping() {}

    private static final String ORDER = "vibgyor";

    static int digitFor(char letter) {
        return switch (letter) {
            case 'v' -> 1; // violet
            case 'i' -> 2; // indigo
            case 'b' -> 3; // blue
            case 'g' -> 4; // green
            case 'y' -> 5; // yellow
            case 'o' -> 6; // orange
            case 'r' -> 7; // red
            default -> 0; // unreachable -- callers only pass letters already matched by the regex
        };
    }

    static char letterFor(int digit) {
        return switch (digit) {
            case 1 -> 'v';
            case 2 -> 'i';
            case 3 -> 'b';
            case 4 -> 'g';
            case 5 -> 'y';
            case 6 -> 'o';
            case 7 -> 'r';
            default -> '?'; // unreachable -- digit always comes from our own validated 1-7 range
        };
    }

    /** Next color in v-i-b-g-y-o-r order, wrapping r -> v. Unknown letters are returned unchanged. */
    public static char nextLetter(char letter) {
        int i = ORDER.indexOf(letter);
        return i < 0 ? letter : ORDER.charAt((i + 1) % ORDER.length());
    }

    /** Previous color, wrapping v -> r. Unknown letters are returned unchanged. */
    public static char previousLetter(char letter) {
        int i = ORDER.indexOf(letter);
        return i < 0 ? letter : ORDER.charAt((i - 1 + ORDER.length()) % ORDER.length());
    }
}