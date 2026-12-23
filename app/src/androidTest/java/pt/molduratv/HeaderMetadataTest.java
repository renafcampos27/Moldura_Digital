package pt.molduratv;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.time.Instant;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class HeaderMetadataTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private File directory;
    @Before public void setup() throws Exception { directory=Files.createTempDirectory(context.getCacheDir().toPath(),"headers-").toFile(); }
    @After public void cleanup() { File[] files=directory.listFiles(); if(files!=null) for(File file:files) file.delete(); directory.delete(); }
    private MediaEntry entry(File file,String mime) { return new MediaEntry(file.toURI().toString(),file.getName(),mime,file.lastModified(),file.length()); }
    private File asset(String name) throws Exception {
        File target=new File(directory,name);
        try(InputStream input=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name); OutputStream out=new FileOutputStream(target)) { input.transferTo(out); }
        return target;
    }
    @Test public void anamorphicMpegIsEligibleForSixteenNineFilterBeforePlayback() throws Exception {
        MediaEntry entry=entry(asset("anamorphic.mpg"),"video/mp2p");
        double ratio=new PhotoMetadata(context.getContentResolver()).ratio(entry);
        assertEquals(16d/9,ratio,0.001);
        PlaybackFilter.Rule video=new PlaybackFilter.Rule(true,Collections.singleton("horizontal"),Collections.singleton("16:9"),Collections.singleton("mpegps"),false);
        assertTrue(PlaybackFilter.all().with(false,video).accepts(entry,ratio));
    }
    @Test public void motionGeometryComesFromEmbeddedVideoTrack() throws Exception {
        MediaEntry clip=entry(asset("clip.mp4"),"video/mp4");
        MediaEntry motion=entry(asset("motion.jpg"),"image/jpeg").asMotionVideo();
        double expected=VideoGeometry.read(context.getContentResolver(),clip);
        assertTrue(expected>0); assertEquals(expected,VideoGeometry.read(context.getContentResolver(),motion),0.001);
    }
    @Test public void shortAssetSubrangeAllowsRepeatedSniffsAndSeeksWithoutReadingSuffix() throws Exception {
        File source=asset("anamorphic.mpg"); byte[] video=Files.readAllBytes(source.toPath());
        File wrapped=new File(directory,"wrapped.bin");
        try(OutputStream output=new FileOutputStream(wrapped)) { output.write(new byte[173]); output.write(video); output.write(new byte[4096]); }
        try(android.content.res.AssetFileDescriptor descriptor=new android.content.res.AssetFileDescriptor(
                android.os.ParcelFileDescriptor.open(wrapped,android.os.ParcelFileDescriptor.MODE_READ_ONLY),173,video.length)) {
            // A neutral URI/MIME makes the factory sniff several other extractors first.
            for(int attempt=0;attempt<2;attempt++)
                assertEquals(16d/9,VideoGeometry.read(descriptor,android.net.Uri.parse("content://fixture/opaque"),"application/octet-stream",()->false),0.001);
        }
    }
    @Test public void rawCaptureDoesNotDependOnAJpegThumbnail() throws Exception {
        byte[] date="2024:03:20 12:30:45\0".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        ByteBuffer raw=ByteBuffer.allocate(80+date.length).order(ByteOrder.LITTLE_ENDIAN);
        raw.put((byte)'I').put((byte)'I').putShort((short)42).putInt(8).putShort((short)4);
        tag(raw,256,4,1,4000); tag(raw,257,4,1,6000); tag(raw,34665,4,1,62); tag(raw,50706,1,4,0x00000401); raw.putInt(0);
        raw.putShort((short)1); tag(raw,36867,2,date.length,80); raw.putInt(0); raw.put(date);
        File source=new File(directory,"no-thumbnail.dng"); Files.write(source.toPath(),raw.array());
        MediaEntry entry=entry(source,"image/x-molduratv-raw").withPreview("content://missing-preview/none");
        PhotoMetadata metadata=new PhotoMetadata(context.getContentResolver());
        long expected=java.time.LocalDateTime.of(2024,3,20,12,30,45).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertEquals(expected,metadata.readCapture(entry)); assertEquals(expected,metadata.inspect(entry).captured);
        assertEquals(0,metadata.inspect(entry).ratio,0);
    }
    @Test public void timezoneChangeInvalidatesUnzonedCaptureInMemoryAndIndex() throws Exception {
        File photo=asset("photo.jpg"); androidx.exifinterface.media.ExifInterface exif=new androidx.exifinterface.media.ExifInterface(photo);
        exif.setAttribute(androidx.exifinterface.media.ExifInterface.TAG_DATETIME_ORIGINAL,"2024:03:20 12:00:00"); exif.saveAttributes();
        TimeZone previous=TimeZone.getDefault(); CollectionIndex index=CollectionIndex.get(context);
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC")); PhotoMetadata metadata=new PhotoMetadata(context.getContentResolver(),index);
            assertEquals(Instant.parse("2024-03-20T12:00:00Z").toEpochMilli(),metadata.readCapture(entry(photo,"image/jpeg"))); metadata.flush();
            TimeZone.setDefault(TimeZone.getTimeZone("GMT+02:00"));
            assertEquals(Instant.parse("2024-03-20T10:00:00Z").toEpochMilli(),metadata.readCapture(entry(photo,"image/jpeg")));
        } finally { TimeZone.setDefault(previous); }
    }
    private static void tag(ByteBuffer bytes,int tag,int type,int count,int value) { bytes.putShort((short)tag).putShort((short)type).putInt(count).putInt(value); }
}
