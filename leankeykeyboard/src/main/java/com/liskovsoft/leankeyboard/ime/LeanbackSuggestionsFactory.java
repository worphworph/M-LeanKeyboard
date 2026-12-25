package com.liskovsoft.leankeyboard.ime;

import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.text.TextUtils;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import com.liskovsoft.leankeykeyboard.R;

import java.util.ArrayList;

public class LeanbackSuggestionsFactory {
    private static final int MODE_AUTO_COMPLETE = 2;
    private static final int MODE_DEFAULT = 0;
    private static final int MODE_DOMAIN = 1;
    private InputMethodService mContext;
    private int mMode;
    private int mNumSuggestions;
    private int mAppCount;
    private final ArrayList<String> mSuggestions = new ArrayList<>();

    public LeanbackSuggestionsFactory(InputMethodService context, int numSuggestions) {
        mContext = context;
        mNumSuggestions = numSuggestions;
    }

    public void clearSuggestions() {
        mSuggestions.clear();
        mAppCount=0;
    }

    public void createSuggestions() {
        clearSuggestions();
        if (mMode == MODE_DOMAIN) {
            String[] domains = mContext.getResources().getStringArray(R.array.common_domains);
            int totalDomains = domains.length;

            for (int i = 0; i < totalDomains; ++i) {
                String domain = domains[i];
                mSuggestions.add(domain);
            }
        }

    }

    private final java.util.Map<Integer,String> mLearnedRows = new java.util.HashMap<>();
    private final java.util.Map<Integer,String> mDomainRows = new java.util.HashMap<>();

    public ArrayList<String> getSuggestions(java.util.List<String> learned) {
        ArrayList<String> result = new ArrayList<>();
        for(int i=0;i<mAppCount && result.size()<mNumSuggestions;i++) result.add(mSuggestions.get(i));
        mLearnedRows.clear();
        mDomainRows.clear();
        for (String word : learned) {
            if (result.size() >= mNumSuggestions) break;
            if (result.contains(word) || mSuggestions.contains(word)) continue;
            mLearnedRows.put(result.size(), word);
            result.add(word);
        }
        for(int i=mAppCount;i<mSuggestions.size() && result.size()<mNumSuggestions;i++) {
            if(mMode==MODE_DOMAIN) mDomainRows.put(result.size(),mSuggestions.get(i));
            result.add(mSuggestions.get(i));
        }
        return result;
    }

    public boolean isDomainRow(int index, CharSequence text) {
        return text != null && text.toString().equals(mDomainRows.get(index));
    }

    public boolean isLearnedRow(int index, CharSequence text) {
        return text != null && text.toString().equals(mLearnedRows.get(index));
    }

    public void onDisplayCompletions(CompletionInfo[] infos) {
        createSuggestions();
        int len;
        if (infos == null) {
            len = 0;
        } else {
            len = infos.length;
        }

        for (int i = 0; i < len && mSuggestions.size() < mNumSuggestions && !TextUtils.isEmpty(infos[i].getText()); ++i) {
            mSuggestions.add(i, infos[i].getText().toString());
            mAppCount++;
        }


    }

    public void onStartInput(EditorInfo info) {
        mMode = MODE_DEFAULT;
        if ((info.inputType & InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE) != 0) {
            mMode = MODE_AUTO_COMPLETE;
        }

        switch (LeanbackUtils.getInputTypeClass(info)) {
            case InputType.TYPE_CLASS_TEXT:
                switch (LeanbackUtils.getInputTypeVariation(info)) {
                    case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:
                    case InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS:
                        mMode = MODE_DOMAIN;
                        return;
                    default:
                        return;
                }
            default:
        }
    }

    public boolean shouldSuggestionsAmend() {
        return mMode == MODE_DOMAIN;
    }
}
