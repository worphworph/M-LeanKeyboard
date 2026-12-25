package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.liskovsoft.leankeyboard.addons.theme.KeyboardThemePalette;
import com.liskovsoft.leankeyboard.addons.theme.ThemeManager;
import com.liskovsoft.leankeykeyboard.R;
import java.util.List;

/** Modal local history overlay. DPAD events are routed by the keyboard controller. */
final class ClipboardPanel extends LinearLayout {
    private final ClipboardGridNavigation navigation;
    private final KeyboardThemePalette palette;
    private static final float TILE_TEXT_SIZE_SP=12f, ACTION_TEXT_SIZE_SP=15f;
    private static final int SURFACE_CORNER_DP=5, HEADER_DP=24, ROW_GAP_DP=4, COLUMN_GAP_DP=6;
    private final int panelHeight;
    private final ClipboardHistory history;
    private final LeanbackImeService service;
    private final Runnable close;
    private final long editorGeneration;
    private int confirmAction;
    private boolean confirmClear;

    ClipboardPanel(LeanbackImeService service, ClipboardHistory history, Runnable close, int panelHeight, int panelWidth) {
        super(service);
        this.service = service;
        this.history = history;
        this.close = close;
        this.editorGeneration = service.editorGeneration();
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(dp(8), dp(4), dp(8), dp(4));
        this.panelHeight = panelHeight;
        int chrome = dp(HEADER_DP) + getPaddingTop() + getPaddingBottom();
        navigation = new ClipboardGridNavigation(
                ClipboardPanelLayout.gridColumns(panelWidth - getPaddingLeft() - getPaddingRight(), dp(144)),
                ClipboardPanelLayout.gridRows(panelHeight, chrome, dp(64) + dp(ROW_GAP_DP)));
        // Theme is resolved once per opening, from the same palette as the active keyboard.
        palette = ThemeManager.currentPalette(service);
        setBackgroundColor(palette.keyboardBackground);
        setClickable(true);
        render();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(CharSequence label,float size,boolean focused) {
        return text(label,size,focused,false,0);
    }

    private TextView text(CharSequence label,float size,boolean focused,boolean header,int action) {
        TextView view=new TextView(getContext());
        view.setText(label);
        view.setTextSize(size);
        view.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        view.setTextColor(palette.keyText);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        applySurface(view,focused,header,action);
        // Keep clipboard geometry explicit in every focus state.
        view.setPadding(dp(10),0,dp(10),0);
        return view;
    }

    private void applySurface(TextView view,boolean focused,boolean header,int action) {
        // One exact geometry, fill and outline in both states. Native selector
        // alpha is already composited by the palette, so no second drawable.
        android.graphics.drawable.GradientDrawable surface=new android.graphics.drawable.GradientDrawable();
        surface.setColor(header
                ? (focused?palette.focusedHeaderBackground():palette.headerBackground())
                : (focused?palette.focusedBackground():palette.cardBackground()));
        surface.setCornerRadius(dp(SURFACE_CORNER_DP));
        surface.setStroke(dp(1),focused?palette.focusedStroke()
                :(header?palette.headerStroke():palette.cardStroke()));
        view.setBackground(surface);
    }

    private void row(CharSequence value,boolean focused) {
        LayoutParams params=new LayoutParams(LayoutParams.MATCH_PARENT,0,1);
        params.setMargins(0,dp(2),0,dp(2));
        addView(text(value,ACTION_TEXT_SIZE_SP,focused),params);
    }

    private List<ClipboardHistory.Entry> orderedEntries() {
        List<ClipboardHistory.Entry> entries = new java.util.ArrayList<>(history.snapshot());
        java.util.Collections.sort(entries, (a, b) -> Boolean.compare(b.pinned, a.pinned));
        return entries;
    }

    private void render() {
        removeAllViews();
        List<ClipboardHistory.Entry> entries = orderedEntries();
        navigation.syncEntries(entries.size(),index->entries.get(index).text);
        int selected = navigation.selected();
        int first = navigation.pageStart();
        int end = Math.min(entries.size(), first + navigation.pageSize());
        String range = entries.isEmpty() ? "  •  0" : "  •  " + (first + 1) + "–" + end + "/" + entries.size();
        if (confirmClear) {
            row(getResources().getString(R.string.clipboard_confirm_clear), false);
            row(getResources().getString(confirmAction == 0 ? R.string.clipboard_cancel : R.string.clipboard_clear_all), true);
            row("←   →     OK", false);
            return;
        }
        // The action strip is the first child; no extra row or change to modal height.
        int[] labels={R.string.clipboard_paste,
                !entries.isEmpty()&&entries.get(selected).pinned?R.string.clipboard_unpin:R.string.clipboard_pin,
                R.string.clipboard_delete,R.string.clipboard_clear_unpinned,
                R.string.clipboard_clear_all,R.string.clipboard_copy,R.string.clipboard_edit,R.string.clipboard_close};
        boolean actionsFocused=navigation.inActions();
        int action=navigation.action();
        String headerLabel=actionsFocused
                ?"‹   "+getResources().getString(labels[action])+"   ›     OK    ↓"
                :navigation.armed()
                    ?getResources().getString(R.string.clipboard_choose_entry,getResources().getString(labels[action]),selected+1)
                    :"OK  •  "+getResources().getString(R.string.clipboard_paste)+"       ↑  •  ⋯";
        if(actionsFocused&&first>0)headerLabel+="    ↑ "+Math.max(1,first-navigation.pageSize()+1)+"–"+first;
        else if(!actionsFocused&&end<entries.size())headerLabel+="    ↓ "+(end+1)+"–"+
                Math.min(entries.size(),end+navigation.pageSize());
        String headerPrefix=getResources().getString(R.string.clipboard_title)+range+"     ·     ";
        android.text.SpannableString headerText=new android.text.SpannableString(headerPrefix+headerLabel);
        if(action==0||action==5||action==6){
            String actionLabel=getResources().getString(labels[action]);
            int labelStart=headerLabel.indexOf(actionLabel);
            if(labelStart>=0)headerText.setSpan(
                    new android.text.style.ForegroundColorSpan(palette.headerActionText(action,actionsFocused)),
                    headerPrefix.length()+labelStart,headerPrefix.length()+labelStart+actionLabel.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView header=text(headerText,ACTION_TEXT_SIZE_SP,actionsFocused,true,action);
        header.setGravity(Gravity.CENTER);header.setIncludeFontPadding(false);
        addView(header,new LayoutParams(LayoutParams.MATCH_PARENT,dp(HEADER_DP)));

        if (entries.isEmpty()) {
            TextView empty = text(getResources().getString(R.string.clipboard_empty), ACTION_TEXT_SIZE_SP, false);
            empty.setGravity(Gravity.CENTER);
            empty.setBackgroundColor(Color.TRANSPARENT);
            addView(empty, gridRowParams());
        } else {
            int tileHeight = ClipboardPanelLayout.minimumGridRowHeight(panelHeight, dp(HEADER_DP),
                    getPaddingTop(), getPaddingBottom(), navigation.rows, dp(ROW_GAP_DP));
            for (int r = 0; r < navigation.rows; r++) {
                LinearLayout line = new LinearLayout(getContext());
                line.setOrientation(HORIZONTAL);
                addView(line, gridRowParams());
                for (int col = 0; col < navigation.columns; col++) {
                    int index = first + r * navigation.columns + col;
                    LayoutParams params = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
                    params.setMargins(0, 0, ClipboardPanelLayout.gapAfterColumn(col, navigation.columns, dp(COLUMN_GAP_DP)), 0);
                    if (index < entries.size()) {
                        ClipboardHistory.Entry entry = entries.get(index);
                        String preview = entry.text.replace('\r', ' ').replace('\n', ' ');
                        TextView item = text((entry.pinned ? "★  " : "") + (index + 1) + ".  " + preview,
                                TILE_TEXT_SIZE_SP, navigation.tileFocused(index));
                        // Only the active region is highlighted. The selected index is retained
                        // invisibly while the action header has focus, so DOWN returns to it.
                        item.setSingleLine(false);
                        item.setGravity(Gravity.TOP | Gravity.LEFT);
                        item.setIncludeFontPadding(false);
                        item.setPadding(dp(7), dp(4), dp(7), dp(4));
                        int lineHeight = Math.max(1, item.getPaint().getFontMetricsInt(null));
                        item.setMaxLines(Math.max(1, Math.min(4, (tileHeight - dp(8)) / lineHeight)));
                        item.setEllipsize(TextUtils.TruncateAt.END);
                        line.addView(item, params);
                    } else {
                        line.addView(new android.view.View(getContext()), params);
                    }
                }
            }
        }

    }

    /** Every row shares header's exact outer edges. A leading vertical gap
     * gives equal spacing from header to first row and between all rows. */
    private LayoutParams gridRowParams() {
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1);
        params.topMargin = dp(ROW_GAP_DP);
        return params;
    }

    boolean onRemoteKeyUp(int code) {
        if (editorGeneration != service.editorGeneration() || !service.isClipboardPanelAllowed()) {
            android.util.Log.i("ClipboardPanel", "clipboard history close: editor changed or not allowed");
            close.run();
            return true;
        }
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
            if (confirmClear) {
                confirmClear = false;
                navigation.focusAction(4);
                render();
            } else if(navigation.cancelMode(history.snapshot().size()))render();
            else close.run();
            return true;
        }
        boolean enter = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        if (enter) android.util.Log.i("ClipboardPanel", "clipboard history confirmed action=" + navigation.action());
        if (confirmClear) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) confirmAction = 1 - confirmAction;
            else if (enter) {
                if (confirmAction == 1) history.clear(true);
                confirmClear = false;
                navigation.focusAction(4);
            }
            render();
            return true;
        }
        boolean arrow=code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN||
                code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT;
        if(!enter&&!arrow)return true; // do not rebind an unseen target on unrelated input
        List<ClipboardHistory.Entry> entries = orderedEntries();
        boolean wasGrid=!navigation.inActions();
        boolean sameEntry=navigation.syncEntries(entries.size(),index->entries.get(index).text);
        if(enter&&wasGrid&&!sameEntry){render();return true;} // never apply to an entry that replaced the selected one
        int action = navigation.action();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: navigation.vertical(-1, entries.size()); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: navigation.vertical(1, entries.size()); break;
            case KeyEvent.KEYCODE_DPAD_LEFT: navigation.horizontal(-1, entries.size()); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: navigation.horizontal(1, entries.size()); break;
            default:
                if (!enter) return true;
                if (action == 7 || entries.isEmpty()) {
                    close.run();
                    return true;
                }
                // Toolbar OK selects an operation; it never mutates the default/newest tile.
                if(navigation.inActions()&&ClipboardGridNavigation.targetsEntry(action)){
                    navigation.enterTargetSelection(entries.size());render();return true;
                }
                ClipboardHistory.Entry entry = entries.get(navigation.selected());
                if (action == 0) {
                    // Commit against the active editor before disposing the overlay.
                    if (service.isClipboardHistoryAllowed()) {
                        if (service.pasteHistoryText(editorGeneration, entry.text)) close.run();
                        else android.widget.Toast.makeText(service, R.string.clipboard_paste_failed, android.widget.Toast.LENGTH_LONG).show();
                    } else {
                        if (service.copyHistoryText(entry.text)) {
                            close.run();
                            android.widget.Toast.makeText(service, R.string.clipboard_manual_paste, android.widget.Toast.LENGTH_LONG).show();
                        } else android.widget.Toast.makeText(service, R.string.clipboard_paste_failed, android.widget.Toast.LENGTH_LONG).show();
                    }
                    return true;
                } else if (action == 1) {
                    history.togglePin(entry.text);
                    navigation.focusGrid(entries.size());render();return true;
                }
                else if (action == 2) {
                    history.remove(entry.text);
                    navigation.focusGrid(entries.size());render();return true;
                }
                else if (action == 3) { history.clear(false); navigation.focusGrid(history.snapshot().size()); }
                else if (action == 4) { confirmClear = true; confirmAction = 0; }
                else if (action == 5) { service.copyHistoryText(entry.text); close.run();return true; }
                else if (action == 6) {
                    android.content.Intent i=new android.content.Intent(service,ClipboardEditActivity.class).putExtra("entry",entry.text);
                    i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    close.run();service.startActivity(i);return true;
                }
        }
        // Movement chooses the entry displayed at the new grid location; mutations
        // return earlier or rebind by identity during render.
        if(arrow)
            navigation.rememberSelection(entries.size(),index->entries.get(index).text);
        render();
        return true;
    }
}
