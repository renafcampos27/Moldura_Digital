package pt.molduratv;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.util.*;

/** Iterative, read-only tree scan, off the UI thread. */
public final class LibraryScanner {
    public static final class Result {
        public final List<MediaEntry> entries = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
        /** Saved folders that gave no answer at all: most often a disk or a network that is not there yet. */
        public final Set<String> absent = new LinkedHashSet<>();
        /** A provider was still reading when the wait ended. */
        boolean partial;
        /** Everything answered: what is missing was really deleted or moved. */
        boolean complete() { return warnings.isEmpty() && !partial; }
        /** Worth asking again soon. Disks announce themselves when they return; a network does not. */
        boolean unanswered() { if (partial) return true; for (String root : absent) if (!FolderSource.isLocal(root)) return true; return false; }
    }
    public static Result scan(ContentResolver resolver, List<String> roots) {
        Result result = new Result();
        Set<String> visited = new HashSet<>();
        Set<String> localVisited = new HashSet<>();
        long patience = System.nanoTime() + PATIENCE;
        for (String root : roots) {
            if (FolderSource.isLocal(root)) {
                try { LocalFolders.scan(FolderSource.localFile(root), localVisited, result.entries, result.warnings); }
                catch (java.io.IOException | RuntimeException error) { result.absent.add(root); result.warnings.add("«" + FolderSource.name(root) + "» não está disponível. Verifica o disco e as permissões de ficheiros."); }
                continue;
            }
            try { FolderSource.validate(root, false); }
            catch (IllegalArgumentException error) { result.warnings.add("Foi ignorada uma referência de pasta inválida."); continue; }
            Uri tree = Uri.parse(root);
            ArrayDeque<String> pending = new ArrayDeque<>();
            String top = DocumentsContract.getTreeDocumentId(tree); pending.add(top);
            while (!pending.isEmpty() && !Thread.currentThread().isInterrupted()) {
                String id = pending.removeFirst();
                if (!visited.add(tree.getAuthority() + ":" + id)) continue;
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
                try (Cursor cursor = answer(resolver, children, patience)) {
                    if (cursor == null) { silent(result, root, id.equals(top)); continue; }
                    if (loading(cursor) && !result.partial) { result.partial = true; result.warnings.add("«" + FolderSource.name(root) + "» ainda está a responder."); }
                    while (cursor.moveToNext()) {
                        if (Thread.currentThread().isInterrupted()) return result;
                        String child = cursor.getString(0), name = cursor.getString(1), mime = cursor.getString(2);
                        if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) { if (!ScanRules.skipFolder(name)) pending.add(child); }
                        else if (!ScanRules.hidden(name)) {
                            String supported = MediaEntry.supportedMime(name == null ? "" : name, mime);
                            if (supported != null) result.entries.add(new MediaEntry(
                                DocumentsContract.buildDocumentUriUsingTree(tree, child).toString(),
                                name == null ? "Sem nome" : name, supported, cursor.getLong(3), cursor.isNull(4) ? -1 : cursor.getLong(4)));
                        }
                    }
                } catch (RuntimeException error) {
                    silent(result, root, id.equals(top));
                }
            }
        }
        return result;
    }
    private static void silent(Result result, String root, boolean whole) {
        if (whole) result.absent.add(root);
        result.warnings.add((whole ? "«" : "Uma pasta dentro de «") + FolderSource.name(root) + "» não respondeu. Verifica a ligação ou volta a adicioná-la.");
    }
    /** For the whole scan, however many folders are slow. */
    private static final long PATIENCE = 15_000_000_000L;
    private static boolean loading(Cursor cursor) { return cursor.getExtras() != null && cursor.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING); }
    /** A network provider may first answer with nothing and say that it is still reading: that is not an empty folder. */
    private static Cursor answer(ContentResolver resolver, Uri children, long patience) {
        String[] columns = {"document_id", "_display_name", "mime_type", "last_modified", "_size"};
        while (true) {
            Cursor cursor = resolver.query(children, columns, null, null, null);
            if (cursor == null || !loading(cursor) || System.nanoTime() > patience) return cursor;
            try { Thread.sleep(400); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return cursor; }
            cursor.close();
        }
    }
}
