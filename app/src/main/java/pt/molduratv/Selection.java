package pt.molduratv;

import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;
import org.json.*;

/** What stays out of the presentation without leaving the collection: folders switched off and hidden contents. */
public final class Selection {
    static final int MAX_HIDDEN=1000;
    static final Selection NONE=new Selection(Collections.emptyList(),Collections.emptyList());
    /** Saved folders that are switched off, and the originals the viewer chose to hide, oldest first. */
    public final Set<String> paused,hidden;
    Selection(Collection<String> paused,Collection<String> hidden) {
        if(paused.size()>SettingsBackup.MAX_FOLDERS || hidden.size()>MAX_HIDDEN) throw new IllegalArgumentException("Seleção demasiado grande.");
        for(String root:paused) FolderSource.validate(root,true);
        for(String uri:hidden) if(uri.length()>8192 || !uri.startsWith("file:/") && !uri.startsWith("content://")) throw new IllegalArgumentException("Conteúdo inválido.");
        this.paused=Collections.unmodifiableSet(new LinkedHashSet<>(paused)); this.hidden=Collections.unmodifiableSet(new LinkedHashSet<>(hidden));
    }
    private static Set<String> with(Set<String> values,Collection<String> more) { Set<String> result=new LinkedHashSet<>(values); result.addAll(more); return result; }
    private static Set<String> without(Set<String> values,String value) { Set<String> result=new LinkedHashSet<>(values); result.remove(value); return result; }
    Selection hide(Collection<String> uris) { return new Selection(paused,with(hidden,uris)); }
    Selection toggleHidden(String uri) { return new Selection(paused,hidden.contains(uri)?without(hidden,uri):with(hidden,Collections.singleton(uri))); }
    Selection showAll() { return new Selection(paused,Collections.emptyList()); }
    Selection toggleFolder(String root) { return new Selection(paused.contains(root)?without(paused,root):with(paused,Collections.singleton(root)),hidden); }
    Selection moved(String from,String to) { return paused.contains(from)?new Selection(with(without(paused,from),Collections.singleton(to)),hidden):this; }
    /** Forgets the state of folders that left the collection. */
    Selection keeping(List<String> roots) {
        if(roots.containsAll(paused)) return this;
        Set<String> kept=new LinkedHashSet<>(paused); kept.retainAll(roots); return new Selection(kept,hidden);
    }
    /** The entries that take part. With one folder inside another, the most specific one decides. */
    List<MediaEntry> visible(List<MediaEntry> entries,List<String> roots) {
        if(paused.isEmpty() && hidden.isEmpty()) return entries;
        Map<String,Boolean> prefixes=new LinkedHashMap<>();
        if(!paused.isEmpty()) for(String root:roots) prefixes.put(prefix(root),paused.contains(root));
        List<MediaEntry> result=new ArrayList<>();
        for(MediaEntry entry:entries) {
            if(hidden.contains(entry.uri)) continue;
            int length=-1; boolean off=false;
            for(Map.Entry<String,Boolean> prefix:prefixes.entrySet())
                if(prefix.getKey().length()>length && entry.uri.startsWith(prefix.getKey())) { length=prefix.getKey().length(); off=prefix.getValue(); }
            if(!off) result.add(entry);
        }
        return result;
    }
    /** Whether an entry belongs to any of these folders. */
    static Predicate<MediaEntry> within(Collection<String> roots) {
        List<String> prefixes=new ArrayList<>(); for(String root:roots) prefixes.add(prefix(root));
        return entry->{ for(String prefix:prefixes) if(entry.uri.startsWith(prefix)) return true; return false; };
    }
    /** Scanned entries start exactly like this: a canonical local folder or the granted tree. */
    static String prefix(String root) {
        if(!FolderSource.isLocal(root)) return root+"/document/";
        String path=root;
        try { path=FolderSource.fromFile(FolderSource.localFile(root)); } catch(IOException | IllegalArgumentException unavailable) { /* As saved. */ }
        return path.endsWith("/")?path:path+"/";
    }
    JSONObject json() throws JSONException { return new JSONObject().put("foldersOff",new JSONArray(paused)).put("hidden",new JSONArray(hidden)); }
    static Selection read(JSONObject object) throws JSONException { return new Selection(strings(object.getJSONArray("foldersOff")),strings(object.getJSONArray("hidden"))); }
    private static List<String> strings(JSONArray array) throws JSONException {
        List<String> result=new ArrayList<>();
        for(int i=0;i<array.length();i++) { Object value=array.get(i); if(!(value instanceof String)) throw new IllegalArgumentException("Seleção inválida."); result.add((String)value); }
        return result;
    }
}
