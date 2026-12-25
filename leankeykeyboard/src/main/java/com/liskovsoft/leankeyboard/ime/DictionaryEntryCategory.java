package com.liskovsoft.leankeyboard.ime;

import java.util.Locale;

/** UI-only filters over existing kinds, never persisted as new dictionary record types. */
public enum DictionaryEntryCategory {
    ALL(-1,0), WORDS(LocalWordLearning.WORD,DictionaryWordContext.ORDINARY),
    EMAILS(LocalWordLearning.EMAIL,0), DOMAINS(LocalWordLearning.HOST,0),
    SEARCH(LocalWordLearning.WORD,DictionaryWordContext.SEARCH),
    MULTILINE(LocalWordLearning.WORD,DictionaryWordContext.MULTILINE);
    private final int kind,context;
    DictionaryEntryCategory(int kind,int context){this.kind=kind;this.context=context;}
    public boolean isClearable(){return this!=ALL;}
    /** Remove only this real category's provenance; null means the entry has no remaining category. */
    LocalWordLearning.Entry withoutCategory(LocalWordLearning.Entry entry){
        if(!isClearable()||!matches(entry,""))throw new IllegalArgumentException("wrong_category");
        if(context==0||entry.contexts==DictionaryWordContext.UNKNOWN)return null;
        int remaining=entry.contexts & ~context;
        return remaining==0?null:new LocalWordLearning.Entry(entry.kind,entry.word,entry.count,entry.time,remaining);
    }
    static String normalizedQuery(String query){
        return query==null||query.length()>96?null:query.trim().toLowerCase(Locale.ROOT);
    }
    boolean matches(LocalWordLearning.Entry entry,String needle){
        return entry!=null&&needle!=null&&(kind==-1||entry.kind==kind)&&
                (context==0||DictionaryWordContext.includes(entry.contexts,context))&&entry.word.toLowerCase(Locale.ROOT).contains(needle);
    }
}
