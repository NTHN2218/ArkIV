package Markdown.Extensions.ColorTag;

import org.commonmark.node.Node;
import org.commonmark.node.Nodes;
import org.commonmark.node.SourceSpans;
import org.commonmark.node.Text;
import org.commonmark.parser.delimiter.DelimiterProcessor;
import org.commonmark.parser.delimiter.DelimiterRun;

public class ColorTagDelimiterProcessor implements DelimiterProcessor {

    @Override public char getOpeningCharacter() { return ColorTagPreprocessor.DELIM; }
    @Override public char getClosingCharacter() { return ColorTagPreprocessor.DELIM; }
    @Override public int getMinLength() { return 1; }

    @Override
    public int process(DelimiterRun openingRun, DelimiterRun closingRun) {
        if (openingRun.length() != 1 || closingRun.length() != 1) {
            return 0;
        }

        Text opener = openingRun.getOpener();
        Text closer = closingRun.getCloser();

        Node afterOpener = opener.getNext();
        Node afterCloser = closer.getNext();
        if (!(afterOpener instanceof Text) || !(afterCloser instanceof Text)) {
            return 0;
        }

        Text openDigitNode = (Text) afterOpener;
        Text closeDigitNode = (Text) afterCloser;
        String openLiteral = openDigitNode.getLiteral();
        String closeLiteral = closeDigitNode.getLiteral();
        if (openLiteral.isEmpty() || closeLiteral.isEmpty()) {
            return 0;
        }

        char openDigit = openLiteral.charAt(0);
        char closeDigit = closeLiteral.charAt(0);
        if (!isValidDigit(openDigit) || !isValidDigit(closeDigit) || openDigit != closeDigit) {
            return 0;
        }

        stripLeadingChar(openDigitNode);

        // The preprocessor put a PAD char right before the closer -- remove it (after the opener
        // digit strip, since empty content makes both the same node).
        Node beforeCloser = closer.getPrevious();
        if (beforeCloser instanceof Text t && t.getLiteral().endsWith(String.valueOf(ColorTagPreprocessor.PAD))) {
            stripTrailingChar(t);
        }

        stripLeadingChar(closeDigitNode);

        int colorNumber = openDigit - '0';
        String delimiterLabel = "|" + VibgyorMapping.letterFor(colorNumber) + "|";
        Node colorSpan = new ColorSpan(colorNumber, delimiterLabel);

        SourceSpans sourceSpans = new SourceSpans();
        sourceSpans.addAllFrom(openingRun.getOpeners(1));

        for (Node node : Nodes.between(opener, closer)) {
            colorSpan.appendChild(node);
            sourceSpans.addAll(node.getSourceSpans());
        }

        sourceSpans.addAllFrom(closingRun.getClosers(1));
        colorSpan.setSourceSpans(sourceSpans.getSourceSpans());

        opener.insertAfter(colorSpan);
        return 1;
    }

    private boolean isValidDigit(char c) {
        return c >= '1' && c <= '7';
    }

    private void stripLeadingChar(Text node) {
        String literal = node.getLiteral();
        if (literal.length() <= 1) node.unlink();
        else node.setLiteral(literal.substring(1));
    }

    private void stripTrailingChar(Text node) {
        String literal = node.getLiteral();
        if (literal.length() <= 1) node.unlink();
        else node.setLiteral(literal.substring(0, literal.length() - 1));
    }
}