package Markdown;

import Markdown.Extensions.ColorTag.ColorSpan;
import Markdown.Extensions.RightAlign.RightAlign;
import org.commonmark.node.*;
import org.commonmark.ext.task.list.items.TaskListItemMarker;
import org.commonmark.node.SourceSpan;
import org.commonmark.node.OrderedList;

import java.util.List;

import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import javax.swing.text.TabSet;
import javax.swing.text.TabStop;
import javax.swing.text.StyleContext;
import java.awt.Color;
import java.awt.Font;
import utilities.UniversalThemes;

import java.util.ArrayDeque;
import java.util.Deque;

public class MarkdownVisitor extends AbstractVisitor {

    // Swing sizes the right-tab gap from integer-rounded widths but lays the row out with float
    // widths, so a stop exactly at the view width overflows by a fraction of a pixel and the
    // last word wraps. Pull the stop in a few px so the row always fits. Raise (more negative)
    // if wrapping still happens, lower toward 0 if the gap to the edge looks too big.
    private static final int RIGHT_EDGE_ADJUST_PX = -4;

    private final StyledDocument doc;
    private final Deque<SimpleAttributeSet> attributeStack = new ArrayDeque<>();
    private final int rightEdgePx; // <= 0 means unknown -> right-align spans render inline
    private final boolean hideMarkers; // true = syntax markers are never inserted into the document
    private final boolean hangingIndent; // true = list items get nesting + hanging-indent paragraph attributes
    private int insertOffset;
    private boolean commentMode = false;

    // -- List indentation ------------------------------------------------
    // Nested list items start under the parent's text; wrapped lines align under the item's own text.
    // Per item: FirstLineIndent = -markerPx, LeftIndent = parentContentIndent + markerPx (clamped).
    private static final float MAX_INDENT_FRACTION = 0.5f; // LeftIndent never exceeds this share of the content width
    private static final StyleContext METRICS_CONTEXT = StyleContext.getDefaultStyleContext();

    private static final class ItemFrame {
        final int itemStart;      // doc offset where the item's marker starts (= start of its first Swing paragraph)
        final int markerPx;       // measured width of the item's marker ("bullet ", "3. ", "[ ] ")
        final int contentIndent;  // LeftIndent for this item's text and for its children's base
        boolean firstParagraphPending = true;

        ItemFrame(int itemStart, int markerPx, int contentIndent) {
            this.itemStart = itemStart;
            this.markerPx = markerPx;
            this.contentIndent = contentIndent;
        }
    }

    private final Deque<ItemFrame> itemFrames = new ArrayDeque<>();

    // LeftIndent of the list-item paragraph currently being visited (0 outside list items). Swing measures a tab
    // stop from the paragraph's left indent, so a right-align stop must be pulled in by this much to stay flush.
    private int paragraphLeftIndent = 0;

    public MarkdownVisitor(StyledDocument doc) {
        this(doc, -1, false, false);
    }

    public MarkdownVisitor(StyledDocument doc, int contentWidthPx) {
        this(doc, contentWidthPx, false, false);
    }

    public MarkdownVisitor(StyledDocument doc, int contentWidthPx, boolean hideMarkers) {
        this(doc, contentWidthPx, hideMarkers, false);
    }

    public MarkdownVisitor(StyledDocument doc, int contentWidthPx, boolean hideMarkers, boolean hangingIndent) {
        this.doc = doc;
        this.rightEdgePx = contentWidthPx;
        this.hideMarkers = hideMarkers;
        this.hangingIndent = hangingIndent;
        this.insertOffset = 0;
        attributeStack.push(MarkdownStyles.getPlainAttributes());
    }

    private SimpleAttributeSet currentAttributes() {
        return attributeStack.peek();
    }

    private void insertText(String text) {
        insertText(text, currentAttributes(), "txt");
    }

    private void insertText(String text, AttributeSet attrs) {
        insertText(text, attrs, "mark");
    }

    private void insertText(String text, AttributeSet attrs, String tag) {
        if (text == null || text.isEmpty()) return;
        if (commentMode) attrs = dimForComment(attrs);
        try {
            doc.insertString(insertOffset, text, attrs);
            MarkdownDebug.log("[MD] " + insertOffset + "+" + text.length() + " " + tag + " " + preview(text));
            insertOffset += text.length();
        } catch (BadLocationException e) {
            System.err.println("[MarkdownVisitor] insertString failed at offset " + insertOffset + ": " + e.getMessage());
        }
    }

    // Single choke point for every syntax marker (#, **, *, |v|, ::, `, //). In marker-free mode the
    // marker never enters the document at all, instead of being drawn at 1pt in a near-background colour.
    private void insertMarker(String marker) {
        if (hideMarkers) return;
        insertText(marker, MarkdownStyles.getMutedAttributes());
    }

