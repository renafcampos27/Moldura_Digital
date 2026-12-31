package pt.molduratv;

import android.content.Context;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Playback controls in their own strip below the picture; the stage shrinks so nothing is covered. */
@android.annotation.SuppressLint("ViewConstructor") // Created only in code, never from XML.
final class PresentationBar extends LinearLayout {
    static final int HEIGHT=108;
    interface Actions { void previous(); void playPause(); void next(); /** direction is -1 or 1; held is how long the button has been down. */ void seek(int direction,long held,long now); void info(); void music(); }
    final TextView title,detail;
    private final Button play,back,forward;
    private final ProgressBar progress;
    /** music adds the button that commands the app playing in the background. */
    PresentationBar(Context context,Actions actions,boolean music) {
        super(context); setOrientation(VERTICAL); setBackgroundColor(TvStyle.BG); setVisibility(GONE);
        progress=new ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal); progress.setMax(1000); progress.setFocusable(false);
        progress.setProgressTintList(TvStyle.accent()); progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(TvStyle.MUTED));
        addView(progress,new LayoutParams(-1,dp(4)));
        // The name has a whole line: next to the buttons it had no room with large text or two file names.
        LinearLayout words=new LinearLayout(context); words.setGravity(Gravity.CENTER_VERTICAL); words.setPadding(dp(48),dp(8),dp(48),0);
        title=line(16,TvStyle.TEXT); detail=line(14,TvStyle.MUTED);
        LayoutParams wide=new LayoutParams(0,-2,1); wide.setMarginEnd(dp(20)); words.addView(title,wide); words.addView(detail); addView(words);
        LinearLayout row=new LinearLayout(context); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(48),0,dp(40),0);
        row.addView(button("Anterior",actions::previous));
        back=seek("−10 s",-1,actions); back.setContentDescription("Recuar 10 segundos"); row.addView(back);
        play=button("Continuar",actions::playPause); play.setMinWidth(dp(124)); row.addView(play);
        forward=seek("+10 s",1,actions); forward.setContentDescription("Avançar 10 segundos"); row.addView(forward);
        row.addView(button("Seguinte",actions::next)); row.addView(button("Informação",actions::info));
        if(music) row.addView(button("Música",actions::music));
        addView(row,new LayoutParams(-1,0,1));
    }
    private int dp(int value) { return TvStyle.dp(getContext(),value); }
    private TextView line(int size,int color) {
        TextView view=TvStyle.text(getContext(),"",size,color); view.setPadding(0,0,0,0); view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); return view;
    }
    private Button button(String title,Runnable action) {
        Button view=TvStyle.button(getContext(),title,false,action); view.setTextSize(15); view.setMinWidth(0); view.setMinimumWidth(0);
        LayoutParams params=new LayoutParams(-2,dp(52)); params.setMarginEnd(dp(8)); view.setLayoutParams(params); return view;
    }
    /** One press moves ten seconds; held, it goes on until the button is let go. */
    private Button seek(String title,int direction,Actions actions) {
        Button view=button(title,()->actions.seek(direction,0,android.os.SystemClock.uptimeMillis())); boolean[] held={false};
        view.setOnKeyListener((v,key,event)-> {
            if(key!=KeyEvent.KEYCODE_DPAD_CENTER && key!=KeyEvent.KEYCODE_ENTER && key!=KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
            if(event.getAction()==KeyEvent.ACTION_DOWN) {
                held[0]=event.getRepeatCount()>0;
                if(held[0]) actions.seek(direction,Math.max(1,event.getEventTime()-event.getDownTime()),event.getEventTime());
                return held[0];
            }
            boolean was=held[0]; held[0]=false; if(was) v.setPressed(false); return was; // Letting go is not another press.
        });
        return view;
    }
    boolean shown() { return getVisibility()==VISIBLE; }
    void focusPlay() { play.requestFocus(); }
    /** A pair has two independent durations, and a photograph none: only one video shows time and seeking. */
    void state(String name,String place,boolean playing,boolean timed,long position,long duration) {
        title.setText(name); play.setText(playing?"Pausa":"Continuar");
        boolean known=timed && duration>0;
        String text=playing?place:place+" · Em pausa";
        detail.setText(known?text+" · "+time(position)+" / "+time(duration):text);
        progress.setVisibility(known?VISIBLE:INVISIBLE); if(known) progress.setProgress((int)Math.max(0,Math.min(1000,position*1000/duration)));
        if(!known && (back.isFocused() || forward.isFocused())) focusPlay();
        back.setVisibility(known?VISIBLE:GONE); forward.setVisibility(known?VISIBLE:GONE);
    }
    static String time(long millis) {
        long seconds=Math.max(0,millis)/1000;
        return seconds>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60):String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
    }
}
