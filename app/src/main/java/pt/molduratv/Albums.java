package pt.molduratv;

import java.util.*;

/** The folders inside the collection, to present only one of them without changing what is saved. */
final class Albums {
    private Albums() {}
    static final class Album {
        /** The folder, as NameOrder.folder writes it; name and where are for the viewer, where is empty at the top. */
        final String key,name,where; final int count;
        Album(String key,String name,String where,int count) { this.key=key; this.name=name; this.where=where; this.count=count; }
    }
    /** In the order of the folders. One that only holds another folder is left out: both would show the same. */
    static List<Album> of(List<MediaEntry> entries,List<String> roots) {
        Set<String> bases=new HashSet<>(); for(String root:roots) bases.add(base(root));
        Map<String,Integer> own=new HashMap<>(),all=new HashMap<>(); Folders folders=new Folders();
        for(MediaEntry entry:entries) own.merge(folders.of(entry.uri),1,Integer::sum);
        Map<String,String> tops=new HashMap<>();
        for(Map.Entry<String,Integer> folder:own.entrySet()) {
            String key=folder.getKey(),top=key;
            for(String up=key;up!=null;up=parent(up)) if(bases.contains(up)) top=up;
            for(String up=key;;up=parent(up)) { all.merge(up,folder.getValue(),Integer::sum); tops.putIfAbsent(up,top); if(up.equals(top)) break; }
        }
        Set<String> same=new HashSet<>();
        for(Map.Entry<String,Integer> folder:all.entrySet()) { String up=parent(folder.getKey()); if(up!=null && folder.getValue().equals(all.get(up))) same.add(up); }
        List<String> keys=new ArrayList<>(all.keySet()); keys.removeAll(same); keys.sort(NameOrder.folders());
        List<Album> result=new ArrayList<>();
        for(String key:keys) {
            String shown=NameOrder.shown(key); if(shown==null) continue;
            String top=tops.get(key),above=key.equals(top)?"":last(top)+key.substring(top.length(),key.lastIndexOf('/'));
            result.add(new Album(key,last(key),above.replace("/"," › "),all.get(key)));
        }
        return result;
    }
    /** The entries of this folder and of the ones inside it. */
    static List<MediaEntry> inside(List<MediaEntry> entries,String key) {
        List<MediaEntry> result=new ArrayList<>(); Folders folders=new Folders();
        for(MediaEntry entry:entries) { String folder=folders.of(entry.uri); if(folder.equals(key) || folder.startsWith(key+"/")) result.add(entry); }
        return result;
    }
    private static String last(String folder) { return folder.substring(Math.max(folder.lastIndexOf('/'),folder.lastIndexOf(':'))+1); }
    private static String parent(String folder) { int end=folder.lastIndexOf('/'); return end<=0?null:folder.substring(0,end); }
    private static String base(String root) {
        String prefix=Selection.prefix(root); int tree=root.indexOf("/tree/");
        return NameOrder.folder(FolderSource.isLocal(root)?prefix+"z":prefix+root.substring(tree+6)+"/z");
    }
    /** Every file of a folder shares the address up to its name, which is then read only once. */
    private static final class Folders {
        private final Map<String,String> known=new HashMap<>();
        String of(String uri) {
            int end=Math.max(uri.lastIndexOf('/'),Math.max(uri.lastIndexOf("%2F"),uri.lastIndexOf("%2f")));
            return end<0?NameOrder.folder(uri):known.computeIfAbsent(uri.substring(0,end),start->NameOrder.folder(uri));
        }
    }
}
