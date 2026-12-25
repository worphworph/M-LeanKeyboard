package com.liskovsoft.leankeyboard.ime;

/** Bounded evidence for an IME-originated key; stale read is not a failed write. */
final class LearningCommitEvidence {
    static final int CONFIRMED=1, STALE=0, CONFLICT=-1;
    final String key,before,after,expected;
    final String domainPrior,intermediate;
    final boolean selected;
    private LearningCommitEvidence(String key,String before,String after,String expected,boolean selected) {
        this(key,before,after,expected,selected,null,null);
    }
    private LearningCommitEvidence(String key,String before,String after,String expected,boolean selected,String domainPrior,String intermediate) {
        this.key=key;this.before=before;this.after=after;this.expected=expected;this.selected=selected;this.domainPrior=domainPrior;this.intermediate=intermediate;
    }
    static LearningCommitEvidence capture(String key,CharSequence before,CharSequence after,boolean selected,int limit) {
        if(key==null || key.codePointCount(0,key.length())!=1 || before==null || after==null || selected || limit<1) return null;
        String b=before.toString(), a=after.toString();
        if(b.length()>limit || a.length()>1) return null;
        String expected=b+key;
        if(expected.length()>limit)expected=expected.substring(expected.length()-limit);
        if(expected.equals(b)) return null; // indistinguishable from an unchanged editor
        return new LearningCommitEvidence(key,b,a,expected,false);
    }
    static LearningCommitEvidence remote(String text,CharSequence before,CharSequence after,boolean selected,int limit) {
        if(text==null || text.isEmpty() || text.length()>=limit || before==null || after==null || selected) return null;
        String b=before.toString(), a=after.toString();
        if(b.length()>limit || a.length()>1) return null;
        String expected=b+text;
        if(expected.length()>limit) expected=expected.substring(expected.length()-limit);
        if(expected.equals(b))return null;
        return new LearningCommitEvidence(text,b,a,expected,false);
    }
    static LearningCommitEvidence domain(EmailDomainCompletion edit) {
        if(edit==null || !edit.after.isEmpty() || edit.completed.equals(edit.before)) return null;
        return new LearningCommitEvidence(null,edit.before,"",edit.completed,false,edit.before,edit.local);
    }
    int verify(CharSequence actual) {
        if(actual==null) return STALE;
        String value=actual.toString();
        if(expected.equals(value)) return CONFIRMED;
        if(before.equals(value) || (intermediate!=null && intermediate.equals(value))) return STALE;
        return CONFLICT;
    }
}
