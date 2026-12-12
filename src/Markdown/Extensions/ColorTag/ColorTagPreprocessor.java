package Markdown.Extensions.ColorTag;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ColorTagPreprocessor {

    private ColorTagPreprocessor() {}

    /** Private-use chars: never whitespace/punctuation for CommonMark flanking, never typed by users. */
    public static final char PAD   = '\uE000'; // sits before every closer so it is always right-flanking
    public static final char DELIM = '\uE001'; // the actual delimiter character

    public static final Pattern PATTERN = Pattern.compile("\\|([vibgyor])\\|(.*?)\\|\\1\\|");
    private static final Pattern LEAKED  = Pattern.compile(PAD + "?" + DELIM + "([1-7])");

    public static String preprocess(String rawText) {
        if (rawText == null || rawText.indexOf('|') == -1) {
            return rawText;
        }

        Matcher matcher = PATTERN.matcher(rawText);
        StringBuilder result = new StringBuilder();
        int lastEnd = 0;

        while (matcher.find()) {
            result.append(rawText, lastEnd, matcher.start());

            int digit = VibgyorMapping.digitFor(matcher.group(1).charAt(0));
            result.append(DELIM).append(digit)                 // opener
                    .append(matcher.group(2))
                    .append(PAD).append(DELIM).append(digit);    // closer, padded

            lastEnd = matcher.end();
        }
        result.append(rawText, lastEnd, rawText.length());
        return result.toString();
    }

    /** Turns markers from spans the parser rejected back into the user's |g| form. */
    public static String restoreLeaked(String s) {
        if (s.indexOf(DELIM) < 0 && s.indexOf(PAD) < 0) return s;

        Matcher m = LEAKED.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            int digit = m.group(1).charAt(0) - '0';
            m.appendReplacement(sb, Matcher.quoteReplacement("|" + VibgyorMapping.letterFor(digit) + "|"));
        }
        m.appendTail(sb);
        return sb.toString().replace(String.valueOf(PAD), "");
    }
}