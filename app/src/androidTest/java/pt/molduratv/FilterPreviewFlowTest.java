package pt.molduratv;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class FilterPreviewFlowTest {
    @Test public void previewCountsExpandedPartsWithoutCreatingPlaybackSlides() {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        MediaEntry a=new MediaEntry("file:///not-read/a.jpg","a.jpg","image/jpeg",0),b=new MediaEntry("file:///not-read/b.mp4","b.mp4","video/mp4",0);
        SessionPreparer.Result result=SessionPreparer.analyze(context,Arrays.asList(a,b),0,0,0,0,LivePhotos.SEPARATE,PlaybackFilter.all(),16d/9,new PhotoMetadata(context.getContentResolver()),()->false,false);
        assertTrue(result.slides.isEmpty()); assertEquals(2,result.preview.found); assertEquals(1,result.preview.photos); assertEquals(1,result.preview.videos);
    }
    @Test public void captureOrderingWithAllPhotosExcludedDoesNotNeedAnyRawPreview() {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        PlaybackFilter.Rule excluded=new PlaybackFilter.Rule(false,Arrays.asList(PlaybackFilter.ORIENTATIONS),Arrays.asList(PlaybackFilter.RATIOS),Arrays.asList(PlaybackFilter.PHOTO_FORMATS),true);
        MediaEntry raw=new MediaEntry("content://missing-raw-provider/none.dng","none.dng","image/x-molduratv-raw",1,10);
        SessionPreparer.Result result=SessionPreparer.analyze(context,Collections.singletonList(raw),3,0,0,0,LivePhotos.BOTH,PlaybackFilter.all().with(true,excluded),16d/9,new PhotoMetadata(context.getContentResolver()),()->false,false);
        assertEquals(1,result.preview.excludedType); assertEquals(0,result.preview.photos); assertTrue(result.slides.isEmpty());
    }
}
