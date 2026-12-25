package pt.molduratv;

import android.graphics.*;
import android.os.Handler;
import android.view.Surface;
import androidx.media3.common.*;
import androidx.media3.decoder.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.video.*;
import java.nio.*;

/** Pictures of old cameras (Motion JPEG and MPEG-1) decoded without the box's codecs. Timing and frame drops come from Media3. */
@androidx.media3.common.util.UnstableApi
final class OldVideoRenderer extends DecoderVideoRenderer {
    interface Sink { void frame(Frame frame); void clear(); }
    static final class Frame extends VideoDecoderOutputBuffer {
        Bitmap bitmap;
        Frame(Owner<VideoDecoderOutputBuffer> owner) { super(owner); }
    }
    private volatile Sink sink;
    private volatile PictureDecoder decoder;
    OldVideoRenderer(long joiningMs,Handler handler,VideoRendererEventListener listener) { super(joiningMs,handler,listener,50); }
    void setSink(Sink next) { sink=next; }
    @Override public String getName() { return "OldVideoRenderer"; }
    @Override public int supportsFormat(Format format) {
        return MimeTypes.VIDEO_MJPEG.equals(format.sampleMimeType) || MimeTypes.VIDEO_MPEG.equals(format.sampleMimeType)
            ?RendererCapabilities.create(C.FORMAT_HANDLED,ADAPTIVE_NOT_SEAMLESS,TUNNELING_NOT_SUPPORTED):RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE);
    }
    @Override protected PictureDecoder createDecoder(Format format,CryptoConfig crypto) { decoder=MimeTypes.VIDEO_MJPEG.equals(format.sampleMimeType)?new JpegDecoder():new Mpeg1Decoder(); return decoder; }
    @Override protected void setDecoderOutputMode(int mode) { PictureDecoder open=decoder; if(open!=null) open.mode=mode; }
    /** The surface only tells that the player is on screen; the picture itself goes to the view above it. */
    @Override protected void renderOutputBufferToSurface(VideoDecoderOutputBuffer buffer,Surface surface) {
        Sink target=sink; if(target==null) buffer.release(); else target.frame((Frame)buffer);
    }
    @Override protected void onDisabled() { super.onDisabled(); Sink target=sink; if(target!=null) target.clear(); }

    abstract static class PictureDecoder extends SimpleDecoder<DecoderInputBuffer,Frame,DecoderException> {
        volatile int mode=C.VIDEO_OUTPUT_MODE_SURFACE_YUV;
        PictureDecoder() { super(new DecoderInputBuffer[4],new Frame[4]); setInitialInputBufferSize(256*1024); }
        @Override protected DecoderInputBuffer createInputBuffer() { return new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL); }
        @Override protected Frame createOutputBuffer() { return new Frame(buffer->releaseOutputBuffer((Frame)buffer)); }
        @Override protected DecoderException createUnexpectedDecodeException(Throwable error) { return new DecoderException(getName(),error); }
        @Override protected DecoderException decode(DecoderInputBuffer input,Frame output,boolean reset) {
            ByteBuffer data=input.data; output.init(input.timeUs,mode,null);
            byte[] bytes=new byte[data==null?0:data.remaining()]; if(data!=null) data.get(bytes);
            return picture(bytes,output,reset);
        }
        abstract DecoderException picture(byte[] data,Frame output,boolean reset);
    }
    /** Motion JPEG is a run of photographs: Android's own JPEG decoder is enough. */
    static final class JpegDecoder extends PictureDecoder {
        private int damaged;
        @Override public String getName() { return "Motion JPEG"; }
        @Override DecoderException picture(byte[] data,Frame output,boolean reset) {
            byte[] jpeg=JpegFrames.complete(data,0,data.length); Bitmap picture=jpeg==null?null:read(jpeg,output.bitmap);
            if(picture==null) {
                // One damaged picture is skipped; a long run means the file cannot be played.
                output.shouldBeSkipped=true; return ++damaged>60?new DecoderException("Damaged Motion JPEG"):null;
            }
            damaged=0; output.bitmap=picture; output.width=picture.getWidth(); output.height=picture.getHeight(); return null;
        }
        private static Bitmap read(byte[] jpeg,Bitmap reuse) {
            BitmapFactory.Options options=new BitmapFactory.Options(); options.inMutable=true; options.inSampleSize=1; options.inBitmap=reuse;
            try { return BitmapFactory.decodeByteArray(jpeg,0,jpeg.length,options); }
            catch(IllegalArgumentException differentSize) { options.inBitmap=null; return BitmapFactory.decodeByteArray(jpeg,0,jpeg.length,options); }
        }
    }
    /** Pictures arrive in coding order and leave in display order, each with its own time. */
    static final class Mpeg1Decoder extends PictureDecoder {
        private final Mpeg1Video video=new Mpeg1Video(); private int[] colours=new int[0];
        @Override public String getName() { return "MPEG-1"; }
        @Override DecoderException picture(byte[] data,Frame output,boolean reset) {
            if(reset) video.reset();
            Mpeg1Video.Picture shown=video.decode(data,data.length,output.timeUs);
            if(shown==null) { output.shouldBeSkipped=true; return null; }
            output.timeUs=shown.timeUs; output.shouldBeSkipped=!isAtLeastOutputStartTimeUs(shown.timeUs); if(output.shouldBeSkipped) return null;
            int width=video.width,height=video.height; if(colours.length!=width*height) colours=new int[width*height];
            video.colours(shown,colours);
            if(output.bitmap==null || output.bitmap.getWidth()!=width || output.bitmap.getHeight()!=height) output.bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
            output.bitmap.copyPixelsFromBuffer(IntBuffer.wrap(colours)); output.width=width; output.height=height; return null;
        }
    }
}
