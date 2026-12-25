package com.liskovsoft.leankeyboard.ime;

import java.util.*;

/** Immutable exact record identities for one explicitly previewed category or the entire local dictionary, never a query. */
final class DictionaryCategoryClearPlan {
    static final class Change {
        final LocalWordLearning.Entry before,after;
        Change(LocalWordLearning.Entry before,LocalWordLearning.Entry after){this.before=before;this.after=after;}
    }
    final DictionaryEntryCategory category;
    final List<Change> changes;
    private DictionaryCategoryClearPlan(DictionaryEntryCategory category,List<Change> changes){
        this.category=category;this.changes=Collections.unmodifiableList(changes);
    }
    static DictionaryCategoryClearPlan create(DictionaryEntryCategory category,List<LocalWordLearning.Entry> entries){
        if(category==null)return null;
        List<Change> changes=new ArrayList<>();
        for(LocalWordLearning.Entry entry:entries)if(category.matches(entry,""))
            changes.add(new Change(entry,category.withoutCategory(entry)));
        return new DictionaryCategoryClearPlan(category,changes);
    }
    boolean stillMatches(List<LocalWordLearning.Entry> entries){
        Set<LocalWordLearning.Entry> expected=Collections.newSetFromMap(new IdentityHashMap<>());
        for(Change change:changes)expected.add(change.before);
        for(LocalWordLearning.Entry entry:entries)if(category.matches(entry,"")&&!expected.remove(entry))return false;
        return expected.isEmpty(); // same matching records, not just same count
    }
}
