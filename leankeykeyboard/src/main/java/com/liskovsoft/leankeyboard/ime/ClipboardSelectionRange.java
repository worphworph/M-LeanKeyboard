package com.liskovsoft.leankeyboard.ime;

/** Verified current selection range. No cache, no IO and no content stored between calls. */
final class ClipboardSelectionRange {
    static String freshText(long expectedGeneration,long currentGeneration,int anchor,int edge,
                            CharSequence text,int offset,int first,int second){
        if(expectedGeneration<0||expectedGeneration!=currentGeneration||anchor<0||edge<0||anchor==edge
                ||text==null||offset<0||first<0||second<0||first>text.length()||second>text.length()
                ||first>Integer.MAX_VALUE-offset||second>Integer.MAX_VALUE-offset)return null;
        if(Math.min(anchor,edge)!=offset+Math.min(first,second)
                ||Math.max(anchor,edge)!=offset+Math.max(first,second))return null;
        return text.subSequence(Math.min(first,second),Math.max(first,second)).toString();
    }
}
