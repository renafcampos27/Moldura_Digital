package pt.molduratv;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/** Local filesystem operations kept outside Android UI for testing and background use. */
public final class LocalFolders {
    private LocalFolders() {}
    public static List<File> children(File directory, boolean jsonFiles) throws IOException {
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Não foi possível ler esta pasta. Verifica as permissões e a ligação do disco.");
        List<File> result = new ArrayList<>();
        for (File file : files) {
            if (Files.isSymbolicLink(file.toPath())) continue;
            if (file.isDirectory() || (jsonFiles && file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".json"))) result.add(file);
        }
        result.sort(Comparator.comparing((File f) -> !f.isDirectory()).thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }
    public static void scan(File root, Set<String> visited, List<MediaEntry> entries, List<String> warnings) throws IOException {
        Path canonical = root.getCanonicalFile().toPath();
        if (!Files.isDirectory(canonical)) throw new IOException("A pasta deixou de estar disponível: " + root.getPath());
        Files.walkFileTree(canonical, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
                if (Thread.currentThread().isInterrupted()) return FileVisitResult.TERMINATE;
                if (!directory.equals(canonical) && ScanRules.skipFolder(String.valueOf(directory.getFileName()))) return FileVisitResult.SKIP_SUBTREE;
                try { return visited.add(directory.toRealPath().toString()) ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE; }
                catch (IOException unreadable) { warn(directory); return FileVisitResult.SKIP_SUBTREE; }
            }
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                if (Thread.currentThread().isInterrupted()) return FileVisitResult.TERMINATE;
                if (attributes.isRegularFile() && !ScanRules.hidden(file.getFileName().toString())) {
                    String mime = MediaEntry.supportedMime(file.getFileName().toString(), null);
                    // The walk starts at a canonical root and never follows links: no per-file canonicalisation.
                    if (mime != null) entries.add(new MediaEntry(file.toFile().toURI().toASCIIString(), file.getFileName().toString(), mime, attributes.lastModifiedTime().toMillis(), attributes.size()));
                }
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path file, IOException error) {
                warn(file);
                return Thread.currentThread().isInterrupted() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
            }
            /** A read error halfway through one folder must not discard the rest of the disk. */
            @Override public FileVisitResult postVisitDirectory(Path directory, IOException error) {
                if (error != null) warn(directory);
                return Thread.currentThread().isInterrupted() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
            }
            private void warn(Path path) { if (warnings.size() < 20) warnings.add("Não foi possível ler: " + path.getFileName()); }
        });
    }
    /** Drops saved entries from local folders that are not connected right now. */
    public static List<MediaEntry> reachable(List<MediaEntry> saved, List<String> roots) {
        List<String> missing = new ArrayList<>();
        for (String root : roots) if (FolderSource.isLocal(root)) try {
            File folder = FolderSource.localFile(root);
            if (!folder.isDirectory() || !folder.canRead()) missing.add(FolderSource.display(folder.toURI().toASCIIString()));
        } catch (IOException | IllegalArgumentException invalid) { /* The scan reports invalid references. */ }
        if (missing.isEmpty()) return saved;
        List<MediaEntry> result = new ArrayList<>();
        for (MediaEntry entry : saved) {
            boolean lost = false;
            for (String path : missing) if (SessionRecovery.inside(entry.uri, path)) { lost = true; break; }
            if (!lost) result.add(entry);
        }
        return result;
    }
}
