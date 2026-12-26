package com.liskovsoft.leankeyboard.ime;
import java.util.Arrays;

public final class RemoteLearningCandidateTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    @org.junit.Test public void verifiesFixtures() {
        LocalWordLearning d=new LocalWordLearning();
        RemoteLearningCandidate c=RemoteLearningCandidate.capture(LocalWordLearning.WORD,"Ala Młyn","","",false);
        check(c!=null && c.words.equals(Arrays.asList("Ala","Młyn")));
        check(c.evidence.verify("")==LearningCommitEvidence.STALE);
        check(!c.matches(LocalWordLearning.WORD,"","",false));
        check(c.matches(LocalWordLearning.WORD,"Ala Młyn","",false));
        check(!c.matches(LocalWordLearning.EMAIL,"Ala Młyn","",false));
        check(!c.matches(LocalWordLearning.WORD,"Ala Młyn","x",false));
        check(!c.matches(LocalWordLearning.WORD,"Ala Młyn","",true));
        check(!c.matches(LocalWordLearning.WORD,"app Ala Młyn","",false));
        check(d.snapshot().isEmpty()); // insertion and verification alone persist nothing
        LearningCommitEvidence space=LearningCommitEvidence.capture(" ","Ala Młyn","",false,97);
        check(space.verify("Ala Młyn")==LearningCommitEvidence.STALE);
        check(space.verify("Ala Młyn ")==LearningCommitEvidence.CONFIRMED);
        for(String word:c.words)d.record(c.mode,word,1); // emulate accepted separate manual confirmation
        check(d.snapshot().size()==2);
        check(d.suggestions("mł",4).get(0).equals("Młyn"));
        RemoteLearningCandidate email=RemoteLearningCandidate.capture(LocalWordLearning.EMAIL,"demo@example.test","","",false);
        check(email!=null && email.words.get(0).equals("demo@example.test"));
        check(RemoteLearningCandidate.capture(LocalWordLearning.WORD,"demo@example.test","","",false)!=null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.EMAIL,"demo","","",false)==null);
        check(email.matches(LocalWordLearning.EMAIL,"demo@example.test","",false));
        check(d.suggestions("de",4).isEmpty()); // no email automatically stored
        d.record(email.mode,email.words.get(0),2); // emulate explicit successful Next changing mode
        check(d.suggestions("de",4).isEmpty()); // never show email in normal text
        d.setMode(LocalWordLearning.EMAIL);
        check(d.suggestions("de",4).get(0).equals("demo@example.test"));
        RemoteLearningCandidate host=RemoteLearningCandidate.capture(LocalWordLearning.HOST,"https://example.test","","",false);
        check(host!=null && host.words.get(0).equals("example.test"));
        check(RemoteLearningCandidate.capture(LocalWordLearning.HOST,"https://example.test/path","","",false)==null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.HOST,"https://example.test?token=abc","","",false)==null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.WORD,"1234","","",false)==null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.WORD,"password testing","","",false)==null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.WORD,"word\nword","","",false)==null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.WORD,"hello","existing","",false)==null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.WORD,"hello","","existing",false)==null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.WORD,"hello","","",true)==null);
        check(RemoteLearningCandidate.capture(LocalWordLearning.WORD,"word word word word word word word word word","","",false)==null);
        check(!LocalWordLearning.eligible(0x81,0));
        check(!LocalWordLearning.eligible(0x21|0x80000,0));
        check(!LocalWordLearning.eligible(0x21,0x1000000));
        System.out.println(checks+" remote learning checks passed");
    }
}
