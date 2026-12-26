package com.liskovsoft.leankeyboard.ime;

import java.util.Locale;

/** UI-only filters over existing kinds, never persisted as new dictionary record types. */
public enum DictionaryEntryCategory {
    ALL(-1,0), WORDS(LocalWordLearning.WORD,DictionaryWordContext.ORDINARY),
    EMAILS(LocalWordLearning.EMAIL,DictionaryWordContext.EMAIL), DOMAINS(LocalWordLearning.HOST,DictionaryWordContext.URL),
    SEARCH(LocalWordLearning.WORD,DictionaryWordContext.SEARCH),
    MULTILINE(LocalWordLearning.WORD,DictionaryWordContext.MULTILINE);
    private final int kind,context;
    DictionaryEntryCategory(int kind,int context){this.kind=kind;this.context=context;}
    /** Remove selected provenance; ALL removes the entry completely. */
    LocalWordLearning.Entry withoutCategory(LocalWordLearning.Entry entry){
        if(!matches(entry,""))throw new IllegalArgumentException("wrong_category");
        if(this==ALL)return null;
        int remaining=DictionaryWordContext.effective(entry.kind,entry.contexts)&~context;
        return remaining==0?null:new LocalWordLearning.Entry(entry.kind,entry.word,entry.count,entry.time,remaining);
    }
    static String normalizedQuery(String query){
        return query==null||query.length()>96?null:query.trim().toLowerCase(Locale.ROOT);
    }
    boolean matches(LocalWordLearning.Entry entry,String needle){
        return entry!=null&&needle!=null&&
                (context==0||DictionaryWordContext.includes(entry.kind,entry.contexts,context))&&entry.word.toLowerCase(Locale.ROOT).contains(needle);
    }
}
