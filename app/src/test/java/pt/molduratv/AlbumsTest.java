package pt.molduratv;

import org.junit.Test;
import java.util.*;
import java.util.stream.Collectors;
import static org.junit.Assert.*;

public class AlbumsTest {
    private static MediaEntry at(String uri) { return new MediaEntry(uri,uri.substring(uri.lastIndexOf('/')+1),"image/jpeg",1,1); }
    private static String shown(List<Albums.Album> albums) { return albums.stream().map(a->a.where+"|"+a.name+"="+a.count).collect(Collectors.joining(", ")); }
    private static final String NET="content://rede/tree/r%3AFotos";
    private static MediaEntry net(String path) { return at(NET+"/document/r%3AFotos%2F"+path); }

    @Test public void foldersOfADiskWithTheirSubfolders() throws Exception {
        String root=FolderSource.fromFile(new java.io.File("/fotos")).replaceAll("/+$","");
        List<MediaEntry> all=Arrays.asList(at(root+"/solta.jpg"),at(root+"/2024/Natal/a.jpg"),at(root+"/2024/Natal/b.jpg"),at(root+"/2024/Praia/c.jpg"),at(root+"/2025/Ver%C3%A3o/d.jpg"));
        List<Albums.Album> albums=Albums.of(all,Collections.singletonList(root));
        // 2025 only holds Verão: both would show the same, so only Verão is offered.
        assertEquals("|fotos=5, fotos|2024=3, fotos › 2024|Natal=2, fotos › 2024|Praia=1, fotos › 2025|Verão=1",shown(albums));
        assertEquals(3,Albums.inside(all,albums.get(1).key).size()); assertEquals(1,Albums.inside(all,albums.get(4).key).size()); assertEquals(5,Albums.inside(all,albums.get(0).key).size());
    }
    @Test public void foldersOfANetworkProvider() {
        List<MediaEntry> all=Arrays.asList(net("Natal%2Fa.jpg"),net("Natal%2FNoite%2Fb.jpg"),net("Natal%20antigo%2Fc.jpg"));
        List<Albums.Album> albums=Albums.of(all,Collections.singletonList(NET));
        assertEquals("|Fotos=3, Fotos|Natal=2, Fotos › Natal|Noite=1, Fotos|Natal antigo=1",shown(albums));
        assertEquals("a name that only begins the same is another folder",2,Albums.inside(all,albums.get(1).key).size());
    }
    @Test public void providersThatHideTheirFoldersOfferNone() {
        String root="content://nuvem/tree/abc"; List<MediaEntry> all=Arrays.asList(at(root+"/document/x1"),at(root+"/document/x2"));
        assertTrue(Albums.of(all,Collections.singletonList(root)).isEmpty());
        assertTrue(Albums.of(Collections.emptyList(),Collections.emptyList()).isEmpty());
    }
    @Test public void onlyWhatACompleteAnswerNoLongerHasWasDeleted() {
        List<String> roots=Arrays.asList(NET,"content://outra/tree/o%3AFilmes"); MediaEntry film=at("content://outra/tree/o%3AFilmes/document/o%3AFilmes%2Ff.jpg");
        java.util.function.Predicate<MediaEntry> gone=SessionRecovery.deleted(Collections.singletonList(net("a.jpg")),roots);
        assertFalse(gone.test(net("a.jpg"))); assertTrue(gone.test(net("b.jpg")));
        assertFalse("that folder answered with nothing: it may be asleep",gone.test(film));
    }
    @Test public void aSilentFolderIsAskedAgainLessAndLessOften() {
        SessionHealth health=new SessionHealth(); List<Long> waits=new ArrayList<>(); for(int i=0;i<6;i++) waits.add(health.unanswered(true)/Math.max(1,SessionHealth.FIRST));
        assertEquals(Arrays.asList(1L,2L,4L,8L,16L,0L),waits); assertEquals(-1,health.unanswered(true));
        assertEquals(-1,health.unanswered(false)); assertEquals("it answered: the next time begins again",SessionHealth.FIRST,health.unanswered(true));
    }
}
