package com.liskovsoft.leankeyboard.ime;

/** Observed field membership, independently of semantic content kind. */
final class DictionaryWordContext {
    static final int UNKNOWN=0, ORDINARY=1, SEARCH=2, MULTILINE=4, EMAIL=8, URL=16, LEGACY_TEXT=7, ALL=31;
    static int classify(int type,int options){
        if((type & 0xf)!=1)return UNKNOWN;
        int mode=LocalWordLearning.modeFor(type);
        if(mode==LocalWordLearning.EMAIL)return EMAIL;
        if(mode==LocalWordLearning.HOST)return URL;
        if((options & 0xff)==3)return SEARCH;
        if((type & 0x00020000)!=0)return MULTILINE;
        return ORDINARY;
    }
    static int defaultFor(int kind){
        return kind==LocalWordLearning.EMAIL?EMAIL:kind==LocalWordLearning.HOST?URL:ORDINARY;
    }
    static int effective(int kind,int mask){return mask==UNKNOWN?defaultFor(kind):mask;}
    static boolean valid(int kind,int mask){
        int allowed=kind==LocalWordLearning.WORD?LEGACY_TEXT:
                kind==LocalWordLearning.EMAIL?LEGACY_TEXT|EMAIL:
                kind==LocalWordLearning.HOST?LEGACY_TEXT|URL:0;
        return kind>=0&&kind<=2&&(mask & ~allowed)==0;
    }
    static boolean validField(int field,int context){
        if(context==UNKNOWN)return field>=0&&field<=2;
        return field==LocalWordLearning.WORD?(context==ORDINARY||context==SEARCH||context==MULTILINE):
                field==LocalWordLearning.EMAIL?context==EMAIL:field==LocalWordLearning.HOST&&context==URL;
    }
    static boolean includes(int kind,int mask,int context){return (effective(kind,mask)&context)!=0;}
}
