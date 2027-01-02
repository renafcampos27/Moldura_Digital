package pt.molduratv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import androidx.exifinterface.media.ExifInterface;
import androidx.media3.common.Format;
import androidx.media3.datasource.BitmapUtil;
import androidx.media3.decoder.*;
import androidx.media3.exoplayer.image.*;
import java.io.*;
import java.nio.ByteBuffer;

/**
 * Media3's photograph decoder takes one limit for every picture. This one looks at each picture first, because files
 * are only reduced by halves: one limit that is a little short shows a photograph at half of what the memory allows.
 */
@androidx.media3.common.util.UnstableApi
final class PhotoDecoder extends SimpleDecoder<DecoderInputBuffer,ImageOutputBuffer,ImageDecoderException> implements ImageDecoder {
    static final class Factory implements ImageDecoder.Factory {
        private final ImageDecoder.Factory standard; private final int width,height,quality; private final boolean cover; private final long budget;
        /** cover: the picture fills the screen, and what does not fit is cut. */
        Factory(Context context,boolean paired,boolean cover,int quality,long heap,boolean process64Bit) {
            standard=new BitmapFactoryImageDecoder.Factory(context); this.cover=cover; this.quality=quality;
            android.util.DisplayMetrics screen=context.getResources().getDisplayMetrics(); width=screen.widthPixels; height=screen.heightPixels;
            budget=ImageBudget.bytes(heap,paired,process64Bit,quality);
        }
        @Override public int supportsFormat(Format format) { return standard.supportsFormat(format); }
        @Override public ImageDecoder createImageDecoder() { return new PhotoDecoder(this); }
    }
    private final Factory limits;
    private PhotoDecoder(Factory limits) { super(new DecoderInputBuffer[1],new ImageOutputBuffer[1]); this.limits=limits; }
    @Override public String getName() { return "PhotoDecoder"; }
    @Override protected DecoderInputBuffer createInputBuffer() { return new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL); }
    @Override protected ImageOutputBuffer createOutputBuffer() { return new ImageOutputBuffer() { @Override public void release() { releaseOutputBuffer(this); } }; }
    @Override protected ImageDecoderException createUnexpectedDecodeException(Throwable error) { return new ImageDecoderException("Unexpected decode error",error); }
    @Override protected ImageDecoderException decode(DecoderInputBuffer input,ImageOutputBuffer output,boolean reset) {
        try {
            ByteBuffer data=java.util.Objects.requireNonNull(input.data); byte[] bytes=data.array(); int length=data.remaining();
            output.bitmap=BitmapUtil.decode(bytes,length,null,largest(bytes,length)); return null;
        } catch(IOException | RuntimeException error) { return new ImageDecoderException("Could not decode image data.",error); }
    }
    /** The limit that makes BitmapUtil reduce this picture exactly as much as decided here. */
    private int largest(byte[] bytes,int length) {
        BitmapFactory.Options bounds=new BitmapFactory.Options(); bounds.inJustDecodeBounds=true; BitmapFactory.decodeByteArray(bytes,0,length,bounds);
        int larger=Math.max(bounds.outWidth,bounds.outHeight); if(larger<=0) return 1; // BitmapUtil reports it as unreadable.
        int degrees=0; try { degrees=new ExifInterface(new ByteArrayInputStream(bytes,0,length)).getRotationDegrees(); } catch(IOException | RuntimeException unknown) { /* Shown as stored. */ }
        int sample=ImageBudget.sample(bounds.outWidth,bounds.outHeight,degrees%180!=0,pixel(bounds.outConfig,degrees!=0),limits.width,limits.height,limits.cover,limits.budget,limits.quality);
        for(int i=sample;i>1;i/=2) larger/=2; return Math.max(1,larger);
    }
    /** Bytes for each point. Turning a picture needs two copies of it for a moment. */
    static int pixel(Bitmap.Config config,boolean turned) { return (config==Bitmap.Config.ARGB_8888 || config==Bitmap.Config.RGB_565?4:8)*(turned?2:1); }
}
