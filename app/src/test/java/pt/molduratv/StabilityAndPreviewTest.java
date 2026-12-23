package pt.molduratv;

import org.junit.Test;
import org.json.*;
import java.util.*;
import static org.junit.Assert.*;

public class StabilityAndPreviewTest {
    @Test public void otherDecoderEventsCannotExtendContinuousBufferingDeadline() {
        BufferingDeadline left=new BufferingDeadline(),right=new BufferingDeadline();
        assertEquals(30000,right.remaining(1000,true,true,30000));
        for(long time=4000;time<30000;time+=3000) { left.remaining(time,true,true,30000); left.remaining(time+1,false,true,30000); assertEquals(31000-time,right.remaining(time,true,true,30000)); }
        assertEquals(0,right.remaining(31000,true,true,30000));
    }
    @Test public void bufferResetsOnNewSourcePauseAndReady() {
        BufferingDeadline deadline=new BufferingDeadline(); deadline.remaining(0,true,true,30000);
        assertEquals(5000,deadline.remaining(25000,true,true,30000)); deadline.reset();
        assertEquals(30000,deadline.remaining(26000,true,true,30000)); assertEquals(-1,deadline.remaining(27000,true,false,30000));
        assertEquals(30000,deadline.remaining(29000,true,true,30000)); assertEquals(-1,deadline.remaining(30000,false,true,30000));
    }
    @Test public void qualityProfilesBoundNativeAndKeep32BitConservative() {
        int auto=ImageBudget.maxEdge(3840,2160,1024L<<20,false,true,0);
        assertEquals(2896,auto); assertTrue(ImageBudget.maxEdge(3840,2160,1024L<<20,false,true,2)>=3840);
        assertTrue(ImageBudget.maxEdge(3840,2160,1024L<<20,false,false,2)<=2048);
        assertTrue(ImageBudget.maxEdge(3840,2160,1024L<<20,true,true,1)<=1536);
        assertTrue(ImageBudget.maxEdge(3840,2160,128L<<20,true,true,2)<3840);
    }
    @Test public void previewCountsEachExclusionAndDoesNotCallUnsupportedCodecSuccess() {
        PlaybackFilter.Rule photos=new PlaybackFilter.Rule(true,Arrays.asList("vertical"),Arrays.asList("3:4"),Arrays.asList("jpeg"),true);
        PlaybackFilter.Rule videos=new PlaybackFilter.Rule(false,Arrays.asList(PlaybackFilter.ORIENTATIONS),Arrays.asList(PlaybackFilter.RATIOS),Arrays.asList(PlaybackFilter.VIDEO_FORMATS),false);
        PlaybackFilter filter=new PlaybackFilter(photos,videos); FilterPreview preview=new FilterPreview(5);
        assertTrue(preview.accept(new MediaEntry("a","a.jpg","image/jpeg",1),filter,.75));
        assertFalse(preview.accept(new MediaEntry("b","b.mp4","video/mp4",1),filter,.75));
        assertFalse(preview.accept(new MediaEntry("c","c.png","image/png",1),filter,.75));
        assertFalse(preview.accept(new MediaEntry("d","d.jpg","image/jpeg",1),filter,16d/9));
        assertFalse(preview.accept(new MediaEntry("e","e.jpg","image/jpeg",1),filter,0));
        assertEquals(1,preview.photos); assertEquals(1,preview.excludedType); assertEquals(1,preview.excludedFormat); assertEquals(2,preview.excludedGeometry); assertEquals(1,preview.unknownGeometry);
    }
    @Test public void warnsOnlyForDeterministicFilterContradictions() {
        PlaybackFilter.Rule rule=new PlaybackFilter.Rule(true,Arrays.asList("horizontal"),Arrays.asList("9:16","9:20"),Arrays.asList("jpeg"),true);
        assertTrue(PlaybackFilter.contradictory(rule));
        rule=new PlaybackFilter.Rule(true,Arrays.asList("horizontal"),Arrays.asList("other"),Arrays.asList("jpeg"),true); assertFalse(PlaybackFilter.contradictory(rule));
        rule=new PlaybackFilter.Rule(true,Arrays.asList("unknown"),Arrays.asList("unknown"),Arrays.asList("jpeg"),true); assertFalse(PlaybackFilter.contradictory(rule));
    }
    @Test public void liveBlocksKeepBothComponentsButDoNotInventAmbiguousGroups() {
        MediaEntry photo=new MediaEntry("file:///album/a.jpg","a.jpg","image/jpeg",1),movie=new MediaEntry("file:///album/a.mov","a.mov","video/quicktime",1),heic=new MediaEntry("file:///album/a.heic","a.heic","image/heic",1);
        List<List<MediaEntry>> groups=LivePhotos.groups(Arrays.asList(movie,photo),LivePhotos.BOTH);
        assertEquals(1,groups.size()); assertEquals(Arrays.asList(photo,movie),groups.get(0));
        assertEquals(3,LivePhotos.groups(Arrays.asList(photo,heic,movie),LivePhotos.BOTH).size());
    }
    @Test public void backupQualityRoundTripMigrationAndRejection() throws Exception {
        for(int quality=0;quality<3;quality++) {
            SettingsBackup.Data data=new SettingsBackup.Data(Collections.emptyList(),60,0,false,false,true,true,0,0,PlaybackFilter.all(),2,quality);
            assertEquals(quality,SettingsBackup.decode(SettingsBackup.encode(data)).qualityMode);
        }
        JSONObject object=new JSONObject(SettingsBackup.encode(new SettingsBackup.Data(Collections.emptyList(),60,0,false,false,true)));
        object.put("schemaVersion",7).getJSONObject("options").remove("photoQuality"); assertEquals(0,SettingsBackup.decode(object.toString()).qualityMode);
        object.put("schemaVersion",8).getJSONObject("options").put("photoQuality",3);
        try { SettingsBackup.decode(object.toString()); fail(); } catch(IllegalArgumentException expected) { }
    }
}
