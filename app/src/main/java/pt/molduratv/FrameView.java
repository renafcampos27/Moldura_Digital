package pt.molduratv;

import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;

/** Shows the pictures decoded by the app over the video surface, inside the same frame, so sizing and cuts stay the same. */
@androidx.media3.common.util.UnstableApi
final class FrameView extends View implements OldVideoRenderer.Sink {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect area=new Rect();
    private OldVideoRenderer.Frame current;
    OldVideoRenderer source;
    FrameView(Context context) { super(context); setVisibility(GONE); setFocusable(false); }
    @Override public void frame(OldVideoRenderer.Frame frame) {
        main.post(()-> { OldVideoRenderer.Frame old=current; current=frame; setVisibility(VISIBLE); invalidate(); if(old!=null) old.release(); });
    }
    @Override public void clear() {
        main.post(()-> { OldVideoRenderer.Frame old=current; current=null; setVisibility(GONE); invalidate(); if(old!=null) old.release(); });
    }
    boolean showing() { return current!=null; }
    @Override protected void onDraw(Canvas canvas) {
        if(current==null || current.bitmap==null) return;
        area.set(0,0,getWidth(),getHeight()); canvas.drawBitmap(current.bitmap,null,area,paint);
    }
}
