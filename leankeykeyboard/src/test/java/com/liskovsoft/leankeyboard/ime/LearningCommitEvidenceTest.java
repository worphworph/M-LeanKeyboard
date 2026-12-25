package com.liskovsoft.leankeyboard.ime;
public final class LearningCommitEvidenceTest {
  static int checks;
  static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
  @org.junit.Test public void verifiesFixtures(){
    LocalWordLearning d=new LocalWordLearning();
    d.setMode(LocalWordLearning.EMAIL);
    String before="";
    String email="test@example.test";
    for(int i=0;i<email.length();i++){
      String k=email.substring(i,i+1);
      LearningCommitEvidence e=LearningCommitEvidence.capture(k,before,"",false,97);
      check(e.verify(before)==LearningCommitEvidence.STALE);
      check(e.verify(before+k)==LearningCommitEvidence.CONFIRMED);
      check(d.acceptedKey(e.key,e.before,e.after,e.selected)==null);
      before+=k;
    }
    String accepted=d.explicitCommit(before,"",false);
    check(email.equals(accepted));
    d.record(accepted,1);
    check(email.equals(d.suggestions("te",4).get(0)));
    check(!LocalWordLearning.eligible(0x21|0x80000,0));
    check(!LocalWordLearning.eligible(0x21,0x1000000));
    check(!LocalWordLearning.eligible(0x81,0));
    check(LearningCommitEvidence.capture("a","a","",true,97)==null);
    check(LearningCommitEvidence.capture("a",null,"",false,97)==null);
    check(LearningCommitEvidence.capture("a","a","",false,97).verify("app text")==LearningCommitEvidence.CONFLICT);
    System.out.println(checks+" deferred editor learning checks passed");
  }
}