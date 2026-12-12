package AutoHotkey;

import Markdown.Extensions.ColorTag.ColorTagPreprocessor;
import Markdown.Extensions.ColorTag.VibgyorMapping;

import javax.swing.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Color Cycle: select a color-tagged span (pipes included) and press Ctrl+Alt+0 to advance its
 * color through v -> i -> b -> g -> y -> o -> r -> v. Ctrl+Alt+Shift+0 goes backward.
 *
 * Only the selection is touched. If the selection's tag syntax isn't fully valid (unclosed tag,
 * partial span, stray tag outside any span, no span at all) the key does nothing.
 *
 * Span detection reuses ColorTagPreprocessor.PATTERN, so the editor and the renderer can never
 * disagree on what a valid tag is. Content inside a span is left untouched (different-color
 * nesting doesn't render anyway), so only the outer span's color changes.
 */
public class ColorCycle {

    private ColorCycle() {}

    // Any single tag token, used to spot stray/unmatched tags outside valid spans.
    private static final Pattern ANY_TAG = Pattern.compile("\\|[vibgyor]\\|");

    public static void attach(JTextArea area) {
        InputMap im = area.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap am = area.getActionMap();

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_0, InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK), "colorCycleNext");
        am.put("colorCycleNext", new CycleAction(area, true));

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_0, InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK), "colorCyclePrev");
        am.put("colorCyclePrev", new CycleAction(area, false));
    }

    /**
     * Pure core: returns the selection with every span's color advanced, or null if the
     * selection is not fully valid (caller should then do nothing).
     */
    public static String cycle(String selected, boolean forward) {
        if (selected == null || selected.isEmpty()) return null;

        Matcher m = ColorTagPreprocessor.PATTERN.matcher(selected);
        StringBuilder out = new StringBuilder();
        int last = 0;
        int spans = 0;

        while (m.find()) {
            String gap = selected.substring(last, m.start());
            if (ANY_TAG.matcher(gap).find()) return null; // stray tag between spans

            char color = m.group(1).charAt(0);
            char next = forward ? VibgyorMapping.nextLetter(color) : VibgyorMapping.previousLetter(color);

            out.append(gap)
                    .append('|').append(next).append('|')
                    .append(m.group(2))
                    .append('|').append(next).append('|');
            last = m.end();
            spans++;
        }

        String tail = selected.substring(last);
        if (spans == 0 || ANY_TAG.matcher(tail).find()) return null; // nothing to cycle, or stray tag after last span

        return out.append(tail).toString();
    }

    private static class CycleAction extends AbstractAction {
        private final JTextArea area;
        private final boolean forward;

        CycleAction(JTextArea area, boolean forward) {
            this.area = area;
            this.forward = forward;
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            int start = area.getSelectionStart();
            int end = area.getSelectionEnd();
            if (start == end) return;

            String selected = area.getSelectedText();
            String result = cycle(selected, forward);
            if (result == null) return;

            area.replaceRange(result, start, end);

            // invokeLater so it lands after DialogFieldKit.attachAutoGrow's own queued caret reset
            int newEnd = start + result.length();
            SwingUtilities.invokeLater(() -> area.select(start, newEnd));
        }
    }
}