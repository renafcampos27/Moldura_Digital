package pt.molduratv;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Grants for unknown document ID schemes are retained conservatively on the same provider. */
final class GrantRetention {
    static boolean needed(String grant, List<String> roots) {
        for (String root : roots) if (mayCover(grant, root)) return true;
        return false;
    }
    static boolean mayCover(String grant, String root) {
        try {
            URI parent = URI.create(grant), child = URI.create(root);
            if (!"content".equals(parent.getScheme()) || !"content".equals(child.getScheme())
                    || parent.getAuthority() == null || !parent.getAuthority().equals(child.getAuthority())) return false;
            if (grant.equals(root)) return true;
            // ExternalStorageProvider IDs have a documented volume:path hierarchy. Other
            // providers may use opaque IDs; guessing their ancestry could revoke needed access.
            if (!"com.android.externalstorage.documents".equals(parent.getAuthority())) return true;
            String a = treeId(parent), b = treeId(child);
            if (a == null || b == null) return true;
            return b.equals(a) || b.startsWith(a.endsWith(":") || a.endsWith("/") ? a : a + "/");
        } catch (IllegalArgumentException | java.io.UnsupportedEncodingException error) { return true; }
    }
    private static String treeId(URI uri) throws java.io.UnsupportedEncodingException {
        String path = uri.getRawPath();
        if (path == null || !path.startsWith("/tree/")) return null;
        int end = path.indexOf('/', 6);
        String id = path.substring(6, end < 0 ? path.length() : end);
        return URLDecoder.decode(id.replace("+", "%2B"), StandardCharsets.UTF_8.name());
    }
}
