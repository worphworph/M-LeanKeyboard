package com.liskovsoft.leankeyboard.ime;

/** Plan an explicit built-in e-mail suffix choice. Never a source of learned user text. */
final class EmailDomainCompletion {
    final String before,after,local,suffix,completed;
    final int deleteBefore,deleteAfter;
    private EmailDomainCompletion(String before,String after,String local,String suffix,int deleteBefore,int deleteAfter) {
        this.before=before;this.after=after;this.local=local;this.suffix=suffix;
        this.completed=local+suffix;this.deleteBefore=deleteBefore;this.deleteAfter=deleteAfter;
    }
    static EmailDomainCompletion plan(CharSequence before,CharSequence after,CharSequence domain,boolean selected) {
        if(selected || before==null || after==null || domain==null) return null;
        String b=before.toString(), a=after.toString(), d=domain.toString();
        if(b.length()+a.length()>LocalWordLearning.MAX_CHARS || !d.startsWith("@") ||
                !LocalWordLearning.validHost(d.substring(1))) return null;
        String whole=b+a;
        int at=whole.indexOf('@');
        if(at>=0 && at!=whole.lastIndexOf('@')) return null;
        String local=at<0 ? whole : whole.substring(0,at);
        if(local.isEmpty() || b.length()<local.length() || LocalWordLearning.normalized(local+d,LocalWordLearning.EMAIL)==null) return null;
        if(at<0 && !a.isEmpty()) return null; // caret is inside the local part
        String oldDomain=at<0 ? "" : whole.substring(at+1);
        if(!oldDomain.matches("[A-Za-z0-9.-]*")) return null;
        return new EmailDomainCompletion(b,a,local,d,b.length()-local.length(),a.length());
    }
}
