package pt.molduratv;

import java.util.*;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class NameOrderTest {
    private static MediaEntry entry(String uri) { return new MediaEntry(uri,uri.substring(uri.lastIndexOf('/')+1),"image/jpeg",1,10); }
    private static List<String> sorted(Comparator<String> order,String... names) { List<String> list=new ArrayList<>(Arrays.asList(names)); Collections.shuffle(list,new Random(7)); list.sort(order); return list; }
    @Test public void numbersAndAccentsFollowTheOrderPeopleExpect() {
        String[] expected={"Album 1.jpg","Álbum 2.jpg","album 10.jpg","foto 1.jpg","foto 2.jpg","foto 10.jpg","foto 11.jpg","IMG_0009.jpg","IMG_0010.jpg","IMG_20270101_235959.jpg","Zoo.jpg"};
        assertEquals(Arrays.asList(expected),sorted(NameOrder.names(),expected));
        String[] long_={"a99999999999999999998.jpg","a99999999999999999999.jpg","a100000000000000000000.jpg"}; assertEquals(Arrays.asList(long_),sorted(NameOrder.names(),long_));
        assertNotEquals("the same number written in two ways is still two files",0,NameOrder.names().compare("a1.jpg","a01.jpg"));
    }
    @Test public void theOrderIsConsistentForAnyNames() {
        Random random=new Random(3); String alphabet="aAáÁ0019 _-.z"; List<String> names=new ArrayList<>();
        for(int i=0;i<120;i++) { StringBuilder name=new StringBuilder(); for(int n=random.nextInt(7);n>=0;n--) name.append(alphabet.charAt(random.nextInt(alphabet.length()))); names.add(name.toString()); }
        Comparator<String> order=NameOrder.names();
        for(String a:names) for(String b:names) {
            assertEquals(Integer.signum(order.compare(a,b)),-Integer.signum(order.compare(b,a))); assertEquals(a.equals(b),order.compare(a,b)==0);
            for(String c:names) if(order.compare(a,b)<0 && order.compare(b,c)<0) assertTrue(order.compare(a,c)<0);
        }
    }
    @Test public void foldersStayTogether() {
        List<MediaEntry> entries=new ArrayList<>();
        for(int i=1;i<=12;i++) for(String folder:new String[]{"file:///p/Ferias%2010","file:///p/Ferias%202","file:///p/Ferias%202/Praia","content://nas/tree/r%3AF/document/r%3AF%2FNatal"})
            entries.add(entry(folder+(folder.startsWith("content")?"%2F":"/")+"IMG_"+i+".jpg"));
        Collections.shuffle(entries,new Random(5)); List<String> seen=new ArrayList<>(); MediaEntry last=null;
        for(MediaEntry entry:CollectionOrder.arrange(entries,CollectionOrder.FOLDER,new Random(1))) {
            String folder=NameOrder.folder(entry.uri);
            if(seen.isEmpty() || !seen.get(seen.size()-1).equals(folder)) { assertFalse("back to "+folder,seen.contains(folder)); seen.add(folder); }
            else assertTrue(NameOrder.names().compare(last.name,entry.name)<0);
            last=entry;
        }
        assertEquals(Arrays.asList("content://nas/tree/r:F/document/r:F/Natal","file:///p/Ferias 2","file:///p/Ferias 2/Praia","file:///p/Ferias 10"),seen);
        assertEquals("/storage/USB/Férias 2",NameOrder.place("file:///storage/USB/F%C3%A9rias%202/a.jpg")); assertEquals("/storage/USB",NameOrder.place("file:/storage/USB/a.jpg"));
        assertEquals("F/Natal",NameOrder.place("content://nas/tree/r%3AF/document/r%3AF%2FNatal%2Fa.jpg")); assertNull(NameOrder.place("content://cloud/tree/91/document/92"));
        assertEquals("a broken address is kept as it is","file:///p/100%",NameOrder.folder("file:///p/100%/a.jpg"));
    }
    @Test public void theFolderOrderNeedsSchemaThirteen() throws Exception {
        String saved=SettingsBackup.encode(new SettingsBackup.Data(Collections.singletonList("file:///storage/emulated/0/Pictures"),60,CollectionOrder.FOLDER,false,false,true));
        assertEquals(CollectionOrder.FOLDER,SettingsBackup.decode(saved).order);
        String older=new JSONObject(saved).put("schemaVersion",12).toString(); assertThrows(Exception.class,()->SettingsBackup.decode(older));
    }
}
