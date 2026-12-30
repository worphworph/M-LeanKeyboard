package com.liskovsoft.leankeyboard.ime;

/** Compact optical side bearings in device pixels, independent of the font's space glyph. */
final class PreviewCaretMetrics {
    final int sidePx, linePx, advancePx;
    PreviewCaretMetrics(float density) {
        sidePx=Math.max(1,Math.round(density));
        linePx=Math.max(1,Math.round(density));
        advancePx=sidePx*2+linePx;
    }
}
