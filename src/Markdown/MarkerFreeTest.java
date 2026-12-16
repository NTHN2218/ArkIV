package Markdown;

import javax.swing.text.DefaultStyledDocument;
import javax.swing.text.StyledDocument;

/** Scratch check for marker-free rendering. Run from where the app normally runs (UniversalThemes needs assets). */
public class MarkerFreeTest {

    private static int failures = 0;

    private static void check(String input, int width, boolean hide, String expected) throws Exception {
        StyledDocument doc = new DefaultStyledDocument();
        MarkdownRenderer.HIDE_MARKERS = hide;
        MarkdownRenderer.render(doc, input, width);
        String shown = doc.getText(0, doc.getLength());
        boolean ok = shown.equals(expected);
        if (!ok) failures++;
        System.out.println((ok ? "PASS " : "FAIL ") + "[hide=" + hide + "] " + esc(input)
                + " -> " + esc(shown) + (ok ? "" : "   expected " + esc(expected)));
    }

    private static String esc(String s) {
        return "\"" + s.replace("\n", "\\n").replace("\t", "\\t") + "\"";
    }

    public static void main(String[] args) throws Exception {
        boolean saved = MarkdownRenderer.HIDE_MARKERS;
        try {
            check("**bold** text", -1, true, "bold text\n");
            check("# Title", -1, true, "Title\n");
            check("*it* and |v|col|v|", -1, true, "it and col\n");
            check("`code`", -1, true, " code \n");
            check("- item", -1, true, "\u2022 item\n");
            check("- [ ] todo", -1, true, "[ ] todo\n");
            check("Buy milk >> due Fri >>", 300, true, "Buy milk \tdue Fri\n");
            check("Buy milk >> due Fri >>", -1, true, "Buy milk due Fri\n");
            check("**unclosed", -1, true, "**unclosed\n");
            check("|v|x|i|", -1, true, "|v|x|i|\n");
            check("// a note", -1, true, "a note\n");
            check("//tight", -1, true, "tight\n");
            // regression: old behaviour
            check("**bold** text", -1, false, "**bold** text\n");
            check("// a note", -1, false, "// a note\n");
        } finally {
            MarkdownRenderer.HIDE_MARKERS = saved;
        }
        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILED");
    }
}