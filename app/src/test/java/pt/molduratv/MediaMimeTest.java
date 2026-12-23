package pt.molduratv;
import org.junit.Test;
import static org.junit.Assert.*;

public class MediaMimeTest {
    @Test public void declaredKnownImagesWorkWithoutFilenameExtensions() {
        for(String mime:new String[]{"image/jpeg","image/heic","image/heif","image/png","image/webp","image/bmp","image/avif"})
            assertEquals(mime,MediaEntry.supportedMime("opaque-document-123",mime));
        assertEquals("image/jpeg",MediaEntry.supportedMime("123"," IMAGE/JPG; charset=binary "));
        assertEquals("image/bmp",MediaEntry.supportedMime("123","image/x-ms-bmp"));
    }
    @Test public void mimeFallbackDoesNotPromiseUnsupportedImageDecoders() {
        assertNull(MediaEntry.supportedMime("123","image/tiff")); assertNull(MediaEntry.supportedMime("123","image/gif"));
        assertNull(MediaEntry.supportedMime("123",null)); assertNull(MediaEntry.supportedMime("123","application/octet-stream"));
        assertEquals("image/jpeg",MediaEntry.supportedMime("actual.jpg","video/mp4"));
        assertEquals("video/mp4",MediaEntry.supportedMime("123"," VIDEO/MP4 "));
    }
}
