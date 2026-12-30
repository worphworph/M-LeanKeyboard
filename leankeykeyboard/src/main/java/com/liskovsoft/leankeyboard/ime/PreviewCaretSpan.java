package com.liskovsoft.leankeyboard.ime;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;

/** A nonblinking preview-only caret. Draws ink directly; never adds a text-space. */
final class PreviewCaretSpan extends ReplacementSpan {
    private final PreviewCaretMetrics metrics;
    private PreviewCaretSpan(float density) { metrics=new PreviewCaretMetrics(density); }

    static boolean matches(CharSequence current,String value,int index) {
        if(!TextUtils.equals(current,value))return false;
        if(value.isEmpty())return true;
        if(!(current instanceof Spanned))return false;
        Spanned styled=(Spanned)current;
        PreviewCaretSpan[] spans=styled.getSpans(0,styled.length(),PreviewCaretSpan.class);
        return spans.length==1 && styled.getSpanStart(spans[0])==index && styled.getSpanEnd(spans[0])==index+1;
    }

    static CharSequence render(String value,int index,float density) {
        if(value.isEmpty() || index<0 || index>=value.length())return value;
        SpannableString rendered=new SpannableString(value);
        rendered.setSpan(new PreviewCaretSpan(density),index,index+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return rendered;
    }

    @Override public int getSize(Paint paint,CharSequence text,int start,int end,Paint.FontMetricsInt fm) {
        return metrics.advancePx;
    }

    @Override public void draw(Canvas canvas,CharSequence text,int start,int end,float x,int top,int y,int bottom,Paint paint) {
        Paint.FontMetrics font=paint.getFontMetrics();
        float inset=Math.max(1f,metrics.sidePx);
        canvas.drawRect(x+metrics.sidePx,y+font.ascent+inset,
                x+metrics.sidePx+metrics.linePx,y+font.descent-inset,paint);
    }
}
