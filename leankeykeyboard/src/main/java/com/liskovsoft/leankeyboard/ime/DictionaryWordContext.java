package com.liskovsoft.leankeyboard.ime;

/** Observed EditorInfo provenance only; contexts never alter dictionary ranking or kind. */
final class DictionaryWordContext {
    static final int UNKNOWN=0, ORDINARY=1, SEARCH=2, MULTILINE=4, ALL=7;
    static int classify(int type,int options){
        if((type & 0xf)!=1||LocalWordLearning.modeFor(type)!=LocalWordLearning.WORD)return UNKNOWN;
        if((options & 0xff)==3)return SEARCH; // EditorInfo.IME_ACTION_SEARCH
        if((type & 0x00020000)!=0)return MULTILINE; // TYPE_TEXT_FLAG_MULTI_LINE
        return ORDINARY;
    }
    static boolean valid(int kind,int mask){return kind==LocalWordLearning.WORD ? (mask & ~ALL)==0 : mask==UNKNOWN;}
    static boolean includes(int mask,int context){
        return (mask & context)!=0 || (mask==UNKNOWN&&context==ORDINARY);
    }
}
