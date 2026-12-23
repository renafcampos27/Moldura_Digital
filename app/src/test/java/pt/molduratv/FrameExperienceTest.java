package pt.molduratv;

import java.io.File;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.json.JSONObject;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** 0.13.0: clean scans, resume position, overlay text, audio focus and crash summaries. */
public class FrameExperienceTest {
    @Rule public TemporaryFolder temporary=new TemporaryFolder();
    private static final ZoneId LISBON=ZoneId.of("Europe/Lisbon");
    private static long at(int year,int month,int day) { return LocalDateTime.of(year,month,day,12,0).atZone(LISBON).toInstant().toEpochMilli(); }
    private static MediaEntry entry(String name,String mime) { return new MediaEntry("file:///c/"+name,name,mime,1,1); }
    private File file(File folder,String name) throws Exception { assertTrue(folder.isDirectory() || folder.mkdirs()); File f=new File(folder,name); Files.write(f.toPath(),new byte[]{1}); return f; }
    private static List<String> scan(File root) throws Exception {
        List<MediaEntry> found=new ArrayList<>(); LocalFolders.scan(root,new HashSet<>(),found,new ArrayList<>());
        return found.stream().map(e->e.name).sorted().collect(Collectors.toList());
    }

    @Test public void scanIgnoresBinThumbnailsAndSystemCompanions() throws Exception {
        File root=temporary.newFolder("disk");
        file(root,"a.jpg"); file(new File(root,"Verão"),"b.jpg");
        file(root,"._a.jpg"); file(root,".trashed-1700000000-c.jpg"); file(new File(root,".thumbnails"),"1.jpg");
        file(new File(root,"$RECYCLE.BIN"),"d.jpg"); file(new File(root,"@eaDir"),"e.jpg"); file(new File(root,"LOST.DIR"),"f.jpg");
        assertEquals(Arrays.asList("a.jpg","b.jpg"),scan(root));
    }
    @Test public void anExplicitlyChosenHiddenFolderIsStillRead() throws Exception {
        File hidden=new File(temporary.newFolder("disk"),".familia"); file(hidden,"a.jpg");
        assertEquals(Collections.singletonList("a.jpg"),scan(hidden));
    }
    @Test public void scannedReferenceMatchesTheCanonicalFolderReference() throws Exception {
        File photo=file(temporary.newFolder("Férias 2024"),"praia #1.jpg"); List<MediaEntry> found=new ArrayList<>();
        LocalFolders.scan(photo.getParentFile(),new HashSet<>(),found,new ArrayList<>());
        assertEquals(FolderSource.fromFile(photo),found.get(0).uri);
    }
    @Test public void savedEntriesFromADisconnectedFolderAreHeldBack() throws Exception {
        File present=temporary.newFolder("present"),gone=temporary.newFolder("gone");
        MediaEntry kept=new MediaEntry(FolderSource.fromFile(file(present,"a.jpg")),"a.jpg","image/jpeg",1);
        MediaEntry lost=new MediaEntry(FolderSource.fromFile(file(gone,"b.jpg")),"b.jpg","image/jpeg",1);
        MediaEntry remote=new MediaEntry("content://nas/document/1","c.jpg","image/jpeg",1);
        List<String> roots=Arrays.asList(FolderSource.fromFile(present),FolderSource.fromFile(gone),"content://nas/tree/x");
        List<MediaEntry> saved=Arrays.asList(kept,lost,remote);
        assertSame(saved,LocalFolders.reachable(saved,roots));
        Files.delete(gone.toPath().resolve("b.jpg")); Files.delete(gone.toPath());
        assertEquals(Arrays.asList(kept,remote),LocalFolders.reachable(saved,roots));
    }
    @Test public void aNameWithoutExtensionIsNotMistakenForAFormat() {
        assertNull(MediaEntry.supportedMime("mod",null)); assertNull(MediaEntry.supportedMime("ts",null));
        assertEquals("image/png",MediaEntry.supportedMime("jpg","image/png"));
        assertEquals("video/mp2p",MediaEntry.supportedMime("clip.mod",null));
    }
    @Test public void lookingForSimilarPairsReadsEachFileOnce() {
        List<MediaEntry> entries=new ArrayList<>(); for(int i=0;i<40;i++) entries.add(entry(i+".jpg","image/jpeg"));
        Map<String,Integer> reads=new HashMap<>();
        PhotoSlides.arrange(entries,PhotoSlides.PAIRS,16d/9,true,e->{ reads.merge(e.uri,1,Integer::sum); return .5+reads.size()*.01; });
        assertEquals(40,reads.size()); assertTrue(reads.values().stream().allMatch(count->count==1));
    }
    @Test public void resumeFindsTheOriginalOnEitherSideOrStartsOver() {
        MediaEntry a=entry("a.jpg","image/jpeg"),b=entry("b.jpg","image/jpeg"),c=entry("c.jpg","image/jpeg");
        List<PhotoSlides.Slide> slides=Arrays.asList(new PhotoSlides.Slide(a,1),new PhotoSlides.Slide(b,.7,c,.7));
        assertEquals(1,SessionPosition.index(slides,b.uri)); assertEquals(1,SessionPosition.index(slides,c.uri));
        assertEquals(0,SessionPosition.index(slides,"file:///removed.jpg")); assertEquals(0,SessionPosition.index(slides,null));
        assertTrue(SessionPosition.applies(true,3)); assertFalse(SessionPosition.applies(true,2)); assertFalse(SessionPosition.applies(false,0));
    }
    @Test public void overlayNeverAttributesOneDateToBothSides() {
        long now=at(2026,12,23),first=at(2019,5,12),second=at(2020,6,3);
        assertEquals("",OverlayText.build(OverlayText.OFF,now,false,first,0,LISBON));
        assertEquals("12:00",OverlayText.build(OverlayText.CLOCK,now,false,first,0,LISBON));
        assertEquals("12 de maio de 2019",OverlayText.build(OverlayText.DATE,now,false,first,0,LISBON));
        assertEquals("12:00\n12 de maio de 2019  ·  3 de junho de 2020",OverlayText.build(OverlayText.BOTH,now,true,first,second,LISBON));
        assertEquals("12 de maio de 2019",OverlayText.build(OverlayText.DATE,now,true,first,first,LISBON));
        assertEquals("",OverlayText.build(OverlayText.DATE,now,true,first,0,LISBON));
    }
    @Test public void onlyAudibleVideosTakeTheAudioFocus() {
        assertTrue(PlaybackContinuity.needsAudioFocus(entry("a.mp4","video/mp4"),false));
        assertFalse(PlaybackContinuity.needsAudioFocus(entry("a.mp4","video/mp4"),true));
        assertFalse(PlaybackContinuity.needsAudioFocus(entry("a.jpg","image/jpeg"),false));
        assertTrue(PlaybackContinuity.needsAudioFocus(entry("a.jpg","image/jpeg").asMotionVideo(),false));
        assertFalse(PlaybackContinuity.needsAudioFocus(null,false));
    }
    @Test public void crashSummaryOmitsMessagesAndKeepsTheOwnFrame() {
        IllegalStateException cause=new IllegalStateException("/storage/privado/foto.jpg");
        cause.setStackTrace(new StackTraceElement[]{new StackTraceElement("java.util.List","get","List.java",1),new StackTraceElement("pt.molduratv.MainActivity","next","MainActivity.java",42)});
        assertEquals("IllegalStateException em MainActivity.next:42",FailureLog.crash(new RuntimeException("x",cause)));
    }
    @Test public void schemaNineKeepsNewOptionsAndOlderBackupsKeepOldBehaviour() throws Exception {
        SettingsBackup.Data data=new SettingsBackup.Data(Collections.emptyList(),60,0,false,false,true,true,0,0,PlaybackFilter.all(),2,0,true,OverlayText.BOTH);
        SettingsBackup.Data copy=SettingsBackup.decode(SettingsBackup.encode(data));
        assertTrue(copy.resume); assertEquals(OverlayText.BOTH,copy.screenInfo);
        JSONObject old=new JSONObject(SettingsBackup.encode(data)).put("schemaVersion",8);
        old.getJSONObject("options").remove("resumePosition"); old.getJSONObject("options").remove("screenInformation");
        copy=SettingsBackup.decode(old.toString()); assertFalse(copy.resume); assertEquals(OverlayText.OFF,copy.screenInfo);
        JSONObject invalid=new JSONObject(SettingsBackup.encode(data)); invalid.getJSONObject("options").put("screenInformation",4);
        try { SettingsBackup.decode(invalid.toString()); fail(); } catch(IllegalArgumentException expected) { }
    }
}
