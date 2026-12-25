package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class DictionaryEntryCategoryTest {
    @Test public void filtersExactStoredKindAndQuery(){
        LocalWordLearning.Entry word=new LocalWordLearning.Entry(LocalWordLearning.WORD,"Example",1,1);
        LocalWordLearning.Entry email=new LocalWordLearning.Entry(LocalWordLearning.EMAIL,"demo@example.test",1,1);
        LocalWordLearning.Entry host=new LocalWordLearning.Entry(LocalWordLearning.HOST,"example.test",1,1);
        String q=DictionaryEntryCategory.normalizedQuery(" EXAMPLE ");
        for(LocalWordLearning.Entry e:new LocalWordLearning.Entry[]{word,email,host})
            assertTrue(DictionaryEntryCategory.ALL.matches(e,q));
        assertTrue(DictionaryEntryCategory.WORDS.matches(word,q));
        assertFalse(DictionaryEntryCategory.WORDS.matches(email,q));
        assertFalse(DictionaryEntryCategory.WORDS.matches(host,q));
        assertTrue(DictionaryEntryCategory.EMAILS.matches(email,q));
        assertFalse(DictionaryEntryCategory.EMAILS.matches(host,q));
        assertTrue(DictionaryEntryCategory.DOMAINS.matches(host,q));
        assertFalse(DictionaryEntryCategory.DOMAINS.matches(email,q));
        assertFalse(DictionaryEntryCategory.ALL.matches(host,"other"));
        assertTrue(DictionaryEntryCategory.DOMAINS.matches(host,""));
        assertNull(DictionaryEntryCategory.normalizedQuery(null));
        assertNull(DictionaryEntryCategory.normalizedQuery(new String(new char[97])));
    }
}