    // Inside a comment, force the dim foreground on top of whatever bold/color/code set.
// Muted markers (DIMMED_TEXT, size 1) are left alone so they stay near-invisible.
    private AttributeSet dimForComment(AttributeSet attrs) {
        if (UniversalThemes.DIMMED_TEXT.equals(StyleConstants.getForeground(attrs))) return attrs;
        SimpleAttributeSet copy = MarkdownStyles.copyOf(attrs);
        StyleConstants.setForeground(copy, UniversalThemes.DISABLED_TEXT);
        return copy;
    }

    private String preview(String text) {
        String escaped = text.replace("\n", "\\n");
        return escaped.length() > 20 ? "\"" + escaped.substring(0, 20) + "...\"" : "\"" + escaped + "\"";
    }

    @Override
    public void visit(Heading heading) {
        String marker = "#".repeat(heading.getLevel()) + " ";
        insertMarker(marker);

        attributeStack.push(MarkdownStyles.getHeadingAttributes(heading.getLevel()));
        visitChildren(heading);
        attributeStack.pop();

        insertText("\n");
        if (heading.getNext() != null) insertText("\n");
    }

    @Override
    public void visit(StrongEmphasis strongEmphasis) {
        String delimiter = strongEmphasis.getOpeningDelimiter() != null ? strongEmphasis.getOpeningDelimiter() : "**";
        insertMarker(delimiter);

        SimpleAttributeSet boldAttrs = MarkdownStyles.copyOf(currentAttributes());
        MarkdownStyles.applyBold(boldAttrs);
        attributeStack.push(boldAttrs);
        visitChildren(strongEmphasis);
        attributeStack.pop();

        String closing = strongEmphasis.getClosingDelimiter() != null ? strongEmphasis.getClosingDelimiter() : "**";
        insertMarker(closing);
    }

    @Override
    public void visit(Emphasis emphasis) {
        String delimiter = emphasis.getOpeningDelimiter() != null ? emphasis.getOpeningDelimiter() : "*";
        insertMarker(delimiter);

        SimpleAttributeSet italicAttrs = MarkdownStyles.copyOf(currentAttributes());
        MarkdownStyles.applyItalic(italicAttrs);
        attributeStack.push(italicAttrs);
        visitChildren(emphasis);
        attributeStack.pop();

        String closing = emphasis.getClosingDelimiter() != null ? emphasis.getClosingDelimiter() : "*";
        insertMarker(closing);
    }

    @Override
    public void visit(Paragraph paragraph) {
        int paragraphStart = insertOffset;
        if (hangingIndent && !itemFrames.isEmpty() && paragraph.getParent() instanceof ListItem) {
            paragraphLeftIndent = itemFrames.peek().contentIndent;
        }
        boolean lineStart = true;
        Node child = paragraph.getFirstChild();
        while (child != null) {
            if (lineStart && child instanceof Text t && t.getLiteral().startsWith("//")) {
                beginComment(t.getLiteral());
            } else {
                if (child instanceof SoftLineBreak || child instanceof HardLineBreak) endComment();
                child.accept(this);
            }
            lineStart = child instanceof SoftLineBreak || child instanceof HardLineBreak;
            child = child.getNext();
        }
        endComment();
        paragraphLeftIndent = 0;

        insertText("\n");
        if (needsBlankLineAfter(paragraph)) insertText("\n");

        // Must run AFTER the terminating "\n" is in: Swing copies a paragraph's attributes onto the
        // paragraph created by a split, so applying earlier would leak the indent into what follows.
        applyListIndent(paragraph, paragraphStart);
    }

    // Blank line after a paragraph. Default (unchanged): any next sibling -> blank line.
    // With list indentation on, a list-item paragraph followed by its own nested list gets a blank line
    // only if the raw text had one between them, so "- Fixes" directly above its children stays tight.
    private boolean needsBlankLineAfter(Paragraph paragraph) {
        Node next = paragraph.getNext();
        if (next == null) return false;
        if (hangingIndent && next instanceof ListBlock && paragraph.getParent() instanceof ListItem) {
            return hasBlankLineBetween(paragraph, next);
        }
        return true;
    }

    // "// text": the "//" (plus one following space) is muted, the rest of the line is dimmed
// until the next line break. Commonmark already strips leading whitespace on paragraph
// lines, so "   // x" arrives here as "// x".
    private void beginComment(String literal) {
        String rest = literal.substring(2);
        boolean spaceAfter = rest.startsWith(" ");
        insertMarker(spaceAfter ? "// " : "//");
        attributeStack.push(MarkdownStyles.getCommentAttributes());
        commentMode = true;
        insertText(spaceAfter ? rest.substring(1) : rest);
    }

