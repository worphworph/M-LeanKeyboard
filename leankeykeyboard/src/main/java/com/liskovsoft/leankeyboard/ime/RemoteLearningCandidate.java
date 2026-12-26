package com.liskovsoft.leankeyboard.ime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Authenticated remote editor text awaiting a separate local user action. */
final class RemoteLearningCandidate {
    final int mode,context;
    final LearningCommitEvidence evidence;
    final List<String> words;

    private RemoteLearningCandidate(int mode,int context,LearningCommitEvidence evidence,List<String> words) {
        this.mode=mode;this.context=context;this.evidence=evidence;this.words=Collections.unmodifiableList(words);
    }

    static RemoteLearningCandidate capture(int mode,String text,CharSequence before,CharSequence after,boolean selection) {
        return capture(mode,DictionaryWordContext.UNKNOWN,text,before,after,selection);
    }
    static RemoteLearningCandidate capture(int mode,int context,String text,CharSequence before,CharSequence after,boolean selection) {
        if(!DictionaryWordContext.validField(mode,context))return null;
        if(text==null || text.isEmpty() || text.length()>LocalWordLearning.MAX_CHARS ||
                selection || !LocalWordLearning.boundary(before) || !LocalWordLearning.afterBoundary(after)) return null;
        if (mode!=LocalWordLearning.WORD && mode!=LocalWordLearning.EMAIL && mode!=LocalWordLearning.HOST) return null;
        for(int i=0;i<text.length();i++) if(Character.isISOControl(text.charAt(i)))return null;
        List<String> words=new ArrayList<>();
        if(mode==LocalWordLearning.WORD){
            String[] tokens=text.trim().split(" +");
            if(tokens.length>8)return null;
            for(String token:tokens) {
                String normalized=LocalWordLearning.normalizedForField(token,mode);
                if(normalized==null || token.toLowerCase(Locale.ROOT).matches("password|passwd|passphrase|secret|token|credential|recovery|pin|otp|cvv|cvc|haslo|hasło")) return null;
                words.add(normalized);
            }
        } else {
            String normalized=LocalWordLearning.normalized(text,mode);
            if(normalized==null)return null;
            words.add(normalized);
        }
        LearningCommitEvidence proof=LearningCommitEvidence.remote(text,before,after,selection,LocalWordLearning.MAX_CHARS+1);
        return proof==null ? null : new RemoteLearningCandidate(mode,context,proof,words);
    }

    boolean matches(int currentMode,CharSequence before,CharSequence after,boolean selected) {
        return mode==currentMode && !selected && after!=null && evidence.after.equals(after.toString())
                && evidence.verify(before)==LearningCommitEvidence.CONFIRMED;
    }
}
