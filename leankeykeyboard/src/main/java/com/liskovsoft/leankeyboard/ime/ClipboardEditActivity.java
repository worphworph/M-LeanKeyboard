package com.liskovsoft.leankeyboard.ime;
import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import com.liskovsoft.leankeykeyboard.R;
/** Explicit local editing of one existing history entry. */
public final class ClipboardEditActivity extends Activity {
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        String old=getIntent().getStringExtra("entry");
        if(!ClipboardHistory.valid(old)){finish();return;}
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        EditText edit=new EditText(this);edit.setText(old);edit.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        root.addView(edit,new LinearLayout.LayoutParams(-1,0,1));
        Button save=new Button(this);save.setText(R.string.clipboard_save);root.addView(save);
        save.setOnClickListener(v->{if(ClipboardHistory.get(this).replace(old,edit.getText().toString()))finish();
            else Toast.makeText(this,R.string.clipboard_edit_failed,Toast.LENGTH_SHORT).show();});
        setContentView(root);edit.requestFocus();
    }
}
