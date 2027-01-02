package pt.molduratv;

import android.content.ContentResolver;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.media.MediaMetadataRetriever;
import android.os.ParcelFileDescriptor;
import androidx.exifinterface.media.ExifInterface;
import java.util.*;

/** Reads photo/video dimensions on the library worker without extracting full frames. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class PhotoMetadata {
    private final ContentResolver resolver;
    static final class Info {
        final double ratio; final boolean motion;
        final long captured;
        final String zone=java.time.ZoneId.systemDefault().getId();
        Info(double ratio, boolean motion) { this(ratio,motion,0); }
        Info(double ratio, boolean motion,long captured) { this.ratio = ratio; this.motion = motion; this.captured=captured; }
    }
    private final Map<String, Info> cache = recent(4096);
    private final Map<MediaEntry,Info> dirty = new HashMap<>();
    private final Map<String,Long> captureCache = recent(8192);
    private static <V> Map<String,V> recent(int limit) {
        return new LinkedHashMap<String,V>(256,.75f,true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String,V> eldest) { return size()>limit; }
        };
    }
    private final CollectionIndex index;
    private java.util.function.BooleanSupplier cancelled=()->false;
    private volatile boolean scanned;
    /** The entries come from a look at the folders in this session: their date and size need not be asked again, file by file. */
    void scanned(boolean now) { scanned=now; }
    void cancelWhen(java.util.function.BooleanSupplier check) { cancelled=check; }
    PhotoMetadata(ContentResolver resolver) { this(resolver,null); }
    PhotoMetadata(ContentResolver resolver, CollectionIndex index) { this.resolver = resolver; this.index = index; }
    double ratio(MediaEntry entry) {
        return inspect(entry).ratio;
    }
    Info inspect(MediaEntry entry) {
        if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) return new Info(0,false);
        // Embedded video dimensions can differ from the still image. Do not reuse its cached ratio.
        if (entry.motionVideo) return readVideoInfo(entry);
        entry = currentVersion(entry);
        String key = cacheKey(entry);
        boolean versioned = entry.modified > 0 && entry.size > 0;
        Info found = versioned ? cache.get(key) : null;
        if (found != null) return found;
        found = index == null ? null : index.metadata(entry);
        if (found == null || !(found.ratio>0)) {
            found = entry.mime.startsWith("image/") ? read(entry) : readVideoInfo(entry);
            if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) return new Info(0,false);
            if (versioned && (found.ratio > 0 || found.captured>0)) markDirty(entry,found);
        }
        if (dirty.size()>=256) flush();
        if (versioned && (found.ratio > 0 || found.captured>0)) cache.put(key,found);
        return found;
    }
    private MediaEntry currentVersion(MediaEntry entry) {
        // A network folder answers slowly; a local file, at once.
        if(scanned && entry.modified>0 && entry.size>0 && !entry.uri.startsWith("file:")) return entry;
        long modified=0, bytes=-1;
        try {
            Uri uri=Uri.parse(entry.uri);
            if ("file".equals(uri.getScheme())) {
                java.io.File file=new java.io.File(uri.getPath()); modified=file.lastModified(); bytes=file.length();
            } else try (android.database.Cursor cursor=resolver.query(uri,new String[]{"last_modified","_size"},null,null,null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int m=cursor.getColumnIndex("last_modified"), s=cursor.getColumnIndex("_size");
                    if (m>=0 && !cursor.isNull(m)) modified=cursor.getLong(m);
                    if (s>=0 && !cursor.isNull(s)) bytes=cursor.getLong(s);
                }
            }
        } catch (RuntimeException ignored) { }
        return entry.withVersion(modified,bytes);
    }
    private static String cacheKey(MediaEntry entry) {
        return entry.uri+"\n"+entry.modified+"\n"+entry.size+"\n"+java.time.ZoneId.systemDefault().getId();
    }
    /** Capture ordering must not require generating a RAW JPEG preview. */
    long readCapture(MediaEntry original) {
        if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) return 0;
        MediaEntry entry=currentVersion(original); String key=cacheKey(entry);
        boolean versioned=entry.modified>0 && entry.size>0;
        if(versioned) {
            Long cached=captureCache.get(key); if(cached!=null) return cached;
            Info info=cache.get(key); if(info==null && index!=null) info=index.metadata(entry);
            if(info!=null) return info.captured;
        }
        long captured=0; boolean read=false;
        try(ParcelFileDescriptor file=resolver.openFileDescriptor(Uri.parse(entry.uri),"r")) {
            if(file!=null) {
                if(entry.mime.startsWith("image/")) captured=exifCapture(new ExifInterface(file.getFileDescriptor()));
                else try(MediaMetadataRetriever retriever=new MediaMetadataRetriever()) {
                    retriever.setDataSource(file.getFileDescriptor()); captured=CaptureDates.video(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE));
                }
                read=true;
            }
        } catch(java.io.IOException | RuntimeException ignored) { }
        if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) return 0;
        if(versioned) {
            captureCache.put(key,captured);
            // A file without a date is remembered too, or every start would open it again.
            if(read) { markDirty(entry,new Info(0,false,captured)); if(dirty.size()>=256) flush(); }
        }
        return captured;
    }
    private void markDirty(MediaEntry entry,Info info) {
        // A capture-only result must not later overwrite a complete header for the same source.
        dirty.entrySet().removeIf(value->value.getKey().uri.equals(entry.uri)); dirty.put(entry,info);
    }
    private static long exifCapture(ExifInterface exif) {
        long value=CaptureDates.exif(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL),exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL));
        return value!=0?value:CaptureDates.exif(exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED),exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED),exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_DIGITIZED));
    }
    void invalidate() { cache.clear(); dirty.clear(); captureCache.clear(); }
    void flush() {
        if (index != null && !dirty.isEmpty()) index.saveMetadata(dirty);
        dirty.clear();
    }
    private Info readVideoInfo(MediaEntry entry) {
        double geometry=VideoGeometry.read(resolver,entry,cancelled);
        if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) return new Info(geometry,false);
        try (ParcelFileDescriptor file = resolver.openFileDescriptor(Uri.parse(entry.uri), "r");
             MediaMetadataRetriever metadata = new MediaMetadataRetriever()) {
            if (file == null) return new Info(0,false);
            metadata.setDataSource(file.getFileDescriptor());
            int width = dimension(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int height = dimension(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String angle = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            int rotation = dimension(angle);
            long captured=entry.motionVideo?readCapture(entry):CaptureDates.video(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE));
            return new Info(geometry>0?geometry:VideoGeometry.ratio(width,height,1,rotation),false,captured);
        } catch (java.io.IOException | RuntimeException ignored) { return new Info(geometry,false,entry.motionVideo?readCapture(entry):0); }
    }
    private Info read(MediaEntry entry) {
        long captured=0; boolean dated=false;
        try (ParcelFileDescriptor file = resolver.openFileDescriptor(Uri.parse(entry.playbackUri()), "r")) {
            if (file == null) return new Info(0,false,readCapture(entry));
            BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(), null, bounds);
            int width = bounds.outWidth, height = bounds.outHeight, rotation = 0; boolean motion = false;
            // A fresh descriptor avoids relying on a provider's seek position after the bounds read.
            try (ParcelFileDescriptor exifFile = resolver.openFileDescriptor(Uri.parse(entry.uri), "r")) {
                if (exifFile != null) {
                    ExifInterface exif = new ExifInterface(exifFile.getFileDescriptor());
                    if(!entry.isRaw()) {
                        int exifWidth = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0), exifHeight = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0);
                        if (exifWidth > 0 && exifHeight > 0) { width = exifWidth; height = exifHeight; }
                        rotation = exif.getRotationDegrees();
                    }
                    captured=exifCapture(exif); dated=true;
                    long bytes = entry.size > 0 ? entry.size : exifFile.getStatSize();
                    motion = MotionPhotos.hasEmbeddedVideo(exif.getAttribute(ExifInterface.TAG_XMP),bytes);
                }
            } catch (java.io.IOException | RuntimeException ignored) { /* Bounds still usable. */ }
            if (!dated) captured=readCapture(entry); // Only when the shared header read failed.
            if (width <= 0 || height <= 0) return new Info(0,motion,captured);
            return new Info(rotation == 90 || rotation == 270 ? (double) height / width : (double) width / height,motion,captured);
        } catch (java.io.IOException | RuntimeException ignored) { return new Info(0,false,dated?captured:readCapture(entry)); }
    }
    private static int dimension(String value) { try { return value==null?0:Integer.parseInt(value); } catch(NumberFormatException invalid) { return 0; } }
}
