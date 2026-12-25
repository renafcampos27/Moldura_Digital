package pt.molduratv;

import android.os.Handler;
import androidx.media3.common.*;
import androidx.media3.common.util.Util;
import androidx.media3.decoder.*;
import androidx.media3.exoplayer.audio.*;
import java.nio.ByteBuffer;

/** Sound of old recordings decoded by the app itself, in any container, whatever codecs the box has. */
@androidx.media3.common.util.UnstableApi
final class SoftAudioRenderer extends DecoderAudioRenderer<SoftAudioRenderer.SoundDecoder> {
    SoftAudioRenderer(Handler handler,AudioRendererEventListener listener,AudioSink sink) { super(handler,listener,sink); }
    @Override public String getName() { return "SoftAudioRenderer"; }
    private static boolean known(String mime) { return MimeTypes.AUDIO_MPEG_L2.equals(mime) || MimeTypes.AUDIO_MLAW.equals(mime) || MimeTypes.AUDIO_ALAW.equals(mime); }
    @Override protected int supportsFormatInternal(Format format) {
        return !known(format.sampleMimeType)?C.FORMAT_UNSUPPORTED_SUBTYPE:format.channelCount>2 || !sinkSupportsFormat(Util.getPcmFormat(C.ENCODING_PCM_16BIT,format.channelCount,format.sampleRate))?C.FORMAT_UNSUPPORTED_SUBTYPE:C.FORMAT_HANDLED;
    }
    @Override protected SoundDecoder createDecoder(Format format,CryptoConfig crypto) { return new SoundDecoder(format); }
    @Override protected Format getOutputFormat(SoundDecoder decoder) { return Util.getPcmFormat(C.ENCODING_PCM_16BIT,decoder.channels(),decoder.rate()); }

    static final class SoundDecoder extends SimpleDecoder<DecoderInputBuffer,SimpleDecoderOutputBuffer,DecoderException> {
        private final Format format; private final Mp2Audio layer; private final LegacyAudio law;
        SoundDecoder(Format format) {
            super(new DecoderInputBuffer[8],new SimpleDecoderOutputBuffer[8]); this.format=format; setInitialInputBufferSize(8192);
            layer=MimeTypes.AUDIO_MPEG_L2.equals(format.sampleMimeType)?new Mp2Audio():null; law=MimeTypes.AUDIO_ALAW.equals(format.sampleMimeType)?LegacyAudio.ALAW:LegacyAudio.MULAW;
        }
        int channels() { return layer!=null && layer.channels>0?layer.channels:format.channelCount; }
        int rate() { return layer!=null && layer.rate>0?layer.rate:format.sampleRate; }
        @Override public String getName() { return layer!=null?"MP2":"G.711"; }
        @Override protected DecoderInputBuffer createInputBuffer() { return new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL); }
        @Override protected SimpleDecoderOutputBuffer createOutputBuffer() { return new SimpleDecoderOutputBuffer(this::releaseOutputBuffer); }
        @Override protected DecoderException createUnexpectedDecodeException(Throwable error) { return new DecoderException("Sound",error); }
        @Override protected DecoderException decode(DecoderInputBuffer input,SimpleDecoderOutputBuffer output,boolean reset) {
            if(reset && layer!=null) layer.reset();
            ByteBuffer data=input.data; byte[] bytes=new byte[data==null?0:data.remaining()]; if(data!=null) data.get(bytes);
            byte[] pcm=layer!=null?layer.decode(bytes,0,bytes.length):law.decode(bytes,bytes.length,format.channelCount,0);
            if(pcm.length==0) { output.shouldBeSkipped=true; return null; }
            ByteBuffer target=output.init(input.timeUs,pcm.length); target.put(pcm); target.flip(); return null;
        }
    }
}