    private void endComment() {
        if (!commentMode) return;
        attributeStack.pop();
        commentMode = false;
    }

    @Override
    public void visit(Text text) {
        insertText(text.getLiteral());
    }

    @Override
    public void visit(BulletList bulletList) {
        visitListItems(bulletList);
    }

    @Override
    public void visit(OrderedList orderedList) {
        visitListItems(orderedList);
    }

    private void visitListItems(ListBlock list) {
        Node item = list.getFirstChild();
        while (item != null) {
            item.accept(this);
            Node next = item.getNext();
            if (next != null && hasBlankLineBetween(item, next)) {
                insertText("\n");
            }
            item = next;
        }
        if (list.getNext() != null) {
            insertText("\n");
        }
    }

    // checks the actual raw source line gap between two specific items, rather than
    // commonmark's isTight() which reports looseness for the WHOLE list if a blank
    // line appears anywhere in it -- we want per-gap accuracy, not a list-wide flag.
    private boolean hasBlankLineBetween(Node a, Node b) {
        List<SourceSpan> aSpans = a.getSourceSpans();
        List<SourceSpan> bSpans = b.getSourceSpans();
        if (aSpans.isEmpty() || bSpans.isEmpty()) return false;

        int aEndLine = aSpans.get(aSpans.size() - 1).getLineIndex();
        int bStartLine = bSpans.get(0).getLineIndex();
        boolean hasBlank = (bStartLine - aEndLine) > 1;

        MarkdownDebug.log("[MD] gap check: itemA endLine=" + aEndLine
                + " itemB startLine=" + bStartLine + " -> blankLine=" + hasBlank);
        return hasBlank;
    }

    //Checklist
    @Override
    public void visit(ListItem listItem) {
        boolean taskItem = isTaskItem(listItem);
        boolean checkedTaskItem = taskItem && ((TaskListItemMarker) listItem.getFirstChild()).isChecked();

        if (checkedTaskItem) {
            attributeStack.push(MarkdownStyles.getCheckedTaskTextAttributes());
        }

        if (hangingIndent) {
            // measured after the checked-text push, so the trailing " " of "[ ] " uses the same attrs it is inserted with
            int markerPx = measureItemMarker(listItem, taskItem, checkedTaskItem);
            int parentIndent = itemFrames.isEmpty() ? 0 : itemFrames.peek().contentIndent;
            itemFrames.push(new ItemFrame(insertOffset, markerPx, clampContentIndent(parentIndent, markerPx)));
        }

        if (!taskItem) {
            if (listItem.getParent() instanceof OrderedList orderedList) {
                int number = computeOrderedNumber(orderedList, listItem);
                insertText(number + ". ", MarkdownStyles.getOrderedMarkerAttributes());
            } else {
                insertText("\u2022 ", MarkdownStyles.getBulletAttributes());
            }
        }

        visitChildren(listItem);

        if (hangingIndent) {
            itemFrames.pop();
        }

        if (checkedTaskItem) {
            attributeStack.pop();
        }
    }

    // -- List indentation helpers ----------------------------------------

    private int measure(String text, AttributeSet attrs) {
        Font font = doc.getFont(attrs); // the exact Font Swing's views resolve for these attributes
        return METRICS_CONTEXT.getFontMetrics(font).stringWidth(text);
    }

    // Width of the marker exactly as it is inserted: "bullet " / "N. " / "[ ] " / "[x] ", each part in its own attributes.
    private int measureItemMarker(ListItem listItem, boolean taskItem, boolean checkedTaskItem) {
        if (taskItem) {
            SimpleAttributeSet bracket = MarkdownStyles.getCheckboxBracketAttributes();
            int mid = checkedTaskItem
                    ? measure("x", MarkdownStyles.getCheckboxCheckedMarkAttributes())
                    : measure(" ", bracket);
            return measure("[", bracket) + mid + measure("]", bracket) + measure(" ", currentAttributes());
        }
        if (listItem.getParent() instanceof OrderedList orderedList) {
            int number = computeOrderedNumber(orderedList, listItem);
            return measure(number + ". ", MarkdownStyles.getOrderedMarkerAttributes());
        }
        return measure("\u2022 ", MarkdownStyles.getBulletAttributes());
    }

    // parentIndent + markerPx, capped at ~50% of the content width (only when the width is known).
    // Never below markerPx, so the negative first-line indent can't push the marker off the left edge.
    private int clampContentIndent(int parentIndent, int markerPx) {
        int content = parentIndent + markerPx;
        if (rightEdgePx > 0) {
            int cap = (int) (rightEdgePx * MAX_INDENT_FRACTION);
            if (content > cap) content = Math.max(cap, markerPx);
        }
        return content;
    }

