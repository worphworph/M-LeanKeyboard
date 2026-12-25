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

    /** The normal keyboard and clipboard share this exact configured palette.
     * Use the themed suggestion surface, existing idle selector for separation,
     * and the existing focused selector over the card. Keep its text readable. */
    public int cardBackground() { return candidateBackground; }
    public int cardStroke() { return composite(selector, candidateBackground); }
    public int focusedStroke() { return keyText; }
    public int linkedSelectionStroke() { return enterText; }

    public int focusedBackground() {
        int alpha = (selectorFocus >>> 24) & 255;
        int rgb = selectorFocus & 0xffffff;
        int fill = composite(selectorFocus, candidateBackground);
        // A translucent light selector over a dark card can wash out small text.
        // Reduce only its own alpha, never introduce a new hue or change text.
        while (alpha > 0 && contrast(keyText, fill) < 4.5) {
            alpha = Math.max(0, alpha - 8);
            fill = composite((alpha << 24) | rgb, candidateBackground);
        }
        return fill;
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
