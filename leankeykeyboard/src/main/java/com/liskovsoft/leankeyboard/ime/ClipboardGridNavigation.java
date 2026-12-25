package com.liskovsoft.leankeyboard.ime;

/** Pure TV-grid navigation, independent of Android views and clipboard contents. */
final class ClipboardGridNavigation {
    final int columns, rows;
    private int selected, action, armedAction;
    private boolean actions;
    private String selectedKey;
    interface KeyAt { String key(int index); }

    ClipboardGridNavigation(int columns, int rows) {
        this.columns = Math.max(1, columns);
        this.rows = Math.max(1, rows);
    }
    int pageSize() { return columns * rows; }
    int selected() { return selected; }
    int action() { return actions ? action : armedAction; }
    boolean inActions() { return actions; }
    boolean armed(){return !actions&&armedAction!=0;}
    boolean tileFocused(int index){return !actions&&index==selected;}
    int pageStart() { return selected / pageSize() * pageSize(); }
    static boolean targetsEntry(int value){return value==0||value==1||value==2||value==5||value==6;}

    void sync(int count) {
        selected = Math.max(0, Math.min(selected, count - 1));
        if (count == 0) { actions = true; action = 7; armedAction=0; }
    }
    void select(int index, int count) {
        selected = index;
        sync(count);
    }
    // Preserve the chosen entry across pin sorting or a newly received clipboard item.
    // False means its identity vanished; callers must not apply an action to a replacement.
    boolean syncEntries(int count,KeyAt keys){
        if(selectedKey!=null){
            for(int i=0;i<count;i++)if(selectedKey.equals(keys.key(i))){select(i,count);return true;}
            sync(count);rememberSelection(count,keys);return false;
        }
        sync(count);rememberSelection(count,keys);return true;
    }
    void rememberSelection(int count,KeyAt keys){
        sync(count);selectedKey=count==0?null:keys.key(selected);
    }
    void focusGrid(int count) {
        actions = false; action = 0; armedAction=0;
        sync(count);
    }
    void focusAction(int value) { actions = true; action = value;armedAction=0; }
    void enterTargetSelection(int count){
        if(!actions||!targetsEntry(action)||count<=0)return;
        armedAction=action;actions=false;sync(count);
    }
    boolean cancelMode(int count){
        if(count<=0||(!actions&&armedAction==0))return false;
        focusGrid(count);return true;
    }
    void horizontal(int step, int count) {
        sync(count);
        if (count == 0) return;
        if (actions) { action = (action + step + 8) % 8;armedAction=0; }
        else select(selected + step, count);
    }
    void vertical(int step, int count) {
        sync(count);
        if (count == 0) return;
        if (actions) {
            if (step > 0) {
                if(targetsEntry(action))enterTargetSelection(count);
                else focusGrid(count);
            }else {
                int previousPage=pageStart()-pageSize();
                if(previousPage>=0){
                    int oldAction=action;
                    select(previousPage+(rows-1)*columns+selected%columns,count);
                    if(targetsEntry(oldAction))enterTargetSelection(count);
                    else focusGrid(count);
                }
            }
            return;
        }
        int start=pageStart();
        int row=(selected-start)/columns;
        if(step<0){
            if(row==0)focusAction(armedAction);
            else select(selected-columns,count);
        }else{
            int nextRow=start+(row+1)*columns;
            if(row==rows-1){
                int nextPage=start+pageSize();
                if(nextPage<count)select(nextPage+selected%columns,count);
            }else if(nextRow<count)select(Math.min(selected+columns,count-1),count);
        }
    }
}
