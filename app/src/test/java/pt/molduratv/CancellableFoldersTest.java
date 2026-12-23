package pt.molduratv;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class CancellableFoldersTest {
    @Rule public TemporaryFolder temporary=new TemporaryFolder();
    @Test public void backupNavigationKeepsDirectoriesAndJsonInOrder() throws Exception {
        temporary.newFile("ignore.jpg"); temporary.newFile("z.JSON"); temporary.newFile("b.json"); temporary.newFolder("Album");
        List<File> result=CancellableFolders.children(temporary.getRoot(),true,()->false);
        assertEquals(List.of("Album","b.json","z.JSON"),result.stream().map(File::getName).toList());
        assertEquals(1,CancellableFolders.children(temporary.getRoot(),false,()->false).size());
    }
    @Test public void cancelledDirectoryWorkStopsDuringFiltering() throws Exception {
        for(int i=0;i<20;i++) temporary.newFile(i+".json");
        AtomicInteger checks=new AtomicInteger();
        assertThrows(CancellationException.class,()->CancellableFolders.children(temporary.getRoot(),true,()->checks.incrementAndGet()>=5));
        assertEquals(5,checks.get());
    }
}
