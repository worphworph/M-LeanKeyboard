package com.liskovsoft.leankeyboard.ime;
public final class HardwareLearningProofTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
    @org.junit.Test public void verifiesHardwareProof() {
        LocalWordLearning d=new LocalWordLearning();
        RemoteLearningCandidate remote=RemoteLearningCandidate.capture(LocalWordLearning.WORD,DictionaryWordContext.ORDINARY,"koraltest","","",false);
        check(remote!=null);
        check(remote.evidence.verify("koraltest")==LearningCommitEvidence.CONFIRMED);
        check(d.snapshot().isEmpty());
        // Independent onscreen space: existing authenticated candidate + explicit local delimiter.
        LearningCommitEvidence onscreen=LearningCommitEvidence.capture(" ","koraltest","",false,97);
        check(onscreen.verify("koraltest")==LearningCommitEvidence.STALE);
        check(onscreen.verify("koraltest ")==LearningCommitEvidence.CONFIRMED);
        for(String w:remote.words)d.record(remote.mode,w,1,remote.context);
        check(d.snapshot().size()==1);
        d.clear();
        // Hardware pass-through confirms on readback after unchanged editor; view hidden is irrelevant.
        LearningCommitEvidence hardware=LearningCommitEvidence.capture(" ","koraltest","",false,97);
        check(HardwareLearningProof.verify(hardware,true,true,"koraltest","",false)==LearningCommitEvidence.STALE);
        check(d.snapshot().isEmpty());
        check(HardwareLearningProof.verify(hardware,true,true,"koraltest ","",false)==LearningCommitEvidence.CONFIRMED);
        for(String w:remote.words)d.record(remote.mode,w,2,remote.context);
        check(d.snapshot().size()==1);
        check(HardwareLearningProof.verify(hardware,false,true,"koraltest ","",false)==LearningCommitEvidence.CONFLICT);
        check(HardwareLearningProof.verify(hardware,true,false,"koraltest ","",false)==LearningCommitEvidence.CONFLICT);
        check(HardwareLearningProof.verify(hardware,true,true,"koraltest ","",true)==LearningCommitEvidence.CONFLICT);
        check(HardwareLearningProof.verify(hardware,true,true,"koraltest ","changed",false)==LearningCommitEvidence.CONFLICT);
        check(HardwareLearningProof.verify(hardware,true,true,"koraltest ",null,false)==LearningCommitEvidence.STALE);
        check(HardwareLearningProof.verify(hardware,true,true,"other ","",false)==LearningCommitEvidence.CONFLICT);
        LearningCommitEvidence enter=LearningCommitEvidence.capture("\n","koraltest","",false,97);
        check(HardwareLearningProof.verify(enter,true,true,"koraltest\n","",false)==LearningCommitEvidence.CONFIRMED);
        check(HardwareLearningProof.verify(enter,false,true,"koraltest\n","",false)==LearningCommitEvidence.CONFLICT);
        check(!LocalWordLearning.eligible(0x81,0));
        check(!LocalWordLearning.eligible(0x21|0x80000,0));
        check(!LocalWordLearning.eligible(0x21,0x1000000));
        System.out.println(checks+" hardware/onscreen confirmation checks passed");
    }
}
