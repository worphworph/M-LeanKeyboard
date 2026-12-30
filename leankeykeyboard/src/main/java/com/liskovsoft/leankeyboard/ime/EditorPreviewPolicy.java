package com.liskovsoft.leankeyboard.ime;

import java.util.Locale;

/** Local preview only. Android InputType/EditorInfo bit values are stable API constants. */
final class EditorPreviewPolicy {
    static final int BEFORE_LIMIT = 96;
    static final int AFTER_LIMIT = 48;
    private static final int CLASS_MASK = 0x0000000f;
    private static final int TEXT_CLASS = 0x00000001;
    private static final int VARIATION_MASK = 0x00000ff0;
    private static final int PASSWORD = 0x00000080;
    private static final int VISIBLE_PASSWORD = 0x00000090;
    private static final int WEB_PASSWORD = 0x000000e0;
    private static final int NO_SUGGESTIONS = 0x00080000;
    private static final int NO_PERSONALIZED_LEARNING = 0x01000000;

    static boolean allowsPreview(int type, int imeOptions, CharSequence... metadata) {
        // Exclude non-text editors, including unflagged numeric PIN entry.
        if ((type & CLASS_MASK) != TEXT_CLASS || (imeOptions & NO_PERSONALIZED_LEARNING) != 0) return false;
        int variation = type & VARIATION_MASK;
        if (variation == PASSWORD || variation == VISIBLE_PASSWORD || variation == WEB_PASSWORD) return false;
        // Extra conservative check for ordinary-looking text fields whose metadata identifies secrets.
        if (metadata != null) for (CharSequence field : metadata) {
            if (field == null) continue;
            String name = field.toString().toLowerCase(Locale.ROOT);
            if (name.contains("password") || name.contains("passcode") || name.contains("passwd") ||
                    name.contains("hasło") || name.contains("haslo") || name.contains("pin code") ||
                    name.contains("pincode") || name.contains("verification code") ||
                    name.contains("security code") || name.contains("card number") || name.contains("passphrase") ||
                    name.contains("one-time") || name.contains("one time") ||
                    name.contains("kod weryfik") || name.matches(".*\\b(pin|otp|pwd|cvv|cvc)\\b.*")) return false;
        }
        return true;
    }

    static boolean allowsSuggestions(int type, int imeOptions, CharSequence... metadata) {
        return (type & NO_SUGGESTIONS) == 0 && allowsPreview(type, imeOptions, metadata);
    }

    static String preview(CharSequence before, CharSequence after) {
        String a = bounded(before, BEFORE_LIMIT, true);
        String b = bounded(after, AFTER_LIMIT, false);
        if (a.isEmpty() && b.isEmpty()) return "";
        return a + "│" + b;
    }

    /** Index of the display-only cursor, including bounded text and any real spaces. */
    static int previewCursorIndex(CharSequence before) {
        return bounded(before, BEFORE_LIMIT, true).length();
    }

    private static String bounded(CharSequence value, int limit, boolean tail) {
        if (value == null) return "";
        int start = tail ? Math.max(0, value.length() - limit) : 0;
        int end = tail ? value.length() : Math.min(value.length(), limit);
        if (start < end && Character.isLowSurrogate(value.charAt(start))) start++;
        if (end > start && Character.isHighSurrogate(value.charAt(end - 1))) end--;
        StringBuilder result = new StringBuilder(end - start);
        for (int i = start; i < end; i++) {
            char ch = value.charAt(i);
            result.append(Character.isISOControl(ch) ? ' ' : ch);
        }
        return result.toString();
    }
}
