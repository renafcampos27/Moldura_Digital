package pt.molduratv;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

/** Names in the order people expect: "foto 2" before "foto 10", and "Álbum" next to "Album". */
final class NameOrder {
    private NameOrder() {}
    /** Compared as plain text: every number starts with its length, so that longer means larger. */
    static String key(String name) {
        String text=Normalizer.normalize(name,Normalizer.Form.NFD).toLowerCase(Locale.ROOT);
        StringBuilder key=new StringBuilder(text.length()+8);
        for(int i=0;i<text.length();) {
            char c=text.charAt(i);
            if(Character.getType(c)==Character.NON_SPACING_MARK) { i++; continue; }
            if(!digit(c)) { key.append(c); i++; continue; }
            int end=i; while(end<text.length() && digit(text.charAt(end))) end++;
            while(i<end-1 && text.charAt(i)=='0') i++;
            key.append('0').append((char)(end-i)).append(text,i,end); i=end;
        }
        return key.toString();
    }
    private static boolean digit(char c) { return c>='0' && c<='9'; }
    /** The folder that holds a file or a document; the same for every document of a provider that hides its folders. */
    static String folder(String uri) {
        String path=uri;
        try { path=URLDecoder.decode(uri.replace("+","%2B"),StandardCharsets.UTF_8.name()); }
        catch(java.io.UnsupportedEncodingException | IllegalArgumentException malformed) { /* The address itself still groups. */ }
        int end=path.lastIndexOf('/'); return end<0?"":path.substring(0,end);
    }
    /** The folder as the viewer knows it, or null when the address does not tell. */
    static String place(String uri) {
        return shown(folder(uri));
    }
    static String shown(String folder) {
        boolean document=folder.startsWith("content:");
        String path=folder.substring(folder.lastIndexOf(':')+1).replaceFirst("^/+","/");
        return path.isEmpty() || document && folder.lastIndexOf(':')==7?null:path;
    }
    /** Each key is worked out once, however many comparisons a long list needs. */
    static Comparator<String> names() {
        Map<String,String> keys=new HashMap<>();
        return Comparator.<String,String>comparing(name->keys.computeIfAbsent(name,NameOrder::key)).thenComparing(Comparator.naturalOrder());
    }
    /** A folder comes before the ones inside it, and these before the next one beside it. */
    static Comparator<String> folders() {
        Map<String,String> keys=new HashMap<>();
        return Comparator.<String,String>comparing(folder->keys.computeIfAbsent(folder,path->key(path).replace('/','\u0001'))).thenComparing(Comparator.naturalOrder());
    }
}
