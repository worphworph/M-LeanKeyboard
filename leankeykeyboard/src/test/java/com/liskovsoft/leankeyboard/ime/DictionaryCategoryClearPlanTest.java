package com.liskovsoft.leankeyboard.ime;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class DictionaryCategoryClearPlanTest {
    static LocalWordLearning.Entry word(String s,int context){
        return new LocalWordLearning.Entry(LocalWordLearning.WORD,s,7,123,context);
    }
    @Test public void sharedWordsKeepRemainingContextsAndRank(){
        LocalWordLearning.Entry shared=word("shared",7),searchOnly=word("query",2),legacy=word("legacy",0);
        DictionaryCategoryClearPlan p=DictionaryCategoryClearPlan.create(DictionaryEntryCategory.SEARCH,Arrays.asList(shared,searchOnly,legacy));
        assertEquals(2,p.changes.size());
        LocalWordLearning.Entry replacement=p.changes.get(0).after;
        assertSame(shared,p.changes.get(0).before);
        assertEquals(5,replacement.contexts);assertEquals(shared.word,replacement.word);
        assertEquals(shared.count,replacement.count);assertEquals(shared.time,replacement.time);
        assertTrue(DictionaryEntryCategory.WORDS.matches(replacement,""));
        assertTrue(DictionaryEntryCategory.MULTILINE.matches(replacement,""));
        assertFalse(DictionaryEntryCategory.SEARCH.matches(replacement,""));
        assertNull(p.changes.get(1).after);
        DictionaryCategoryClearPlan ordinary=DictionaryCategoryClearPlan.create(DictionaryEntryCategory.WORDS,Arrays.asList(shared,legacy));
        assertEquals(6,ordinary.changes.get(0).after.contexts);assertNull(ordinary.changes.get(1).after);
    }
    @Test public void emailDomainAndEmptyClearOnlyExactKind(){
        LocalWordLearning.Entry email=new LocalWordLearning.Entry(LocalWordLearning.EMAIL,"a@example.test",1,1);
        LocalWordLearning.Entry host=new LocalWordLearning.Entry(LocalWordLearning.HOST,"example.test",1,1);
        LocalWordLearning.Entry word=word("example",1);
        List<LocalWordLearning.Entry> rows=Arrays.asList(email,host,word);
        DictionaryCategoryClearPlan e=DictionaryCategoryClearPlan.create(DictionaryEntryCategory.EMAILS,rows);
        DictionaryCategoryClearPlan h=DictionaryCategoryClearPlan.create(DictionaryEntryCategory.DOMAINS,rows);
        assertEquals(1,e.changes.size());assertSame(email,e.changes.get(0).before);assertNull(e.changes.get(0).after);
        assertEquals(1,h.changes.size());assertSame(host,h.changes.get(0).before);assertNull(h.changes.get(0).after);
        assertTrue(DictionaryCategoryClearPlan.create(DictionaryEntryCategory.SEARCH,rows).changes.isEmpty());
        DictionaryCategoryClearPlan all=DictionaryCategoryClearPlan.create(DictionaryEntryCategory.ALL,rows);
        assertEquals(3,all.changes.size());for(DictionaryCategoryClearPlan.Change change:all.changes)assertNull(change.after);
        assertTrue(all.stillMatches(rows));
        assertFalse(all.stillMatches(Arrays.asList(email,host,word("new",1))));
        assertFalse(all.stillMatches(Arrays.asList(email,host)));
        assertFalse(all.stillMatches(Arrays.asList(email,host,word,word("added",4))));
        assertTrue(DictionaryCategoryClearPlan.create(DictionaryEntryCategory.ALL,Collections.emptyList()).changes.isEmpty());
        assertNull(DictionaryCategoryClearPlan.create(null,rows));
    }
    @Test public void countIncludesHiddenMatchesAndStaleIdentityCannotClear(){
        LocalWordLearning.Entry match=word("alpha",2),hidden=word("beta",2),other=word("gamma",1);
        List<LocalWordLearning.Entry> rows=Arrays.asList(match,hidden,other);
        assertTrue(DictionaryEntryCategory.SEARCH.matches(match,"alpha"));
        assertFalse(DictionaryEntryCategory.SEARCH.matches(hidden,"alpha"));
        DictionaryCategoryClearPlan p=DictionaryCategoryClearPlan.create(DictionaryEntryCategory.SEARCH,rows);
        assertEquals(2,p.changes.size());assertTrue(p.stillMatches(rows));
        assertFalse(p.stillMatches(Arrays.asList(word("alpha",2),hidden,other))); // same count and value, changed exact identity
        assertFalse(p.stillMatches(Arrays.asList(match,word("different",2),other)));
        assertFalse(p.stillMatches(Arrays.asList(match,hidden,word("new",2),other)));
        assertTrue(p.stillMatches(Arrays.asList(hidden,match,word("outside",4)))); // unrelated-only changes allowed
    }
}
