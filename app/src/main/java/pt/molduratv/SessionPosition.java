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
    static boolean applies(boolean resume,int order) { return resume && order!=2; }
    /** Zero when the saved original is no longer part of the prepared session. */
    static int index(List<PhotoSlides.Slide> slides,String uri) {
        if(uri!=null) for(int i=0;i<slides.size();i++) {
            PhotoSlides.Slide slide=slides.get(i);
            if(slide.first.uri.equals(uri) || slide.paired() && slide.second.uri.equals(uri)) return i;
        }
        return 0;
    }
    int start(List<PhotoSlides.Slide> slides) { return enabled?index(slides,preferences.getString("last",null)):0; }
    void save(PhotoSlides.Slide slide) { if(enabled && slide!=null) preferences.edit().putString("last",slide.first.uri).apply(); }
    /** A finished presentation starts again from the beginning. */
    void clear() { if(enabled) preferences.edit().remove("last").apply(); }
}
