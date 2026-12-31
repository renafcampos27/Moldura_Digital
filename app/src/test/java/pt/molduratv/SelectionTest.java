package pt.molduratv;

import java.io.File;
import java.util.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SelectionTest {
    @Rule public TemporaryFolder disk=new TemporaryFolder();
    private static MediaEntry entry(String uri,String mime) { return new MediaEntry(uri,uri.substring(uri.lastIndexOf('/')+1),mime,1,10); }
    private static MediaEntry photo(String uri) { return entry(uri,"image/jpeg"); }
    private MediaEntry file(File folder,String name) throws Exception { File file=new File(folder,name); assertTrue(file.createNewFile()); return photo(file.getCanonicalFile().toURI().toASCIIString()); }
    private static List<String> names(List<MediaEntry> entries) { List<String> result=new ArrayList<>(); for(MediaEntry entry:entries) result.add(entry.name); return result; }

    @Test public void aFolderSwitchedOffStaysOutAndTheMostSpecificOneDecides() throws Exception {
        File all=disk.newFolder("Fotos ç"),school=new File(all,"Escola"),similar=disk.newFolder("Fotos ç 2"); assertTrue(school.mkdir());
        List<MediaEntry> entries=Arrays.asList(file(all,"a.jpg"),file(school,"b.jpg"),file(similar,"c.jpg"));
        String a=FolderSource.fromFile(all),b=FolderSource.fromFile(school),c=FolderSource.fromFile(similar); List<String> roots=Arrays.asList(a,b,c);
        assertSame(entries,Selection.NONE.visible(entries,roots));
        assertEquals(Arrays.asList("b.jpg","c.jpg"),names(Selection.NONE.toggleFolder(a).visible(entries,roots)));
        assertEquals(Arrays.asList("a.jpg","c.jpg"),names(Selection.NONE.toggleFolder(b).visible(entries,roots)));
        assertEquals(Arrays.asList("a.jpg","b.jpg"),names(Selection.NONE.toggleFolder(c).visible(entries,roots)));
        assertEquals(3,Selection.NONE.toggleFolder(a).toggleFolder(a).visible(entries,roots).size());
    }
    @Test public void networkFoldersAreMatchedByTheirTree() {
        String one="content://net/tree/a",two="content://net/tree/ab";
        List<MediaEntry> entries=Arrays.asList(photo(one+"/document/a%2F1.jpg"),photo(two+"/document/ab%2F2.jpg"));
        assertEquals(Collections.singletonList("ab%2F2.jpg"),names(Selection.NONE.toggleFolder(one).visible(entries,Arrays.asList(one,two))));
    }
    @Test public void hiddenContentsComeBackAndTheLimitHolds() {
        List<MediaEntry> entries=Arrays.asList(photo("file:/p/1.jpg"),photo("file:/p/2.jpg")); Selection some=Selection.NONE.hide(Collections.singletonList("file:/p/1.jpg"));
        assertEquals(Collections.singletonList("2.jpg"),names(some.visible(entries,Collections.emptyList())));
        assertEquals(2,some.toggleHidden("file:/p/1.jpg").visible(entries,Collections.emptyList()).size()); assertEquals(2,some.showAll().visible(entries,Collections.emptyList()).size());
        List<String> many=new ArrayList<>(); for(int i=0;i<=Selection.MAX_HIDDEN;i++) many.add("file:/p/"+i+".jpg");
        assertThrows(IllegalArgumentException.class,()->Selection.NONE.hide(many)); assertThrows(IllegalArgumentException.class,()->Selection.NONE.hide(Collections.singletonList("http://x/1.jpg")));
    }
    @Test public void aLivePhotoIsHiddenWithItsVideo() {
        List<MediaEntry> entries=Arrays.asList(photo("file:/p/IMG_1.jpg"),entry("file:/p/IMG_1.mov","video/quicktime"),photo("file:/p/IMG_2.jpg"));
        assertEquals(new HashSet<>(Arrays.asList("file:/p/IMG_1.jpg","file:/p/IMG_1.mov")),new HashSet<>(LivePhotos.together(entries,"file:/p/IMG_1.jpg",LivePhotos.BOTH)));
        assertEquals(2,LivePhotos.together(entries,"file:/p/IMG_1.mov",LivePhotos.VIDEO).size());
        assertEquals(Collections.singletonList("file:/p/IMG_1.jpg"),LivePhotos.together(entries,"file:/p/IMG_1.jpg",LivePhotos.SEPARATE)); assertEquals(1,LivePhotos.together(entries,"file:/p/IMG_2.jpg",LivePhotos.BOTH).size());
    }
    /** The quick search used while the viewer waits must agree with the association used by the presentation. */
    @Test public void theCompanionIsTheSameOneThePresentationUses() {
        Random random=new Random(5); String[] types={"jpg","heic","mov","MOV","png","mp4"}; int pairs=0;
        for(int round=0;round<300;round++) {
            List<MediaEntry> entries=new ArrayList<>(); Set<String> used=new HashSet<>();
            for(int i=0;i<12;i++) { String uri="file:/"+(random.nextBoolean()?"p":"q")+"/"+(random.nextBoolean()?"IMG_":"img_")+random.nextInt(3)+"."+types[random.nextInt(types.length)]; if(used.add(uri)) entries.add(entry(uri,MediaEntry.supportedMime(uri,null))); }
            // Video mode drops exactly the associated photographs, and each one is followed by its video when both are shown.
            List<MediaEntry> both=LivePhotos.expand(entries,LivePhotos.BOTH),alone=LivePhotos.expand(entries,LivePhotos.VIDEO); Map<String,String> partner=new HashMap<>();
            for(int i=0;i+1<both.size();i++) if(both.get(i).isPhoto() && !alone.contains(both.get(i))) { partner.put(both.get(i).uri,both.get(i+1).uri); partner.put(both.get(i+1).uri,both.get(i).uri); }
            for(MediaEntry entry:entries) {
                Set<String> expected=new HashSet<>(Collections.singleton(entry.uri));
                if(partner.containsKey(entry.uri)) expected.add(partner.get(entry.uri));
                if(expected.size()>1) pairs++;
                assertEquals(expected,new HashSet<>(LivePhotos.together(entries,entry.uri,LivePhotos.BOTH)));
            }
        }
        assertTrue("pairs found: "+pairs,pairs>50);
    }
    @Test public void removingContentsKeepsThePlaceInTheSession() {
        MediaEntry a=photo("file:/a.jpg"),b=photo("file:/b.jpg"),c=photo("file:/c.jpg"); PhotoSlides.Slide one=new PhotoSlides.Slide(a,1),pair=new PhotoSlides.Slide(b,.7,c,.7);
        SessionRecovery.Result left=SessionRecovery.remove(Arrays.asList(one,pair),1,entry->entry==b,true); assertEquals(1,left.index); assertSame(c,left.slides.get(1).first); assertFalse(left.slides.get(1).paired());
        left=SessionRecovery.remove(Arrays.asList(one,pair),1,entry->entry==a,true); assertEquals(0,left.index); assertSame(pair,left.slides.get(0));
        assertEquals(-1,SessionRecovery.remove(Collections.singletonList(one),0,entry->true,true).index);
    }
    @Test public void backupsKeepTheSelectionFromSchemaTwelveOnly() throws Exception {
        String root="file:/storage/usb/Fotos/"; Selection chosen=Selection.NONE.toggleFolder(root).hide(Collections.singletonList("file:/storage/usb/Fotos/1.jpg"));
        SettingsBackup.Data data=new SettingsBackup.Data(Collections.singletonList(root),60,0,false,false,true,true,PhotoSlides.AUTOMATIC,0,PlaybackFilter.all(),2,0,true,0,0,false,4,chosen);
        JSONObject saved=new JSONObject(SettingsBackup.encode(data)); SettingsBackup.Data back=SettingsBackup.decode(saved.toString());
        assertEquals(4,back.stopHours); assertEquals(chosen.paused,back.selection.paused); assertEquals(chosen.hidden,back.selection.hidden);
        JSONObject old=new JSONObject(saved.toString()).put("schemaVersion",11); old.getJSONObject("options").remove("selection"); old.getJSONObject("options").remove("stopAfterHours");
        assertEquals(0,SettingsBackup.decode(old.toString()).stopHours); assertTrue(SettingsBackup.decode(old.toString()).selection.hidden.isEmpty());
        old.put("schemaVersion",12); assertThrows(Exception.class,()->SettingsBackup.decode(old.toString()));
        JSONObject wrong=new JSONObject(saved.toString()); wrong.getJSONObject("options").put("stopAfterHours",3); assertThrows(IllegalArgumentException.class,()->SettingsBackup.decode(wrong.toString()));
        JSONObject foreign=new JSONObject(saved.toString()); foreign.getJSONObject("options").getJSONObject("selection").put("hidden",new org.json.JSONArray(Collections.singletonList("http://x"))); assertThrows(IllegalArgumentException.class,()->SettingsBackup.decode(foreign.toString()));
    }
    @Test public void aFolderThatLeavesTheCollectionIsForgotten() {
        Selection chosen=Selection.NONE.toggleFolder("file:/a/").toggleFolder("file:/b/");
        assertEquals(Collections.singleton("file:/b/"),chosen.keeping(Collections.singletonList("file:/b/")).paused);
        assertEquals(new HashSet<>(Arrays.asList("file:/b/","file:/c/")),chosen.moved("file:/a/","file:/c/").paused); assertSame(chosen,chosen.moved("file:/x/","file:/y/"));
    }
}
