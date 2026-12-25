package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class LearningDiagnosticsTest {
 @Test public void fixedCodesAndStrictBound(){
    LearningDiagnostics d=new LearningDiagnostics();
    for(int i=0;i<24;i++)assertEquals("event=SAVE_QUEUED path=NEXT kind=EMAIL context=NONE",
        d.message(100,LearningDiagnostics.Event.SAVE_QUEUED,LearningDiagnostics.Path.NEXT,LocalWordLearning.EMAIL,0));
    assertNull(d.message(29999,LearningDiagnostics.Event.CANDIDATE_TIMEOUT,LearningDiagnostics.Path.KEY,0,1));
    assertNotNull(d.message(30100,LearningDiagnostics.Event.CANDIDATE_TIMEOUT,LearningDiagnostics.Path.KEY,0,1));
    assertEquals("event=EDITOR_BLOCKED path=NONE kind=NONE context=NONE",
        d.message(30101,LearningDiagnostics.Event.EDITOR_BLOCKED,LearningDiagnostics.Path.NONE,123456,987654));
    assertNull(d.message(30101,null,LearningDiagnostics.Path.NONE,0,0));
 }
 @Test public void editorActionUsesOnlyActionBits(){
    assertEquals(LearningDiagnostics.Path.NEXT,LearningDiagnostics.editorAction(5|0x1000000));
    assertEquals(LearningDiagnostics.Path.GO,LearningDiagnostics.editorAction(2));
    assertEquals(LearningDiagnostics.Path.SEARCH,LearningDiagnostics.editorAction(3));
    assertEquals(LearningDiagnostics.Path.ENTER,LearningDiagnostics.editorAction(0));
 }
}
