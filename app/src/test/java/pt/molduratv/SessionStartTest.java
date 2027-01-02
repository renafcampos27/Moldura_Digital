package pt.molduratv;

import java.util.*;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class SessionStartTest {
    private static MediaEntry photo(int index,long modified) { return new MediaEntry("file:///p/"+index+".jpg",String.format(Locale.ROOT,"p%04d.jpg",index),"image/jpeg",modified,1000+index); }
    private static MediaEntry mixed(int index) {
        return index%7==3?new MediaEntry("file:///p/"+index+".mp4","v"+index+".mp4","video/mp4",index,1000):photo(index,index);
    }
    private static String text(List<PhotoSlides.Slide> slides) {
        StringBuilder result=new StringBuilder();
        for(PhotoSlides.Slide slide:slides) result.append(slide.first.uri).append(slide.paired()?"+"+slide.second.uri:"").append('\n');
        return result.toString();
    }
    @Test public void theFirstSlideReadsOnlyWhatItNeeds() {
        List<MediaEntry> entries=new ArrayList<>(); for(int i=0;i<5000;i++) entries.add(photo(i,i));
        for(int mode=PhotoSlides.PHOTO_AUTOMATIC;mode<=PhotoSlides.PHOTO_ALWAYS_TWO;mode++) for(boolean random:new boolean[]{false,true}) {
            int[] read={0};
            PhotoSlides.Arranger arranger=new PhotoSlides.Arranger(entries.iterator(),mode,PhotoSlides.AUTOMATIC,16d/9,random,entry->{ read[0]++; return 1.5; });
            assertNotNull(arranger.next()); assertTrue("mode "+mode+" read "+read[0],read[0]<=25);
        }
    }
    @Test public void slidesComeOutInTheSameOrderAsTheWholeCollection() {
        List<MediaEntry> entries=new ArrayList<>(); for(int i=0;i<400;i++) entries.add(mixed(i));
        java.util.function.ToDoubleFunction<MediaEntry> ratio=entry->new double[]{.56,.75,1.33,1.78,1,0,.66}[(int)(entry.modified%7+entry.modified/11)%7];
        for(int photos=PhotoSlides.PHOTO_AUTOMATIC;photos<=PhotoSlides.PHOTO_ALWAYS_TWO;photos++) for(int videos=PhotoSlides.AUTOMATIC;videos<=PhotoSlides.PAIRS;videos++) {
            List<PhotoSlides.Slide> whole=PhotoSlides.arrange(entries,photos,videos,16d/9,true,ratio),steps=new ArrayList<>();
            PhotoSlides.Arranger arranger=new PhotoSlides.Arranger(entries.iterator(),photos,videos,16d/9,true,ratio);
            for(PhotoSlides.Slide slide=arranger.next();slide!=null;slide=arranger.next()) steps.add(slide);
            assertEquals(text(whole),text(steps));
            Set<String> seen=new HashSet<>(); for(PhotoSlides.Slide slide:whole) { assertTrue(seen.add(slide.first.uri)); if(slide.paired()) assertTrue(seen.add(slide.second.uri)); }
            assertEquals(entries.size(),seen.size());
        }
    }
    @Test public void everyRoundIsShuffledAgainWithoutLosingOrRepeating() {
        Random random=new Random(7); List<Integer> round=new ArrayList<>(); for(int i=0;i<6;i++) round.add(i);
        Set<List<Integer>> different=new HashSet<>();
        for(int i=0;i<200;i++) {
            List<Integer> next=CollectionOrder.round(round,random);
            assertEquals(new HashSet<>(round),new HashSet<>(next)); assertEquals(6,next.size());
            assertNotEquals("same item twice in a row",round.get(5),next.get(0)); different.add(next); round=next;
        }
        assertTrue(different.size()>100);
        assertEquals(Collections.singletonList(1),CollectionOrder.round(Collections.singletonList(1),random)); assertTrue(CollectionOrder.round(new ArrayList<>(),random).isEmpty());
    }
    @Test public void newestFirstReversesDatesButNotNames() {
        List<MediaEntry> entries=Arrays.asList(photo(1,100),photo(2,300),photo(3,300),photo(4,0));
        List<String> names=new ArrayList<>(); for(MediaEntry entry:CollectionOrder.arrange(entries,CollectionOrder.MODIFIED_NEWEST,new Random(1))) names.add(entry.name);
        assertEquals(Arrays.asList("p0002.jpg","p0003.jpg","p0001.jpg","p0004.jpg"),names);
        assertEquals("p0004.jpg",CollectionOrder.arrange(entries,CollectionOrder.MODIFIED,new Random(1)).get(0).name);
    }
    @Test public void everyOrderIsShownOnceWithItsText() {
        assertEquals(CollectionOrder.SHOWN.length,CollectionOrder.NOTES.length);
        Set<Integer> reached=new TreeSet<>();
        for(int criterion:CollectionOrder.SHOWN) for(boolean newest:new boolean[]{false,true}) {
            int order=CollectionOrder.of(criterion,newest); reached.add(order); assertEquals(criterion,CollectionOrder.criterion(order));
            assertEquals(newest && CollectionOrder.dated(criterion),CollectionOrder.newest(order));
        }
        assertEquals("every saved order can still be chosen",CollectionOrder.LABELS.length,reached.size());
        assertTrue(SessionPosition.applies(true,CollectionOrder.CAPTURED_NEWEST)); assertFalse(SessionPosition.applies(true,CollectionOrder.RANDOM));
    }
    @Test public void backupsKeepTheNewOrdersFromSchemaElevenOnly() throws Exception {
        for(int order:new int[]{CollectionOrder.MODIFIED_NEWEST,CollectionOrder.CAPTURED_NEWEST}) {
            String saved=SettingsBackup.encode(new SettingsBackup.Data(Collections.singletonList("file:///storage/emulated/0/Pictures"),60,order,false,false,true));
            assertEquals(order,SettingsBackup.decode(saved).order);
            String older=new JSONObject(saved).put("schemaVersion",10).toString();
            assertThrows(Exception.class,()->SettingsBackup.decode(older));
        }
        assertThrows(IllegalArgumentException.class,()->new SettingsBackup.Data(Collections.singletonList("file:///storage/emulated/0/Pictures"),60,CollectionOrder.LABELS.length,false,false,true));
    }
}
