package pt.molduratv;

import android.content.Context;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.time.ZoneId;
import java.util.concurrent.Executor;
import java.util.function.ToLongFunction;

/** Discreet clock/capture date. Metadata is read on the caller's worker, never on the UI thread. */
final class ScreenInfo {
    final TextView view;
    private final int mode;
    private final Executor worker;
    private final ToLongFunction<MediaEntry> capture;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=this::render;
    private PhotoSlides.Slide slide;
    private long first,second;
    private int generation,shift;
    ScreenInfo(Context context,int mode,Executor worker,ToLongFunction<MediaEntry> capture) {
        this.mode=mode; this.worker=worker; this.capture=capture;
        view=new TextView(context); view.setTextColor(Color.WHITE); view.setTextSize(20); view.setGravity(Gravity.END);
        view.setShadowLayer(6,0,1,Color.BLACK); view.setFocusable(false); view.setVisibility(View.GONE);
        view.setLayoutParams(position());
    }
    private FrameLayout.LayoutParams position() {
        FrameLayout.LayoutParams layout=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);
        // A few pixels per slide avoid keeping identical bright pixels lit for hours.
        float density=view.getResources().getDisplayMetrics().density; int margin=Math.round((28+4*(shift%5))*density);
        layout.setMarginEnd(margin); layout.bottomMargin=margin; return layout;
    }
    void slide(PhotoSlides.Slide next) {
        if(mode==OverlayText.OFF) return;
        if(next!=slide) {
            slide=next; first=second=0; shift++; view.setLayoutParams(position());
            int token=++generation;
            if(next!=null && OverlayText.date(mode)) worker.execute(()-> {
                long a=capture.applyAsLong(next.first),b=next.paired()?capture.applyAsLong(next.second):0;
                handler.post(()-> { if(token==generation) { first=a; second=b; render(); } });
            });
        }
        render();
    }
    private void render() {
        handler.removeCallbacks(tick);
        long now=System.currentTimeMillis();
        String text=slide==null?"":OverlayText.build(mode,now,slide.paired(),first,second,ZoneId.systemDefault());
        view.setText(text); view.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);
        if(slide!=null && OverlayText.clock(mode)) handler.postDelayed(tick,60000-now%60000);
    }
    void stop() { generation++; slide=null; handler.removeCallbacksAndMessages(null); }
}
