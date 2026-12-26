package com.liskovsoft.leankeyboard.ime;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.Assert.*;

public final class CrossFieldMembershipTest {
    private static String type(LocalWordLearning d,String token) {
        String previous="";
        for(int i=0;i<token.length();i++){
            String c=token.substring(i,i+1);
            assertNull(d.acceptedKey(c,previous,"",false));
            previous+=c;
        }
        return d.explicitCommit(previous,"",false);
    }
    @Test public void observedOrdinaryIdentifierCanShareKnownEmailWithoutDuplicate(){
        LocalWordLearning d=new LocalWordLearning();
        String mail="demo@example.test";
        d.setMode(LocalWordLearning.EMAIL);
        LocalWordLearning.Entry old=d.record(LocalWordLearning.EMAIL,type(d,mail),1,DictionaryWordContext.EMAIL);
        assertNotNull(old);assertEquals(8,old.contexts);
        assertTrue(DictionaryEntryCategory.EMAILS.matches(old,""));
        assertFalse(DictionaryEntryCategory.WORDS.matches(old,""));
        int type=0x80a1,options=0x12000002;
        assertTrue(LocalWordLearning.eligible(type,options,"identifier"));
        assertEquals(LocalWordLearning.WORD,LocalWordLearning.modeFor(type));
        assertEquals(DictionaryWordContext.ORDINARY,DictionaryWordContext.classify(type,options));
        d.setMode(LocalWordLearning.WORD);d.setContext(DictionaryWordContext.ORDINARY);
        assertTrue(d.suggestions("de",4).isEmpty());
        String manuallyConfirmed=type(d,mail);
        assertEquals(mail,manuallyConfirmed);
        LocalWordLearning.Entry shared=d.record(LocalWordLearning.WORD,manuallyConfirmed,2,DictionaryWordContext.ORDINARY);
        assertNotNull(shared);assertEquals(LocalWordLearning.EMAIL,shared.kind);
        assertEquals(1,d.snapshot().size());assertEquals(2,shared.count);assertEquals(9,shared.contexts);
        assertTrue(DictionaryEntryCategory.WORDS.matches(shared,""));
        assertTrue(DictionaryEntryCategory.EMAILS.matches(shared,""));
        assertEquals(mail,d.suggestions("de",4).get(0));
        d.setContext(DictionaryWordContext.SEARCH);assertTrue(d.suggestions("de",4).isEmpty());
        d.record(LocalWordLearning.WORD,type(d,mail),3,DictionaryWordContext.SEARCH);
        assertEquals(mail,d.suggestions("de",4).get(0));
        d.setMode(LocalWordLearning.EMAIL);assertEquals(mail,d.suggestions("de",4).get(0));
        assertEquals(1,d.snapshot().size());
    }
    @Test public void hostIdentityDoesNotAutomaticallyAssignOtherFields(){
        LocalWordLearning d=new LocalWordLearning();
        d.setContext(DictionaryWordContext.MULTILINE);
        LocalWordLearning.Entry host=d.record(LocalWordLearning.WORD,type(d,"https://example.test"),1,DictionaryWordContext.MULTILINE);
        assertNotNull(host);assertEquals(LocalWordLearning.HOST,host.kind);assertEquals("example.test",host.word);
        assertTrue(DictionaryEntryCategory.MULTILINE.matches(host,""));
        assertFalse(DictionaryEntryCategory.DOMAINS.matches(host,""));
        d.setMode(LocalWordLearning.HOST);assertTrue(d.suggestions("ex",4).isEmpty());
        LocalWordLearning.Entry merged=d.record(LocalWordLearning.HOST,type(d,"example.test"),2,DictionaryWordContext.URL);
        assertEquals(1,d.snapshot().size());assertEquals(20,merged.contexts);assertEquals(2,merged.count);
        assertEquals("https://example.test",d.suggestions("https://ex",4).get(0));
        assertNull(d.record(LocalWordLearning.WORD,"1234",3,1));
        assertNull(d.record(LocalWordLearning.WORD,"https://example.test/path",3,1));
        assertNull(d.record(LocalWordLearning.WORD,"https://example.test?key=secret",3,1));
        assertFalse(LocalWordLearning.eligible(0x81,0));
        assertFalse(LocalWordLearning.eligible(0x21,0x1000000));
        assertFalse(LocalWordLearning.eligible(0x80a1,0,"password"));
        assertFalse(LocalWordLearning.eligible(0x80001,0));
        assertFalse(LocalWordLearning.eligible(2,0));
    }
    @Test public void legacyAndNewBackupRoundTripAndClearOneMembership(){
        byte[] old="MLD2\n1|demo@example.test|2|45|0\n0|word|1|42|3".getBytes(StandardCharsets.UTF_8);
        Map<String,LocalWordLearning.Entry> migrated=DictionarySnapshotCodec.decode(old);
        assertNotNull(migrated);
        LocalWordLearning d=new LocalWordLearning();for(LocalWordLearning.Entry e:migrated.values())d.load(e);
        LocalWordLearning.Entry shared=d.record(LocalWordLearning.WORD,"demo@example.test",50,DictionaryWordContext.ORDINARY);
        assertEquals(9,shared.contexts);assertEquals(3,shared.count);assertEquals(2,d.snapshot().size());
        assertEquals(9,DictionarySnapshotCodec.parseLocal(DictionarySnapshotCodec.row(shared),DictionarySnapshotCodec.metadata(shared)).contexts);
        byte[] payload=DictionarySnapshotCodec.encode(d.snapshot());
        assertTrue(new String(payload,StandardCharsets.UTF_8).startsWith("MLD3\n"));
        Map<String,LocalWordLearning.Entry> restored=DictionarySnapshotCodec.decode(payload);assertNotNull(restored);
        assertArrayEquals(payload,DictionarySnapshotCodec.encode(new ArrayList<>(restored.values())));
        DictionaryCategoryClearPlan plan=DictionaryCategoryClearPlan.create(DictionaryEntryCategory.EMAILS,d.snapshot());
        assertEquals(1,plan.changes.size());LocalWordLearning.Entry kept=plan.changes.get(0).after;
        assertNotNull(kept);assertEquals(1,kept.contexts);assertEquals(shared.count,kept.count);
        assertTrue(DictionaryEntryCategory.WORDS.matches(kept,""));assertFalse(DictionaryEntryCategory.EMAILS.matches(kept,""));
        assertNull(DictionarySnapshotCodec.decode("MLD2\n1|demo@example.test|2|45|9".getBytes(StandardCharsets.UTF_8)));
        assertNull(DictionarySnapshotCodec.decode("MLD3\n1|demo@example.test|2|45|16".getBytes(StandardCharsets.UTF_8)));
        assertNull(DictionarySnapshotCodec.decode("MLD3\n1|demo@example.test|2|45|1\n1|demo@example.test|3|46|8".getBytes(StandardCharsets.UTF_8)));
        assertNotNull(RemoteLearningCandidate.capture(LocalWordLearning.WORD,DictionaryWordContext.ORDINARY,"demo@example.test","","",false));
    }
}
