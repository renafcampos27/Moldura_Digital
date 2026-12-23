package pt.molduratv;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Interruptible filtering/sorting; a platform listFiles call itself may not interrupt. */
final class CancellableFolders {
    static List<File> children(File directory, boolean jsonFiles, BooleanSupplier cancelled) throws IOException {
        check(cancelled);
        File[] files=directory.listFiles();
        check(cancelled);
        if(files==null) throw new IOException("Pasta indisponível.");
        List<File> result=new ArrayList<>();
        for(File file:files) {
            check(cancelled);
            if(Files.isSymbolicLink(file.toPath())) continue;
            if(file.isDirectory() || jsonFiles && file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".json")) result.add(file);
        }
        Comparator<File> order=Comparator.comparing((File f)->!f.isDirectory()).thenComparing(File::getName,String.CASE_INSENSITIVE_ORDER);
        result.sort((a,b)-> { check(cancelled); return order.compare(a,b); });
        check(cancelled); return result;
    }
    private static void check(BooleanSupplier cancelled) { if(cancelled.getAsBoolean()) throw new CancellationException(); }
}
