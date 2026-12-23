package pt.molduratv;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PlaybackContinuityTest {
    private MediaEntry entry(String name,String mime) { return new MediaEntry("file:///"+name,name,mime,0); }
    @Test public void individualMixedPlaylistsAdvanceWithoutAnApplicationPause() {
        assertFalse(PlaybackContinuity.needsBoundaryPause(Arrays.asList(
            new PhotoSlides.Slide(entry("a.mp4","video/mp4"),.5625),
            new PhotoSlides.Slide(entry("b.jpg","image/jpeg"),1.777))));
    }
    @Test public void anyPairRetainsTheBoundaryUntilBothAudibleTurnsComplete() {
        MediaEntry a=entry("a.mp4","video/mp4"),b=entry("b.mp4","video/mp4");
        assertTrue(PlaybackContinuity.needsBoundaryPause(Arrays.asList(new PhotoSlides.Slide(a,.5625),new PhotoSlides.Slide(a,.5625,b,.5625))));
    }
}
