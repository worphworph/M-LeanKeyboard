package com.liskovsoft.leankeyboard.addons.theme;

/** Resolved semantic keyboard colors; no independently chosen clipboard colors. */
public final class KeyboardThemePalette {
    public final int keyboardBackground;
    public final int candidateBackground;
    public final int enterText;
    public final int keyText;
    public final int candidateText;
    public final int selector;
    public final int selectorFocus;

    public KeyboardThemePalette(int keyboardBackground, int candidateBackground, int enterText,
                                int keyText, int candidateText, int selector, int selectorFocus) {
        this.keyboardBackground = keyboardBackground;
        this.candidateBackground = candidateBackground;
        this.enterText = enterText;
        this.keyText = keyText;
        this.candidateText = candidateText;
        this.selector = selector;
        this.selectorFocus = selectorFocus;
    }

    /** Elevated clipboard surfaces are derived from the actual keyboard and text colors.
     * Dark themes lighten; light themes darken. No independent colors or changes to the keyboard. */
    public int cardBackground() { return elevatedSurface(20); } // ~8%: subtle elevation
    public int footerBackground() { return elevatedSurface(30); } // ~12%: slightly raised footer
    public int cardStroke() { return composite(selector, cardBackground()); }
    public int footerStroke() { return composite(selector, footerBackground()); }
    public int focusedStroke() { return keyText; }
    public int linkedSelectionStroke() { return enterText; }
    public int focusedBackground() { return focusedSurface(cardBackground()); }
    public int focusedFooterBackground() { return focusedSurface(footerBackground()); }

    private int elevatedSurface(int alpha) {
        int rgb = keyText & 0xffffff;
        int fill = composite((alpha << 24) | rgb, keyboardBackground);
        // Keep small text legible even if a future theme has only modest baseline contrast.
        while (alpha > 0 && contrast(keyText, fill) < 4.5) {
            alpha = Math.max(0, alpha - 4);
            fill = composite((alpha << 24) | rgb, keyboardBackground);
        }
        return fill;
    }

    /** A semantic action label uses the existing input-preview or Enter accent.
     * Blend toward the existing key text only as necessary for legibility. */
    public int footerActionText(boolean editorAction, boolean focused) {
        int background = focused ? focusedFooterBackground() : footerBackground();
        int accent = editorAction ? candidateText : enterText;
        int rgb = keyText & 0xffffff;
        for (int alpha = 0; alpha <= 255; alpha = Math.min(255, alpha + 12)) {
            int color = composite((alpha << 24) | rgb, accent);
            if (contrast(color, background) >= 4.5 || alpha == 255) return color;
        }
        return keyText;
    }

    private int focusedSurface(int surface) {
        int alpha = (selectorFocus >>> 24) & 255;
        int rgb = selectorFocus & 0xffffff;
        int fill = composite(selectorFocus, surface);
        // Retain the configured focus selector; reduce alpha only to protect text contrast.
        while (alpha > 0 && contrast(keyText, fill) < 4.5) {
            alpha = Math.max(0, alpha - 8);
            fill = composite((alpha << 24) | rgb, surface);
        }
        // An already light elevated surface may leave no safe room for additional light.
        // In that case use a slightly darker/lighter keyboard-derived shade and retain the focus outline.
        return fill == surface ? composite(0x40000000 | (keyboardBackground & 0xffffff), surface) : fill;
    }

    private static int composite(int over, int under) {
        int alpha = over >>> 24, inv = 255 - alpha;
        int result = 0xff000000;
        for (int shift : new int[]{16,8,0}) {
            int a = (over >>> shift) & 255, b = (under >>> shift) & 255;
            result |= ((a * alpha + b * inv + 127) / 255) << shift;
        }
        return result;
    }

    static double contrast(int first, int second) {
        double a = luminance(first), b = luminance(second);
        return (Math.max(a,b)+0.05)/(Math.min(a,b)+0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * channel((color >>> 16)&255) +
            0.7152 * channel((color >>> 8)&255) + 0.0722 * channel(color&255);
    }

    private static double channel(int value) {
        double c = value/255.0;
        return c <= 0.04045 ? c/12.92 : Math.pow((c+0.055)/1.055,2.4);
    }
}
