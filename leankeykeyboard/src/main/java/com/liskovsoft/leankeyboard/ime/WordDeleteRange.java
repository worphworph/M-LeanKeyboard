package com.liskovsoft.leankeyboard.ime;

/** UTF-16 count for one previous whitespace-delimited word, including trailing spaces. */
final class WordDeleteRange {
    private WordDeleteRange() {}

    static int charsToDelete(CharSequence before) {
        int end = before.length(), i = end;
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp)) break;
            i -= Character.charCount(cp);
        }
        while (i > 0) {
            int cp = Character.codePointBefore(before, i);
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) break;
            i -= Character.charCount(cp);
        }
        return end - i;
    }
}
