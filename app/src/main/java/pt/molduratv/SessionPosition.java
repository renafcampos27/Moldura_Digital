package pt.molduratv;

import android.content.*;
import java.util.List;

/** Last presented original, shared by the activity and the dream. Random order has no meaningful position. */
final class SessionPosition {
    private final SharedPreferences preferences;
    private final boolean enabled;
    SessionPosition(Context context,boolean resume,int order) {
        preferences=context.getApplicationContext().getSharedPreferences("session",0); enabled=applies(resume,order);
    }
    static boolean applies(boolean resume,int order) { return resume && order!=CollectionOrder.RANDOM; }
    /** Zero when the saved original is no longer part of the prepared session. */
    static int index(List<PhotoSlides.Slide> slides,String uri) {
        return Math.max(0,find(slides,uri));
    }
    static boolean has(List<PhotoSlides.Slide> slides,String uri) { return find(slides,uri)>=0; }
    private static int find(List<PhotoSlides.Slide> slides,String uri) {
        if(uri!=null) for(int i=0;i<slides.size();i++) {
            PhotoSlides.Slide slide=slides.get(i);
            if(slide.first.uri.equals(uri) || slide.paired() && slide.second.uri.equals(uri)) return i;
        }
        return -1;
    }
    /** The saved original when this collection still has it: the session must reach it before it opens. */
    String wanted(List<MediaEntry> entries) {
        String uri=enabled?preferences.getString("last",null):null;
        if(uri!=null) for(MediaEntry entry:entries) if(entry.uri.equals(uri)) return uri;
        return null;
    }
    int start(List<PhotoSlides.Slide> slides) { return enabled?index(slides,preferences.getString("last",null)):0; }
    void save(PhotoSlides.Slide slide) {
        if(!enabled || slide==null) return;
        SharedPreferences.Editor edit=preferences.edit();
        if(!slide.first.uri.equals(preferences.getString("last",null))) edit.putString("last",slide.first.uri).remove("at");
        edit.apply();
    }
    /** Where a long video was left; a video hardly begun, or almost over, starts again. */
    static long worthKeeping(long at,long duration) { return duration>0 && at>=30_000 && duration-at>=30_000?at:0; }
    void leave(PhotoSlides.Slide slide,long at,long duration) {
        if(!enabled || slide==null || !slide.first.uri.equals(preferences.getString("last",null))) return;
        long kept=single(slide)?worthKeeping(at,duration):0;
        if(kept==preferences.getLong("at",0)) return;
        if(kept>0) preferences.edit().putLong("at",kept).apply(); else preferences.edit().remove("at").apply();
    }
    long moment(PhotoSlides.Slide slide) {
        return enabled && single(slide) && slide.first.uri.equals(preferences.getString("last",null))?preferences.getLong("at",0):0;
    }
    private static boolean single(PhotoSlides.Slide slide) { return !slide.paired() && !slide.first.isPhoto(); }
    /** A finished presentation starts again from the beginning. */
    void clear() { if(enabled) preferences.edit().remove("last").remove("at").apply(); }
}