    // Hanging indent for a paragraph that belongs to a list item.
    //  - the item's first paragraph: starts at the marker (itemStart); marker hangs left, text aligns under itself
    //  - any later paragraph in the item: aligned under the item's text, no hang
    private void applyListIndent(Paragraph paragraph, int paragraphStart) {
        if (!hangingIndent || itemFrames.isEmpty() || !(paragraph.getParent() instanceof ListItem)) return;

        ItemFrame frame = itemFrames.peek();
        int offset;
        float firstLine;
        if (frame.firstParagraphPending) {
            offset = frame.itemStart;
            firstLine = -frame.markerPx;
            frame.firstParagraphPending = false;
        } else {
            offset = paragraphStart;
            firstLine = 0;
        }

        SimpleAttributeSet paragraphAttrs = new SimpleAttributeSet();
        StyleConstants.setLeftIndent(paragraphAttrs, frame.contentIndent);
        StyleConstants.setFirstLineIndent(paragraphAttrs, firstLine);

        doc.setParagraphAttributes(offset, 1, paragraphAttrs, false); // merge, never replace
    }

    private int computeOrderedNumber(OrderedList list, ListItem item) {
        int number = list.getMarkerStartNumber() != null ? list.getMarkerStartNumber() : 1;
        Node sibling = list.getFirstChild();
        while (sibling != null && sibling != item) {
            number++;
            sibling = sibling.getNext();
        }
        return number;
    }

    private boolean isTaskItem(ListItem listItem) {
        return listItem.getFirstChild() instanceof TaskListItemMarker;
    }

    @Override
    public void visit(CustomNode customNode) {
        if (customNode instanceof TaskListItemMarker marker) {
            insertText("[", MarkdownStyles.getCheckboxBracketAttributes());
            if (marker.isChecked()) {
                insertText("x", MarkdownStyles.getCheckboxCheckedMarkAttributes());
            } else {
                insertText(" ", MarkdownStyles.getCheckboxBracketAttributes());
            }
            insertText("]", MarkdownStyles.getCheckboxBracketAttributes());
            insertText(" ");
        } else if (customNode instanceof ColorSpan colorSpan) {
            insertMarker(colorSpan.getOpeningDelimiter());
            SimpleAttributeSet colorAttrs = MarkdownStyles.copyOf(currentAttributes());
            MarkdownStyles.applyColorTag(colorAttrs, colorSpan.getColorNumber());
            attributeStack.push(colorAttrs);
            visitChildren(colorSpan);
            attributeStack.pop();

            insertMarker(colorSpan.getClosingDelimiter());
        } else if (customNode instanceof RightAlign rightAlign) {
            visitRightAlign(rightAlign);
        } else {
            visitChildren(customNode);
        }
    }

    @Override
    public void visit(Code code) {
        String literal = code.getLiteral();
        String ticks = "`".repeat(longestBacktickRun(literal) + 1);

        SimpleAttributeSet chip = MarkdownStyles.copyOf(currentAttributes());
        MarkdownStyles.applyInlineCode(chip);

        insertMarker(ticks);
        insertText(" ", chip);          // left padding, carries the background
        insertText(literal, chip);
        insertText(" ", chip);          // right padding
        insertMarker(ticks);
    }

    private int longestBacktickRun(String s) {
        int max = 0, run = 0;
        for (int i = 0; i < s.length(); i++) {
            run = (s.charAt(i) == '`') ? run + 1 : 0;
            max = Math.max(max, run);
        }
        return max;
    }

    // ::text:: -- a "\t" before the span plus a single right-aligned TabStop on the paragraph
    // pushes everything after the tab flush against the right edge. The parser guarantees the
    // span is the last thing on its line, so "everything after the tab" is exactly the span.
    private void visitRightAlign(RightAlign rightAlign) {
        if (rightEdgePx > 0) {
            int tabOffset = insertOffset;
            insertText("\t", currentAttributes(), "tab");
            applyRightTabStop(tabOffset);
        }

        insertMarker(rightAlign.getOpeningDelimiter());
        visitChildren(rightAlign);
        insertMarker(rightAlign.getClosingDelimiter());
    }

    private void applyRightTabStop(int offsetInParagraph) {
        SimpleAttributeSet paragraphAttrs = new SimpleAttributeSet();
        // inside an indented list paragraph the stop is measured from the left indent, so pull it in by that much
        int position = Math.max(1, rightEdgePx + RIGHT_EDGE_ADJUST_PX - paragraphLeftIndent);
        TabStop stop = new TabStop(position, TabStop.ALIGN_RIGHT, TabStop.LEAD_NONE);
        StyleConstants.setTabSet(paragraphAttrs, new TabSet(new TabStop[]{stop}));
        doc.setParagraphAttributes(offsetInParagraph, 1, paragraphAttrs, false);
    }
}