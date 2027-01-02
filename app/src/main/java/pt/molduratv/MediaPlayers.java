package pt.molduratv;

import android.content.Context;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.audio.*;
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider;
import androidx.media3.exoplayer.image.*;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.*;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.exoplayer.video.VideoRendererEventListener;
import androidx.media3.extractor.*;
import androidx.media3.extractor.mp4.Mp4Extractor;
import androidx.media3.extractor.text.SubtitleParser;
import androidx.media3.ui.PlayerView;
import java.util.*;

@androidx.media3.common.util.UnstableApi
final class MediaPlayers {
    static ExoPlayer create(Context context,int photoLayout,int quality,boolean crop) {
        boolean paired=photoLayout!=PhotoSlides.PHOTO_ONE;
        ImageDecoder.Factory photographs=new PhotoDecoder.Factory(context,paired,crop && !paired,quality,Runtime.getRuntime().maxMemory(),android.os.Process.is64Bit());
        DefaultRenderersFactory renderers=new DefaultRenderersFactory(context) {
            @Override protected void buildVideoRenderers(Context ctx,int mode,MediaCodecSelector selector,boolean fallback,android.os.Handler handler,VideoRendererEventListener listener,long joiningMs,ArrayList<Renderer> out) {
                super.buildVideoRenderers(ctx,mode,selector,fallback,handler,listener,joiningMs,out); out.add(new OldVideoRenderer(joiningMs,handler,listener));
            }
            @Override protected void buildAudioRenderers(Context ctx,int mode,MediaCodecSelector selector,boolean fallback,AudioSink sink,android.os.Handler handler,AudioRendererEventListener listener,ArrayList<Renderer> out) {
                // First, so that these sounds never depend on what the box offers.
                out.add(new SoftAudioRenderer(handler,listener,sink)); super.buildAudioRenderers(ctx,mode,selector,fallback,sink,handler,listener,out);
            }
            @Override protected ImageDecoder.Factory getImageDecoderFactory(Context ctx) { return photographs; }
        };
        renderers.setEnableDecoderFallback(true); return new ExoPlayer.Builder(context,renderers).setMediaSourceFactory(new Sources(context)).setLoadControl(new ReadAhead()).build();
    }
    /**
     * For local files and folders of other apps, Media3 stops reading at its memory limit and only goes on when one
     * second is left: enough for a disk, too late for a network folder or a slow pen. This keeps the reserve full,
     * within the same limit, and begins the next content ten seconds before it is needed.
     */
    static final class ReadAhead extends DefaultLoadControl {
        static final long AHEAD_US=10_000_000;
        @Override public boolean shouldContinueLoading(LoadControl.Parameters now) {
            return super.shouldContinueLoading(now) || now.bufferedDurationUs<AHEAD_US && getAllocator(now.playerId).getTotalBytesAllocated()<DEFAULT_VIDEO_BUFFER_SIZE_FOR_LOCAL_PLAYBACK;
        }
    }
    /** Media3's readers, preceded by those for old digital cameras. */
    static ExtractorsFactory extractors(DefaultExtractorsFactory standard) {
        return new ExtractorsFactory() {
            private Extractor[] with(Extractor[] modern) {
                Extractor[] all=new Extractor[modern.length+3]; all[0]=new OldAviExtractor(); all[1]=new Mpeg1Extractor();
                Extractor movie=null; for(Extractor extractor:standard.createExtractors()) if(extractor.getUnderlyingImplementation() instanceof Mp4Extractor) movie=extractor;
                all[2]=new OldQuickTimeExtractor(movie==null?new Mp4Extractor(SubtitleParser.Factory.UNSUPPORTED):movie);
                System.arraycopy(modern,0,all,3,modern.length); return all;
            }
            @Override public Extractor[] createExtractors() { return with(standard.createExtractors()); }
            @Override public Extractor[] createExtractors(android.net.Uri uri,Map<String,List<String>> headers) { return with(standard.createExtractors(uri,headers)); }
            @Override public ExtractorsFactory setSubtitleParserFactory(SubtitleParser.Factory factory) { standard.setSubtitleParserFactory(factory); return this; }
        };
    }
    /** Photographs keep Media3's own path, which only recognises its own factory. */
    private static final class Sources implements MediaSource.Factory {
        private final DefaultMediaSourceFactory photos,videos;
        Sources(Context context) { photos=new DefaultMediaSourceFactory(context); videos=new DefaultMediaSourceFactory(context,extractors(new DefaultExtractorsFactory())); }
        @Override public MediaSource.Factory setDrmSessionManagerProvider(DrmSessionManagerProvider provider) { photos.setDrmSessionManagerProvider(provider); videos.setDrmSessionManagerProvider(provider); return this; }
        @Override public MediaSource.Factory setLoadErrorHandlingPolicy(LoadErrorHandlingPolicy policy) { photos.setLoadErrorHandlingPolicy(policy); videos.setLoadErrorHandlingPolicy(policy); return this; }
        @Override public int[] getSupportedTypes() { return videos.getSupportedTypes(); }
        @Override public MediaSource createMediaSource(MediaItem item) {
            return (item.localConfiguration!=null && item.localConfiguration.imageDurationMs!=C.TIME_UNSET?photos:videos).createMediaSource(item);
        }
    }
    /** Connects a player to a view, including the pictures of old cameras; null disconnects. */
    static void bind(PlayerView view,ExoPlayer player) {
        android.view.ViewGroup content=view.findViewById(androidx.media3.ui.R.id.exo_content_frame); FrameView frames=frames(view);
        if(frames==null && content!=null) { frames=new FrameView(view.getContext()); content.addView(frames,new android.widget.FrameLayout.LayoutParams(-1,-1)); }
        if(frames!=null) {
            if(frames.source!=null) { frames.source.setSink(null); frames.source=null; frames.clear(); }
            if(player!=null) for(int i=0;i<player.getRendererCount();i++) if(player.getRenderer(i) instanceof OldVideoRenderer) { frames.source=(OldVideoRenderer)player.getRenderer(i); frames.source.setSink(frames); }
        }
        view.setPlayer(player);
    }
    private static FrameView frames(PlayerView view) {
        android.view.ViewGroup content=view.findViewById(androidx.media3.ui.R.id.exo_content_frame);
        if(content!=null) for(int i=0;i<content.getChildCount();i++) if(content.getChildAt(i) instanceof FrameView) return (FrameView)content.getChildAt(i);
        return null;
    }
    static boolean showsFrames(PlayerView view) { FrameView frames=frames(view); return frames!=null && frames.showing(); }
    static MediaItem item(MediaEntry entry,int seconds) {
        MediaItem.Builder item=new MediaItem.Builder().setMediaId(entry.uri).setUri(entry.playbackUri()).setMimeType(entry.playbackMime())
            .setMediaMetadata(new MediaMetadata.Builder().setTitle(entry.name).build());
        if(entry.isPhoto()) item.setImageDurationMs(seconds*1000L); return item.build();
    }
    /** Exceeding the advertised capabilities is still attempted; only a missing decoder is a failure. */
    static boolean undecodable(Tracks tracks,int type) { return tracks.containsType(type) && !tracks.isTypeSupported(type,true); }
    /** Also true when the reader found sound but no picture it recognises, as in DV or Cinepak files. */
    static boolean noPicture(Tracks tracks) { return !tracks.isEmpty() && !tracks.containsType(C.TRACK_TYPE_VIDEO) || undecodable(tracks,C.TRACK_TYPE_VIDEO); }
    /** The file could not be reached, as opposed to one that is damaged or in an unknown format. */
    static boolean away(PlaybackException error) {
        if(error.errorCode<2000 || error.errorCode>=3000 || error.errorCode==PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) return false;
        for(Throwable cause=error;cause!=null;cause=cause.getCause())
            if(cause instanceof java.io.EOFException || cause instanceof androidx.media3.exoplayer.upstream.Loader.UnexpectedLoaderException) return false;
        return true;
    }
    static String sampleMime(Tracks tracks,int type) {
        for(Tracks.Group group:tracks.getGroups()) if(group.getType()==type && group.length>0) {
            String mime=group.getTrackFormat(0).sampleMimeType; if(mime!=null) return mime;
        }
        return "formato desconhecido";
    }
    static AudioAttributes audio() { return new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(); }
}
