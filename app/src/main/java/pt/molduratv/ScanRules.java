package pt.molduratv;

import java.util.*;

/** Names that never belong to the user's visible collection. An explicitly chosen root is always allowed. */
final class ScanRules {
    private static final Set<String> SYSTEM_FOLDERS=new HashSet<>(Arrays.asList(
        "$recycle.bin","system volume information","lost.dir","lost+found","@eadir","#recycle","#snapshot","__macosx"));
    private ScanRules() {}
    /** Covers .thumbnails, .trashed-* (Android bin), .pending-* and AppleDouble "._*" companions. */
    static boolean hidden(String name) { return name!=null && name.startsWith("."); }
    static boolean skipFolder(String name) {
        return hidden(name) || name!=null && SYSTEM_FOLDERS.contains(name.toLowerCase(Locale.ROOT));
    }
}
