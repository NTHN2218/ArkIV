package utilities;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decides how wide a dialog input-Area should be, in monospaced columns.
 * Pure logic (no Swing); the caller converts columns to pixels.
 */
public class DialogWidthCalculator {

    public static final int TAB_SIZE = 4; // the input-Area must use the same value

    private static final int MIN_WRAPPED_LINES = 2;
    private static final double PERCENTILE = 0.90;
    private static final double[] STEPS = {1.25, 1.50, 1.75}; // multiples of baseColumns

    private DialogWidthCalculator() {}

    /**
     * @param text           raw text of the input-Area
     * @param tabSize        tab stop interval in columns
     * @param baseColumns    default width of the input-Area
     * @param currentColumns width right now (== baseColumns on open)
     * @param capColumns     widest allowed (about 85% of the main window)
     * @return new width in columns, never smaller than currentColumns (grow-only)
     */
    public static int recommendColumns(String text, int tabSize, int baseColumns,
                                       int currentColumns, int capColumns) {
        int largest = (int) Math.round(baseColumns * STEPS[STEPS.length - 1]);
        int maxColumns = Math.min(largest, capColumns);

        // Only lines that wrap now and that widening is meant for
        List<Integer> wrapped = wrappedWidths(text, tabSize, currentColumns, maxColumns);
        if (wrapped.size() < MIN_WRAPPED_LINES) return currentColumns;

        int target = percentile(wrapped, PERCENTILE);
        int snapped = snapToStep(target, baseColumns);
        return Math.max(currentColumns, Math.min(snapped, capColumns));
    }

    /**
     * Column widths (tabs expanded) of the lines wider than currentColumns.
     * Unindented lines too long to fit even at maxColumns are prose paragraphs:
     * they wrap anyway, so they don't count.
     */
    static List<Integer> wrappedWidths(String text, int tabSize, int currentColumns, int maxColumns) {
        List<Integer> widths = new ArrayList<>();
        if (text == null) return widths;
        for (String line : text.split("\\R")) {
            if (line.isBlank()) continue;
            int width = columnsOf(line, tabSize);
            boolean prose = !Character.isWhitespace(line.charAt(0)) && width > maxColumns;
            if (width > currentColumns && !prose) widths.add(width);
        }
        return widths;
    }

    static int columnsOf(String line, int tabSize) {
        int col = 0;
        for (int i = 0; i < line.length(); ) {
            int cp = line.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\t') {
                col += tabSize - (col % tabSize);
            } else if (!isZeroWidth(cp)) {
                col += Character.isSupplementaryCodePoint(cp) ? 2 : 1; // emoji are roughly double width
            }
        }
        return col;
    }

    private static boolean isZeroWidth(int cp) {
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.FORMAT; // includes zero-width joiner
    }

    /** Nearest-rank percentile. */
    static int percentile(List<Integer> widths, double p) {
        List<Integer> sorted = new ArrayList<>(widths);
        Collections.sort(sorted);
        int rank = (int) Math.ceil(p * sorted.size());
        return sorted.get(Math.max(0, rank - 1));
    }

    /** Smallest step that fits target; the largest step if none does. */
    static int snapToStep(int target, int baseColumns) {
        int columns = baseColumns;
        for (double step : STEPS) {
            columns = (int) Math.round(baseColumns * step);
            if (columns >= target) break;
        }
        return columns;
    }

    // ── Test harness ─────────────────────────────────────────────────
    public static void main(String[] args) {
        String shortLine = "- item";
        String longLine = "x".repeat(110);

        String indented = "\t" + "z".repeat(300);
        String prose = "z".repeat(300);

        check("empty", "", 80, 80, 150, 80);
        check("short lines", "a\n\t- b\n\t\t- c", 80, 80, 150, 80);
        check("single long line", longLine, 80, 80, 150, 80);
        check("1 long line in 10", (shortLine + "\n").repeat(9) + longLine, 80, 80, 150, 80);
        check("2 long lines in 30", (shortLine + "\n").repeat(28) + (longLine + "\n").repeat(2), 80, 80, 150, 120);
        check("3 long lines in 6", (shortLine + "\n" + longLine + "\n").repeat(3), 80, 80, 150, 120);
        check("deep indent with tabs", ("\t".repeat(6) + "y".repeat(70) + "\n").repeat(3), 80, 80, 150, 100);
        check("prose paragraphs", (prose + "\n\n").repeat(3), 80, 80, 150, 80);
        check("long indented lines", (indented + "\n").repeat(3), 80, 80, 150, 140);
        check("window cap", (indented + "\n").repeat(3), 80, 80, 110, 110);
        check("window narrower than base", (longLine + "\n").repeat(3), 80, 80, 70, 80);
        check("1 outlier in 12 wrapped", (("a".repeat(95)) + "\n").repeat(11) + indented, 80, 80, 150, 100);
        check("grow-only", shortLine, 80, 120, 150, 120);
        check("CRLF input", longLine + "\r\n" + longLine, 80, 80, 150, 120);
    }

    private static void check(String name, String text, int base, int current, int cap, int expected) {
        int got = recommendColumns(text, TAB_SIZE, base, current, cap);
        System.out.println((got == expected ? "PASS " : "FAIL ") + name + " -> " + got
                + (got == expected ? "" : " (expected " + expected + ")"));
    }
}