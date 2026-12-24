package pt.molduratv;

import java.util.*;
import java.util.stream.Collectors;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** 1.1.0: one or two photographs per screen, independent from vertical videos. */
public class PhotoLayoutTest {
    private static final Map<String,Double> RATIOS=new HashMap<>();
    private static MediaEntry item(String name,double ratio) {
        RATIOS.put(name,ratio); boolean movie=name.startsWith("v");
        return new MediaEntry("file:///"+name,name,movie?"video/mp4":"image/jpeg",1);
    }
    private static final MediaEntry WIDE=item("p169",16d/9),WIDE2=item("p169b",16d/9),FOUR=item("p43",4d/3),FOUR2=item("p43b",4d/3),
        TALL=item("p34",.75),TALL2=item("p916",9d/16),SQUARE=item("p11",1),MOVIE=item("v169",16d/9),UNKNOWN=item("p0",0);
    private static String show(int mode,boolean similar,MediaEntry... entries) {
        return PhotoSlides.arrange(Arrays.asList(entries),mode,PhotoSlides.AUTOMATIC,16d/9,similar,e->RATIOS.get(e.name)).stream()
            .map(s->s.first.name+(s.paired()?"+"+s.second.name:"")).collect(Collectors.joining(" "));
    }
    @Test public void alwaysTwoPairsEveryShapeAndLeavesOnlyAnOddPhotoAlone() {
        assertEquals("p169+p43 p34+p169b p11",show(PhotoSlides.PHOTO_ALWAYS_TWO,false,WIDE,FOUR,TALL,WIDE2,SQUARE));
    }
    @Test public void alwaysTwoLooksPastVideosAndNeverPairsWithThem() {
        assertEquals("p169+p43 v169",show(PhotoSlides.PHOTO_ALWAYS_TWO,false,WIDE,MOVIE,FOUR));
        assertEquals("p169 v169",show(PhotoSlides.PHOTO_ALWAYS_TWO,false,WIDE,MOVIE));
    }
    @Test public void horizontalPhotosStayAloneWhileVerticalOnesShareTheScreen() {
        assertEquals("p34+p916 p169 p43 p11",show(PhotoSlides.PHOTO_VERTICAL_PAIRS,false,TALL,WIDE,TALL2,FOUR,SQUARE));
    }
    @Test public void onlyWidePhotosStayAlone() {
        assertEquals("p43+p43b p169 p34",show(PhotoSlides.PHOTO_EXCEPT_WIDE,false,FOUR,WIDE,FOUR2,TALL));
    }
    @Test public void oneAtATimeNeverPairs() { assertEquals("p34 p916 p43",show(PhotoSlides.PHOTO_ONE,true,TALL,TALL2,FOUR)); }
    @Test public void automaticStillKeepsTheOriginalOrder() { assertEquals("p34 p169 p916",show(PhotoSlides.PHOTO_AUTOMATIC,false,TALL,WIDE,TALL2)); }
    @Test public void unreadablePhotosStayAlone() { assertEquals("p0 p34+p916",show(PhotoSlides.PHOTO_ALWAYS_TWO,false,UNKNOWN,TALL,TALL2)); }
    @Test public void randomOrderPrefersTheClosestShapeAcrossVideos() {
        assertEquals("p169+p169b p34 v169",show(PhotoSlides.PHOTO_ALWAYS_TWO,true,WIDE,TALL,MOVIE,WIDE2));
    }
    @Test public void photoChoiceDoesNotChangeVideoPairs() {
        MediaEntry a=item("va",9d/16),b=item("vb",9d/16);
        assertEquals("va+vb p169",show(PhotoSlides.PHOTO_ONE,false,a,b,WIDE));
    }
    @Test public void twoWidePhotosFitWholeInsideTheirHalves() {
        assertArrayEquals(new int[]{0,270,960,540,960,270,960,540},PhotoSlides.fit(1920,1080,16d/9,16d/9));
    }
    @Test public void backupKeepsTheChoiceAndOlderOnesKeepTheirBehaviour() throws Exception {
        SettingsBackup.Data data=new SettingsBackup.Data(Collections.emptyList(),60,0,false,false,true,true,0,0,PlaybackFilter.all(),2,0,true,0,PhotoSlides.PHOTO_ALWAYS_TWO);
        assertEquals(PhotoSlides.PHOTO_ALWAYS_TWO,SettingsBackup.decode(SettingsBackup.encode(data)).photoLayout);
        int[] expected={PhotoSlides.PHOTO_AUTOMATIC,PhotoSlides.PHOTO_ONE,PhotoSlides.PHOTO_EXCEPT_WIDE};
        for(int layout=0;layout<3;layout++) {
            JSONObject old=new JSONObject(SettingsBackup.encode(data)).put("schemaVersion",9);
            old.getJSONObject("options").put("presentationMode",layout).put("smartPhotos",layout!=1).remove("photosPerScreen");
            assertEquals(expected[layout],SettingsBackup.decode(old.toString()).photoLayout);
        }
        JSONObject invalid=new JSONObject(SettingsBackup.encode(data)); invalid.getJSONObject("options").put("photosPerScreen",5);
        try { SettingsBackup.decode(invalid.toString()); fail(); } catch(IllegalArgumentException expectedError) { }
    }
    @Test public void timeIsReadable() { assertEquals("0:09",PresentationBar.time(9400)); assertEquals("1:02:03",PresentationBar.time(3723000)); }
}
