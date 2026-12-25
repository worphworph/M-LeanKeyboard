package com.liskovsoft.leankeyboard.ime;
public final class EmailDomainCompletionTest {
    static int checks;
    static void check(boolean b) { checks++; if(!b)throw new AssertionError("check "+checks); }
    static LocalWordLearning typed(String prefix) {
        LocalWordLearning d=new LocalWordLearning();
        d.setMode(LocalWordLearning.EMAIL);
        String before="";
        for(int i=0;i<prefix.length();i++){
            String k=prefix.substring(i,i+1);
            check(d.acceptedKey(k,before,"",false)==null);
            before+=k;
        }
        return d;
    }
    @org.junit.Test public void verifiesFixtures() {
        EmailDomainCompletion e=EmailDomainCompletion.plan("demo","","@example.test",false);
        check(e!=null && e.completed.equals("demo@example.test") && e.deleteBefore==0 && e.deleteAfter==0);
        LocalWordLearning d=typed("demo");
        check(d.canCompleteEmail(e.before));
        LearningCommitEvidence v=LearningCommitEvidence.domain(e);
        check(v.verify("demo")==LearningCommitEvidence.STALE);
        check(v.verify(e.completed)==LearningCommitEvidence.CONFIRMED);
        check(d.completeEmail(v.domainPrior,v.expected));
        check(d.snapshot().isEmpty()); // completion by itself never learns
        String saved=d.explicitCommit(e.completed,"",false);
        check(e.completed.equals(saved));
        d.record(saved,1);
        check(d.suggestions("de",4).get(0).equals(e.completed));
        e=EmailDomainCompletion.plan("demo@exa","","@example.test",false);
        check(e!=null && e.deleteBefore==4 && e.deleteAfter==0 && e.completed.equals("demo@example.test"));
        d=typed("demo@exa");
        v=LearningCommitEvidence.domain(e);
        check(v.verify("demo")==LearningCommitEvidence.STALE);
        check(v.verify("demo@exa")==LearningCommitEvidence.STALE);
        check(v.verify("wrong")==LearningCommitEvidence.CONFLICT);
        check(d.completeEmail(v.domainPrior,v.expected));
        check(d.explicitCommit(e.completed,"",false).equals(e.completed));
        e=EmailDomainCompletion.plan("demo@ex","ample.test","@other.test",false);
        check(e!=null && e.completed.equals("demo@other.test") && e.deleteBefore==3 && e.deleteAfter==10);
        check(LearningCommitEvidence.domain(e)==null); // moving into existing domain cannot create provenance
        check(EmailDomainCompletion.plan("de","mo","@example.test",false)==null);
        check(EmailDomainCompletion.plan("","demo","@example.test",false)==null);
        check(EmailDomainCompletion.plan("demo","","@not valid",false)==null);
        check(EmailDomainCompletion.plan("demo","","@example.test",true)==null);
        d=new LocalWordLearning();d.setMode(LocalWordLearning.EMAIL);d.invalidate();
        check(!d.completeEmail("demo","demo@example.test")); // clipboard / injected text
        check(d.snapshot().isEmpty());
        check(!LocalWordLearning.eligible(0x21|0x80000,0));
        check(!LocalWordLearning.eligible(0x21,0x1000000));
        check(!LocalWordLearning.eligible(0x81,0));
        System.out.println(checks+" domain completion checks passed");
    }
}
