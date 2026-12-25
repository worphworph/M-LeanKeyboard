package com.liskovsoft.leankeyboard.addons.theme;

/** Resolved semantic keyboard colors; no independently chosen clipboard colors. */
public final class KeyboardThemePalette {
    public final int keyboardBackground;
    public final int candidateBackground;
    public final int enterText;
    public final int keyText;
    public final int candidateText;
    public final int copyText;
    public final int selector;
    public final int selectorFocus;

    public KeyboardThemePalette(int keyboardBackground, int candidateBackground, int enterText,
                                int keyText, int candidateText, int copyText, int selector, int selectorFocus) {
        this.keyboardBackground = keyboardBackground;
        this.candidateBackground = candidateBackground;
        this.enterText = enterText;
        this.keyText = keyText;
        this.candidateText = candidateText;
        this.copyText = copyText;
        this.selector = selector;
        this.selectorFocus = selectorFocus;
    }

    /** Subtle 5% elevation toward the native key-label tone; dark themes lighten,
     * light themes darken. The panel itself stays the exact keyboard color. */
    public int cardBackground() { return composite((13 << 24) | (keyText & 0x00ffffff), keyboardBackground); }
    public int headerBackground() { return candidateBackground; }
    public int cardStroke() { return selector; }
    public int headerStroke() { return selector; }
    // Exact existing key-label color gives a clear outline around the native selector.
    public int focusedStroke() { return keyText; }

    /** Preserve the native selector center color and 15% alpha, using the same
     * rounded shape as the idle surface instead of a differently shaped nine-patch. */
    public int focusedBackground() { return composite(selector,cardBackground()); }
    public int focusedHeaderBackground() { return composite(selector,headerBackground()); }

    public int headerActionAccent(int action){
        if(action==0)return enterText; // keyboard Enter/paste
        if(action==5)return copyText; // keyboard Copy button's actual original color
        if(action==6)return candidateText; // native preview/editor
        return keyText;
    }
    public int headerActionText(int action,boolean focused){
        int background=focused?focusedHeaderBackground():headerBackground();
        int accent=headerActionAccent(action);
        // Keep the exact native accent in the focus outline, but not unreadable small text.
        return contrast(accent,background)>=4.5?accent:keyText;
    }
    public int headerFocusedStroke(int action){
        int accent=headerActionAccent(action);
        return contrast(accent,focusedHeaderBackground())>=3.0?accent:focusedStroke();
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
