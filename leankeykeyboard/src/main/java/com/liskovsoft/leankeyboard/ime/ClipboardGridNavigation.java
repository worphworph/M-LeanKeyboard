package com.liskovsoft.leankeyboard.ime;

/** Pure TV-grid navigation, independent of Android views and clipboard contents. */
final class ClipboardGridNavigation {
    final int columns, rows;
    private int selected, action;
    private boolean actions;

    ClipboardGridNavigation(int columns, int rows) {
        this.columns = Math.max(1, columns);
        this.rows = Math.max(1, rows);
    }
    int pageSize() { return columns * rows; }
    int selected() { return selected; }
    int action() { return actions ? action : 0; }
    boolean inActions() { return actions; }
    boolean tileFocused(int index){return !actions&&index==selected;}
    int pageStart() { return selected / pageSize() * pageSize(); }

    void sync(int count) {
        selected = Math.max(0, Math.min(selected, count - 1));
        if (count == 0) { actions = true; action = 7; }
    }
    void select(int index, int count) {
        selected = index;
        sync(count);
    }
    void focusGrid(int count) {
        actions = false; action = 0;
        sync(count);
    }
    void focusAction(int value) { actions = true; action = value; }

    void horizontal(int step, int count) {
        sync(count);
        if (count == 0) return;
        if (actions) action = (action + step + 8) % 8;
        else select(selected + step, count);
    }
    void vertical(int step, int count) {
        sync(count);
        if (count == 0) return;
        if (actions) {
            if (step > 0) focusGrid(count); // header sits immediately above the selected card
            else {
                int previousPage=pageStart()-pageSize();
                if(previousPage>=0){
                    select(previousPage+(rows-1)*columns+selected%columns,count);
                    focusGrid(count);
                }
            }
            return;
        }
        int start=pageStart();
        int row=(selected-start)/columns;
        if(step<0){
            if(row==0)focusAction(0);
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
