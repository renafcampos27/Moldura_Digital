package pt.molduratv;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class DreamProgressionTest {
    private MediaEntry video(String name) { return new MediaEntry("file:///storage/local/"+name,name,"video/mp4",1,10); }
    private PhotoSlides.Slide single(String name) { return new PhotoSlides.Slide(video(name),.5); }
    @Test public void refreshQueuesOnlyNewContentAndKeepsPairIdentity() {
        PhotoSlides.Slide active=new PhotoSlides.Slide(video("a"),.5,video("b"),.6),fresh=single("c");
        List<PhotoSlides.Slide> queued=DreamProgression.queue(Collections.singletonList(active),Collections.emptyList(),Arrays.asList(active,fresh));
        assertEquals(Collections.singletonList(fresh),queued);
        assertEquals(queued,DreamProgression.queue(Collections.singletonList(active),queued,Arrays.asList(active,fresh)));
        DreamProgression.Result next=DreamProgression.settle(Collections.singletonList(active),queued,1,false);
        assertSame(active,next.slides.get(0)); assertSame(fresh,next.slides.get(next.index));
    }
    @Test public void failedLastConsumesPendingRatherThanShowingEmpty() {
        PhotoSlides.Slide earlier=single("a"),fresh=single("new");
        // The failed last slide has already been removed. Its old index equals the new size.
        DreamProgression.Result result=DreamProgression.settle(Collections.singletonList(earlier),Collections.singletonList(fresh),1,false);
        assertEquals(1,result.index); assertSame(fresh,result.slides.get(result.index));
        DreamProgression.Result empty=DreamProgression.settle(Collections.emptyList(),Collections.singletonList(fresh),0,false);
        assertEquals(0,empty.index); assertSame(fresh,empty.slides.get(0));
    }
    @Test public void failureAndRemovalAtEndRespectLoopSetting() {
        List<PhotoSlides.Slide> remaining=Collections.singletonList(single("earlier"));
        assertEquals(-1,DreamProgression.settle(remaining,Collections.emptyList(),1,false).index);
        assertEquals(-1,DreamProgression.settle(remaining,Collections.emptyList(),-1,false).index);
        assertEquals(0,DreamProgression.settle(remaining,Collections.emptyList(),1,true).index);
        assertEquals(-1,DreamProgression.settle(Collections.emptyList(),Collections.emptyList(),0,true).index);
    }
    @Test public void removalSentinelTriesPendingBeforeConsideringLoop() {
        PhotoSlides.Slide earlier=single("earlier"),fresh=single("fresh");
        DreamProgression.Result result=DreamProgression.settle(Collections.singletonList(earlier),Collections.singletonList(fresh),-1,true);
        assertEquals(1,result.index); assertSame(fresh,result.slides.get(result.index));
    }
    @Test public void knownSideOfIncomingPairIsNotReplayedAndMotionPartsRemainDistinct() {
        PhotoSlides.Slide known=single("a"),fresh=single("b");
        List<PhotoSlides.Slide> queued=DreamProgression.queue(Collections.singletonList(known),Collections.emptyList(),
            Collections.singletonList(new PhotoSlides.Slide(known.first,.5,fresh.first,.6)));
        assertEquals(1,queued.size()); assertSame(fresh.first,queued.get(0).first); assertFalse(queued.get(0).paired());
        MediaEntry photo=new MediaEntry("file:///motion.jpg","motion.jpg","image/jpeg",1,1000);
        List<PhotoSlides.Slide> incoming=Arrays.asList(new PhotoSlides.Slide(photo,.5),new PhotoSlides.Slide(photo.asMotionVideo(),.5));
        assertEquals(2,DreamProgression.queue(Collections.emptyList(),Collections.emptyList(),incoming).size());
        assertEquals(1,DreamProgression.queue(Collections.singletonList(incoming.get(0)),Collections.emptyList(),incoming).size());
    }
    @Test public void fallbackNeverRestoresAudioToCompletedLeftPreview() {
        PhotoSlides.Slide pair=new PhotoSlides.Slide(video("a"),.5,video("b"),.6);
        List<PhotoSlides.Slide> left=DreamProgression.singles(pair,VideoPairPlayback.Phase.LEFT);
        assertEquals(2,left.size()); assertSame(pair.first,left.get(0).first); assertSame(pair.second,left.get(1).first);
        List<PhotoSlides.Slide> right=DreamProgression.singles(pair,VideoPairPlayback.Phase.RIGHT);
        assertEquals(1,right.size()); assertSame(pair.second,right.get(0).first);
    }
}
