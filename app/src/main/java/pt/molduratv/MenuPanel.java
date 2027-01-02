package pt.molduratv;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.*;

/** Side panel used by every menu: sections, current values in sight and Back to the previous level. */
final class MenuPanel {
    private final Context context;
    private final MenuPanel parent;
    private final Dialog dialog;
    private final LinearLayout list;
    private final List<Runnable> values=new ArrayList<>();
    private View first;
    private MenuPanel below;
    MenuPanel(Context context,String title,String hint) { this(context,null,title,hint); }
    private MenuPanel(Context context,MenuPanel parent,String title,String hint) {
        this.context=context; this.parent=parent;
        dialog=new Dialog(context,android.R.style.Theme_Material_Dialog_NoActionBar); dialog.setTitle(title);
        LinearLayout root=new LinearLayout(context); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(TvStyle.BG);
        root.setPadding(dp(28),dp(28),dp(28),dp(16));
        TextView heading=TvStyle.text(context,title,24,TvStyle.TEXT); heading.setTypeface(null,Typeface.BOLD); androidx.core.view.ViewCompat.setAccessibilityHeading(heading,true); root.addView(heading);
        if(hint!=null) root.addView(TvStyle.text(context,hint,14,TvStyle.MUTED));
        ScrollView scroll=new ScrollView(context); scroll.setFocusable(false); scroll.setVerticalScrollBarEnabled(false); scroll.setVerticalFadingEdgeEnabled(true); scroll.setClipToPadding(false); scroll.setPadding(0,dp(8),0,dp(12));
        list=new LinearLayout(context); list.setOrientation(LinearLayout.VERTICAL); scroll.addView(list);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        dialog.setContentView(root,new ViewGroup.LayoutParams(-1,-1));
        // Covers every way of coming back: a child panel, a confirmation or an Android dialog.
        root.getViewTreeObserver().addOnWindowFocusChangeListener(focused->{ if(focused) refresh(); });
    }
    private int dp(int value) { return TvStyle.dp(context,value); }
    MenuPanel child(String title,String hint) { below=new MenuPanel(context,this,title,hint); return below; }
    MenuPanel section(String title) {
        TextView label=TvStyle.text(context,title,14,TvStyle.ACCENT); label.setPadding(dp(4),dp(list.getChildCount()==0?4:16),0,dp(4));
        androidx.core.view.ViewCompat.setAccessibilityHeading(label,true); list.addView(label); return this;
    }
    /** The panel stays open under whatever the action shows. */
    MenuPanel row(String title,Supplier<String> value,Runnable action) { add(title,value,null,action); return this; }
    MenuPanel row(String title,String value,Runnable action) { return row(title,value==null?null:()->value,action); }
    /** Leaves every open level before running, for actions that take over the screen. */
    MenuPanel leave(String title,String value,Runnable action) { return row(title,value,()->{ close(); action.run(); }); }
    MenuPanel toggle(String title,BooleanSupplier current,String on,String off,Runnable change) {
        return row(title,()->current.getAsBoolean()?on:off,change);
    }
    MenuPanel choice(String title,String hint,String[] labels,String[] notes,IntSupplier current,IntConsumer change) {
        return row(title,()->labels[current.getAsInt()],()->{
            MenuPanel options=child(title,hint);
            for(int i=0;i<labels.length;i++) {
                int index=i; boolean selected=i==current.getAsInt();
                View row=options.add(labels[i],notes==null?null:()->notes[index],selected,()->{ change.accept(index); options.dialog.dismiss(); });
                if(selected) options.first=row;
            }
            options.show();
        });
    }
    private View add(String title,Supplier<String> value,Boolean selected,Runnable action) {
        LinearLayout row=new LinearLayout(context); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(dp(56));
        row.setPadding(dp(16),dp(8),dp(16),dp(8)); TvStyle.focusable(row); row.setOnClickListener(v->{ action.run(); refresh(); });
        LinearLayout words=new LinearLayout(context); words.setOrientation(LinearLayout.VERTICAL);
        TextView name=TvStyle.text(context,title,16,TvStyle.TEXT); name.setPadding(0,0,0,0); words.addView(name);
        if(value!=null) {
            TextView detail=TvStyle.text(context,"",14,TvStyle.MUTED); detail.setPadding(0,dp(2),0,0); words.addView(detail);
            Runnable update=()->detail.setText(value.get()); update.run(); values.add(update);
        }
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        if(selected!=null) {
            row.setSelected(selected);
            TextView mark=TvStyle.text(context,selected?"✓":"",20,TvStyle.ACCENT); mark.setPadding(dp(12),0,0,0); mark.setContentDescription(selected?"Selecionado":null); row.addView(mark);
        }
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2); params.setMargins(0,dp(4),0,dp(4)); list.addView(row,params);
        if(first==null) first=row; return row;
    }
    private void refresh() { for(Runnable value:values) value.run(); }
    MenuPanel show() {
        if(first!=null) first.setFocusedByDefault(true);
        if(parent!=null) dialog.setOnDismissListener(closed->parent.refresh());
        dialog.show(); Window window=dialog.getWindow();
        if(window!=null) {
            window.setBackgroundDrawable(new ColorDrawable(TvStyle.BG)); window.setGravity(Gravity.END);
            window.setLayout(Math.min(dp(480),context.getResources().getDisplayMetrics().widthPixels),ViewGroup.LayoutParams.MATCH_PARENT);
            if(parent==null) window.setDimAmount(.5f); else window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        // The current choice, or the first row, once the panel has been laid out.
        if(first!=null) { first.requestFocus(); first.post(()->{ if(!first.isFocused()) first.requestFocus(); }); }
        return this;
    }
    /** Every open level, above and below this one. */
    void close() { if(parent!=null) parent.close(); else dismiss(); }
    private void dismiss() { if(below!=null) below.dismiss(); below=null; if(dialog.isShowing()) dialog.dismiss(); }
    View content() { return ((ViewGroup)dialog.findViewById(android.R.id.content)).getChildAt(0); }
}
