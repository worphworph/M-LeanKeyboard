package com.liskovsoft.leankeyboard.fragments.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Build;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.*;
import com.liskovsoft.leankeykeyboard.R;
import com.liskovsoft.leankeyboard.ime.LocalWordStore;
import com.liskovsoft.leankeyboard.ime.DictionaryEntryCategory;
import java.util.ArrayList;
import java.util.List;

/** Local-only TV list. A secure search field does not contribute to learned words. */
public final class DictionaryEntriesActivity extends Activity {
    private EditText query;
    private ListView list;
    private TextView status;
    private Button search;
    private DictionaryEntryCategory category=DictionaryEntryCategory.ALL;
    private List<LocalWordStore.StoredEntry> visible = new ArrayList<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setTitle(R.string.dictionary_entries_title);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24),dp(12),dp(24),dp(12));
        LinearLayout bar=new LinearLayout(this);bar.setOrientation(LinearLayout.HORIZONTAL);
        query=new EditText(this);query.setHint(R.string.dictionary_entries_search);
        query.setSingleLine(true);
        query.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        query.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(96)});
        query.setSaveEnabled(false);
        if(Build.VERSION.SDK_INT>=26)query.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        bar.addView(query,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));
        search=new Button(this);search.setText(R.string.dictionary_entries_search_button);
        search.setOnClickListener(v->search(true));
        bar.addView(search,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(bar);
        // Native radio buttons provide explicit selection and TV D-pad focus without keyboard icons.
        RadioGroup filters=new RadioGroup(this);filters.setOrientation(RadioGroup.HORIZONTAL);
        int[] filterLabels={R.string.dictionary_filter_all,R.string.dictionary_filter_words,
                R.string.dictionary_filter_emails,R.string.dictionary_filter_domains,
                R.string.dictionary_filter_search,R.string.dictionary_filter_multiline};
        DictionaryEntryCategory[] categories=DictionaryEntryCategory.values();
        for(int i=0;i<categories.length;i++){
            RadioButton filter=new RadioButton(this);
            filter.setId(android.view.View.generateViewId());
            filter.setText(filterLabels[i]);
            filter.setSingleLine(true);
            filter.setTag(categories[i]);
            filter.setMinWidth(dp(102));
            filters.addView(filter,new RadioGroup.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT));
            if(i==0)filters.check(filter.getId());
        }
        HorizontalScrollView filterScroll=new HorizontalScrollView(this);
        filterScroll.setFillViewport(true);filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.addView(filters,new android.widget.FrameLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(filterScroll,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT));
        filters.setOnCheckedChangeListener((group,checked)->{
            RadioButton selected=group.findViewById(checked);
            if(selected==null)return;
            category=(DictionaryEntryCategory)selected.getTag();
            search(false);
        });
        status=new TextView(this);status.setTextSize(15);status.setPadding(0,dp(4),0,dp(4));root.addView(status);
        list=new ListView(this);list.setItemsCanFocus(false);list.setFocusable(true);
        list.setOnItemClickListener((parent,view,position,id)->{
            if(position>=0&&position<visible.size())confirm(visible.get(position));
        });
        root.addView(list,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,0,1));
        setContentView(root);
        query.setOnEditorActionListener((v,action,event)->{
            if(action==EditorInfo.IME_ACTION_SEARCH||(event!=null&&event.getKeyCode()==KeyEvent.KEYCODE_ENTER&&event.getAction()==KeyEvent.ACTION_UP)){
                search(true);return true;
            }
            return false;
        });
        search(false);search.requestFocus();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void search(boolean focusResults){
        visible=LocalWordStore.get(this).search(query.getText().toString(),category);
        List<String> labels=new ArrayList<>(visible.size());
        for(LocalWordStore.StoredEntry entry:visible)labels.add(entry.word);
        list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels));
        status.setText(visible.isEmpty()?getString(R.string.dictionary_entries_empty):getString(R.string.dictionary_entries_count,visible.size()));
        if(focusResults){
            InputMethodManager ime=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
            if(ime!=null)ime.hideSoftInputFromWindow(query.getWindowToken(),0);
            if(!visible.isEmpty()){list.requestFocus();list.setSelection(0);}else search.requestFocus();
        }
    }
    private void confirm(LocalWordStore.StoredEntry entry){
        int selected=list.getSelectedItemPosition();
        new AlertDialog.Builder(this).setTitle(R.string.dictionary_entries_remove)
            .setMessage(R.string.dictionary_entries_remove_confirm)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->{
                boolean removed=LocalWordStore.get(this).remove(entry);
                search(false);
                if(!visible.isEmpty()){list.requestFocus();list.setSelection(Math.max(0,Math.min(selected,visible.size()-1)));}else search.requestFocus();
                if(!removed)Toast.makeText(this,R.string.dictionary_entries_changed,Toast.LENGTH_SHORT).show();
            }).show();
    }
}
