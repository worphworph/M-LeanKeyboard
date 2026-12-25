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
    private Button search,clearCategory;
    private ArrayAdapter<String> listAdapter;
    private List<String> displayedLabels=new ArrayList<>();
    private Button[] tabs;
    private android.view.View[] tabIndicators;
    private int tabAccent;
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
        query=new EditText(this);query.setId(android.view.View.generateViewId());query.setHint(R.string.dictionary_entries_search);
        query.setSingleLine(true);
        query.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        query.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(96)});
        query.setSaveEnabled(false);
        if(Build.VERSION.SDK_INT>=26)query.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        bar.addView(query,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));
        search=new Button(this);search.setId(android.view.View.generateViewId());search.setText(R.string.dictionary_entries_search_button);
        search.setAllCaps(true);search.setOnClickListener(v->search(true));
        bar.addView(search,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT));
        clearCategory=new Button(this);clearCategory.setId(android.view.View.generateViewId());
        clearCategory.setText(R.string.dictionary_clear_category);clearCategory.setAllCaps(true);
        clearCategory.setOnClickListener(v->confirmCategoryClear(category));
        clearCategory.setNextFocusLeftId(search.getId());
        bar.addView(clearCategory,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT));
        // Two native buttons: one compact measured width and height.
        int unspecified=android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED);
        search.measure(unspecified,unspecified);clearCategory.measure(unspecified,unspecified);
        int buttonWidth=Math.max(search.getMeasuredWidth(),clearCategory.getMeasuredWidth());
        int buttonHeight=Math.max(search.getMeasuredHeight(),clearCategory.getMeasuredHeight());
        search.setLayoutParams(new LinearLayout.LayoutParams(buttonWidth,buttonHeight));
        clearCategory.setLayoutParams(new LinearLayout.LayoutParams(buttonWidth,buttonHeight));
        root.addView(bar);
        // A native, borderless TV tab strip: focus immediately selects the category.
        // Each tab keeps normal button accessibility and a persistent themed underline.
        LinearLayout strip=new LinearLayout(this);strip.setOrientation(LinearLayout.HORIZONTAL);
        int[] filterLabels={R.string.dictionary_filter_all,R.string.dictionary_filter_words,
                R.string.dictionary_filter_emails,R.string.dictionary_filter_domains,
                R.string.dictionary_filter_search,R.string.dictionary_filter_multiline};
        DictionaryEntryCategory[] categories=DictionaryEntryCategory.values();
        tabs=new Button[categories.length];tabIndicators=new android.view.View[categories.length];
        for(int i=0;i<categories.length;i++){
            final DictionaryEntryCategory target=categories[i];
            LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);
            Button tab=new Button(this,null,android.R.attr.borderlessButtonStyle);
            tab.setId(android.view.View.generateViewId());tab.setText(filterLabels[i]);
            tab.setAllCaps(false);tab.setSingleLine(true);tab.setMinWidth(dp(102));
            tab.setFocusable(true);tab.setClickable(true);
            tab.setOnFocusChangeListener((view,focused)->{if(focused)activateCategory(target);});
            tab.setOnClickListener(view->activateCategory(target));
            item.addView(tab,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT));
            android.view.View underline=new android.view.View(this);
            LinearLayout.LayoutParams indicatorParams=new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,dp(3));
            indicatorParams.setMargins(dp(8),0,dp(8),0);
            item.addView(underline,indicatorParams);
            strip.addView(item,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT));
            tabs[i]=tab;tabIndicators[i]=underline;
        }
        android.util.TypedValue themeAccent=new android.util.TypedValue();
        tabAccent=getTheme().resolveAttribute(android.R.attr.colorAccent,themeAccent,true)
                ? (themeAccent.resourceId!=0?androidx.core.content.ContextCompat.getColor(this,themeAccent.resourceId):themeAccent.data)
                : tabs[0].getCurrentTextColor();
        for(int i=0;i<tabs.length;i++){
            tabs[i].setNextFocusLeftId(tabs[Math.max(0,i-1)].getId());
            tabs[i].setNextFocusRightId(tabs[Math.min(tabs.length-1,i+1)].getId());
            tabs[i].setNextFocusUpId(search.getId());
        }
        HorizontalScrollView filterScroll=new HorizontalScrollView(this);
        filterScroll.setFillViewport(true);filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.setFocusable(false);
        filterScroll.addView(strip,new android.widget.FrameLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(filterScroll,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT));
        status=new TextView(this);status.setTextSize(15);status.setPadding(0,dp(4),0,dp(4));root.addView(status);
        list=new ListView(this);list.setId(android.view.View.generateViewId());list.setItemsCanFocus(false);list.setFocusable(true);
        listAdapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<String>());
        list.setAdapter(listAdapter);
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
        updateTabSelection();
        search(false);search.requestFocus();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void activateCategory(DictionaryEntryCategory target){
        if(target==category || listAdapter==null)return; // focus then OK does not repeat search
        category=target;
        updateTabSelection();
        search(false);
        if(!visible.isEmpty())list.setSelection(0);
    }
    private void updateTabSelection(){
        int selected=category.ordinal();
        for(int i=0;i<tabs.length;i++){
            boolean active=i==selected;
            tabs[i].setSelected(active);
            tabIndicators[i].setBackgroundColor(active?tabAccent:android.graphics.Color.TRANSPARENT);
        }
        int current=tabs[selected].getId();
        search.setNextFocusDownId(current);query.setNextFocusDownId(current);
        list.setNextFocusUpId(current);
        search.setNextFocusRightId(clearCategory.getId());
        clearCategory.setNextFocusDownId(current);
    }
    private void search(boolean focusResults){
        visible=LocalWordStore.get(this).search(query.getText().toString(),category);
        List<String> labels=new ArrayList<>(visible.size());
        for(LocalWordStore.StoredEntry entry:visible)labels.add(entry.word);
        if(!displayedLabels.equals(labels)){
            listAdapter.setNotifyOnChange(false);
            listAdapter.clear();listAdapter.addAll(labels);listAdapter.notifyDataSetChanged();
            displayedLabels=labels;
        }
        list.setFocusable(!visible.isEmpty());
        for(Button tab:tabs)tab.setNextFocusDownId(visible.isEmpty()?tab.getId():list.getId());
        status.setText(visible.isEmpty()?getString(R.string.dictionary_entries_empty):getString(R.string.dictionary_entries_count,visible.size()));
        if(focusResults){
            InputMethodManager ime=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
            if(ime!=null)ime.hideSoftInputFromWindow(query.getWindowToken(),0);
            if(!visible.isEmpty()){list.requestFocus();list.setSelection(0);}else search.requestFocus();
        }
    }
    private void confirmCategoryClear(DictionaryEntryCategory target){
        // Only explicit button activation opens this dialog. It never clears on focus or tab movement.
        if(target==null||target!=category)return;
        LocalWordStore store=LocalWordStore.get(this);
        LocalWordStore.CategoryClearPreview preview=store.prepareCategoryClear(target);
        if(preview==null||preview.count==0){
            Toast.makeText(this,target==DictionaryEntryCategory.ALL?R.string.dictionary_all_empty:R.string.dictionary_category_empty,Toast.LENGTH_SHORT).show();
            return;
        }
        AlertDialog dialog=new AlertDialog.Builder(this)
                .setTitle(R.string.dictionary_clear_category)
                .setMessage(target==DictionaryEntryCategory.ALL
                        ?getString(R.string.dictionary_clear_all_confirm,preview.count)
                        :getString(R.string.dictionary_clear_category_confirm,tabs[target.ordinal()].getText(),preview.count))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.dictionary_clear_category,(d,w)->{
                    if(category!=target){search(false);return;}
                    LocalWordStore.CategoryClearResult result=store.clearCategory(preview);
                    search(false);
                    if(result==LocalWordStore.CategoryClearResult.STALE){
                        Toast.makeText(this,target==DictionaryEntryCategory.ALL?R.string.dictionary_all_changed:R.string.dictionary_category_changed,Toast.LENGTH_SHORT).show();
                        clearCategory.post(()->confirmCategoryClear(target)); // new count and explicit consent after dialog closes
                    }else if(result==LocalWordStore.CategoryClearResult.FAILED){
                        Toast.makeText(this,R.string.dictionary_entries_changed,Toast.LENGTH_SHORT).show();
                    }else if(result==LocalWordStore.CategoryClearResult.CLEARED){
                        Toast.makeText(this,target==DictionaryEntryCategory.ALL?R.string.dictionary_all_cleared:R.string.dictionary_category_cleared,Toast.LENGTH_SHORT).show();
                    }
                }).create();
        // Repeated OK while the dialog opens cannot accidentally confirm deletion by default.
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus());
        dialog.show();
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
