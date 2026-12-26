package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.Assert.*;
public class DictionaryContextTest {
    @Test public void fieldClassificationsUseActualEditorInfo(){
        assertEquals(1,DictionaryWordContext.classify(1,5));
        assertEquals(2,DictionaryWordContext.classify(1,3|0x1000000));
        assertEquals(4,DictionaryWordContext.classify(1|0x20000,5));
        assertEquals(2,DictionaryWordContext.classify(1|0x20000,3));
        assertEquals(8,DictionaryWordContext.classify(0x21,3)); // email
        assertEquals(16,DictionaryWordContext.classify(0x11,3)); // URL
        assertEquals(1,DictionaryWordContext.classify(1|0x40000,5)); // IME multi-line flag isn't actual multiline
        assertEquals(0,DictionaryWordContext.classify(2,3)); // numeric
    }
    @Test public void unionPreservesSingleEntryAndRank(){
        LocalWordLearning d=new LocalWordLearning();
        LocalWordLearning.Entry e=d.record(0,"Example",1,1);
        e=d.record(0,"example",2,2);
        e=d.record(0,"Example",3,4);
        assertEquals(1,d.snapshot().size());
        assertEquals(3,e.count);assertEquals(7,e.contexts);
        assertTrue(DictionaryEntryCategory.WORDS.matches(e,"example"));
        assertTrue(DictionaryEntryCategory.SEARCH.matches(e,"example"));
        assertTrue(DictionaryEntryCategory.MULTILINE.matches(e,"example"));
        assertFalse(DictionaryEntryCategory.EMAILS.matches(e,"example"));
        assertEquals("Example",d.suggestions("ex",4).get(0));
        assertTrue(d.removeExact(e));assertTrue(d.snapshot().isEmpty());
    }
    @Test public void snapshotsAndLegacyRowsRemainCompatible(){
        byte[] old="MLD1\n0|Example|2|43".getBytes(StandardCharsets.UTF_8);
        Map<String,LocalWordLearning.Entry> rows=DictionarySnapshotCodec.decode(old);
        assertNotNull(rows);LocalWordLearning.Entry legacy=rows.values().iterator().next();
        assertEquals(0,legacy.contexts);
        assertTrue(DictionaryEntryCategory.WORDS.matches(legacy,""));
        assertFalse(DictionaryEntryCategory.SEARCH.matches(legacy,""));
        assertFalse(DictionaryEntryCategory.MULTILINE.matches(legacy,""));
        assertArrayEquals(old,DictionarySnapshotCodec.encode(new ArrayList<>(rows.values())));
        LocalWordLearning d=new LocalWordLearning();d.load(legacy);
        LocalWordLearning.Entry e=d.record(0,"Example",44,2);
        assertEquals(3,e.contexts); // previous legacy remains ordinary/default
        assertEquals("0|Example|3|44",DictionarySnapshotCodec.row(e)); // unchanged m14 local row format
        assertEquals(3,DictionarySnapshotCodec.parseLocal(DictionarySnapshotCodec.row(e),DictionarySnapshotCodec.metadata(e)).contexts);
        assertEquals(0,DictionarySnapshotCodec.parseLocal(DictionarySnapshotCodec.row(e),"4|2|43").contexts); // stale metadata
        byte[] newBackup=DictionarySnapshotCodec.encode(d.snapshot());
        assertTrue(new String(newBackup,StandardCharsets.UTF_8).startsWith("MLD2\n"));
        assertArrayEquals(newBackup,DictionarySnapshotCodec.encode(new ArrayList<>(DictionarySnapshotCodec.decode(newBackup).values())));
        assertEquals(3,DictionarySnapshotCodec.decode(newBackup).values().iterator().next().contexts);
        assertNull(DictionarySnapshotCodec.decode("MLD2\n0|Example|3|44|8".getBytes(StandardCharsets.UTF_8)));
        assertNull(DictionarySnapshotCodec.decode("MLD2\n1|x@example.test|1|1|1".getBytes(StandardCharsets.UTF_8)));
        assertNull(DictionarySnapshotCodec.decode("MLD2\n0|Example|1|1|2\n0|example|2|2|4".getBytes(StandardCharsets.UTF_8)));
        assertNull(DictionarySnapshotCodec.decode("MLD4\n".getBytes(StandardCharsets.UTF_8)));
    }
}
