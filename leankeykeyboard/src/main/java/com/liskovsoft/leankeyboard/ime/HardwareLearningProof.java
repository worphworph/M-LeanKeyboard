package com.liskovsoft.leankeyboard.ime;
/** A pass-through hardware key confirms learning only after the same editor visibly applies it. */
final class HardwareLearningProof {
    static int verify(LearningCommitEvidence evidence,boolean sameEditor,boolean eligible,
                      CharSequence before,CharSequence after,boolean selected) {
        if(evidence==null || !sameEditor || !eligible || selected) return LearningCommitEvidence.CONFLICT;
        int verdict=evidence.verify(before);
        if(verdict==LearningCommitEvidence.CONFIRMED) {
            if(after==null) return LearningCommitEvidence.STALE;
            if(!evidence.after.equals(after.toString()))return LearningCommitEvidence.CONFLICT;
        }
        return verdict;
    }
}
