package com.liskovsoft.leankeyboard.ime;

/** UTF-16 count for one previous whitespace-delimited word, including trailing spaces. */
final class WordDeleteRange {
    private WordDeleteRange() {}

    static int charsToDelete(CharSequence before) {
        int end = before.length(), i = end;
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (cp == '\n' || cp == '\r' || (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp))) break;
            i -= Character.charCount(cp);
        }
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) break;
            i -= Character.charCount(cp);
        }
        return end - i;
    }

    static int lineBefore(CharSequence before) {
        int i = before.length();
        while (i > 0 && before.charAt(i - 1) != '\n' && before.charAt(i - 1) != '\r') i--;
        return before.length() - i;
    }

    static int lineAfter(CharSequence after) {
        int i = 0;
        while (i < after.length() && after.charAt(i) != '\n' && after.charAt(i) != '\r') i++;
        return i;
    }
}
