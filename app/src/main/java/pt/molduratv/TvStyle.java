package pt.molduratv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.*;

/** The only place for colours, focus and text styles shared by the home screen, menus and playback bar. */
final class TvStyle {
    static final int BG=Color.rgb(16,25,31),PANEL=Color.rgb(27,43,51),FOCUS=Color.rgb(37,70,73);
    static final int ACCENT=Color.rgb(113,226,194),TEXT=Color.rgb(238,246,248),MUTED=Color.rgb(174,190,196);
    private TvStyle() {}
    static int dp(Context context,int value) { return Math.round(value*context.getResources().getDisplayMetrics().density); }
    static GradientDrawable background(Context context,int color,int stroke) {
        GradientDrawable drawable=new GradientDrawable(); drawable.setColor(color); drawable.setCornerRadius(dp(context,12));
        if(stroke!=0) drawable.setStroke(dp(context,3),stroke); return drawable;
    }
    static TextView text(Context context,String value,int size,int color) {
        TextView view=new TextView(context); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setPadding(0,dp(context,5),0,dp(context,5)); return view;
    }
    static Button button(Context context,String title,boolean primary,Runnable click) {
        Button view=new Button(context); view.setText(title); view.setTextSize(16); view.setAllCaps(false);
        view.setPadding(dp(context,18),dp(context,8),dp(context,18),dp(context,8)); view.setStateListAnimator(null);
        paint(view,primary,false); view.setOnFocusChangeListener((v,focused)->paint(view,primary,focused));
        view.setOnClickListener(v->click.run());
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,dp(context,56));
        params.setMargins(0,dp(context,6),dp(context,12),dp(context,6)); view.setLayoutParams(params); return view;
    }
    private static void paint(Button view,boolean primary,boolean focused) {
        Context context=view.getContext();
        view.setBackground(primary?background(context,ACCENT,focused?Color.WHITE:0):background(context,focused?FOCUS:PANEL,focused?ACCENT:0));
        view.setTextColor(primary?BG:focused?ACCENT:TEXT);
    }
    static ColorStateList accent() { return ColorStateList.valueOf(ACCENT); }
    static void focusable(View view) {
        Context context=view.getContext(); view.setFocusable(true); view.setClickable(true); view.setBackground(background(context,PANEL,0));
        view.setOnFocusChangeListener((v,focused)->v.setBackground(background(context,focused?FOCUS:PANEL,focused?ACCENT:0)));
    }
}
