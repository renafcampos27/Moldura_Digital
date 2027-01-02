package pt.molduratv;

import android.content.Context;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.*;
import java.util.*;

/** Native dream playback: at most two decoders, whole images and complete audible video turns. */
@androidx.media3.common.util.UnstableApi
final class DreamPlayback {
    private final Context context;
    private final SettingsBackup.Data settings;
    private final Diagnostics diagnostics;
    private final Handler handler=new Handler(Looper.getMainLooper());
    final FrameLayout root;
    private final PlayerView leftView,rightView;
    private final TextView message;
    private List<PhotoSlides.Slide> slides=new ArrayList<>(),pending=new ArrayList<>(),arranged;
    private ExoPlayer left,right;
    private int position,generation;
    private boolean closed,begun,changing,silent,positioned;
    private final ScreenInfo info;
    private final SessionPosition session;
    private VideoPairPlayback pair;
    private double leftRatio,rightRatio;
    private boolean leftSized,rightSized,geometryLocked;
    private long leftBufferSince,rightBufferSince;
    /** Only with background music: the sound is borrowed for each video that is heard. */
    private final SoundTurn sound;
    final SessionHealth health=new SessionHealth();
    /** Told when a file may only be away for now. */
    Runnable missed=()->{};
    DreamPlayback(Context context,SettingsBackup.Data settings) { this(context,settings,null,null); }
    DreamPlayback(Context context,SettingsBackup.Data settings,ScreenInfo info,SessionPosition session) {
        this.info=info; this.session=session; this.context=context; this.settings=settings; diagnostics=new Diagnostics(context);
        sound=settings.music?new SoundTurn(SoundTurn.line(context),stopped->{ if(closed) return; if(stopped) silence(); else sync(); }):null;
        root=new FrameLayout(context); root.setBackgroundColor(Color.BLACK);
        leftView=view(); rightView=view(); root.addView(leftView,new FrameLayout.LayoutParams(-1,-1)); root.addView(rightView,new FrameLayout.LayoutParams(-1,-1));
        if(info!=null) root.addView(info.view);
        message=new TextView(context); message.setTextColor(Color.WHITE); message.setTextSize(22); message.setGravity(Gravity.CENTER); root.addView(message,new FrameLayout.LayoutParams(-1,-1));
        message.setText(R.string.dream_preparing);
        // Only a new size matters: asking again at every pass would lay the screen out forever.
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)-> { if(r-l!=or-ol || b-t!=ob-ot) layout(); });
    }
    private PlayerView view() { PlayerView view=new PlayerView(context); view.setUseController(false); view.setKeepContentOnPlayerReset(true); view.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT); return view; }
    void collection(List<PhotoSlides.Slide> prepared) {
        if(closed) return;
        pending=SessionRecovery.remove(DreamProgression.queue(slides,pending,prepared),0,health::hopeless,false).slides;
        // An active pair keeps its readers, positions and audible turn until its boundary.
        if(left!=null) return;
        if(!positioned && slides.isEmpty() && !pending.isEmpty()) { positioned=true; if(session!=null) position=session.start(pending); }
        settle(position);
    }
    /** The whole collection, after a complete look at the folders: what joined or was deleted gets its place in the next round. */
    void arranged(List<PhotoSlides.Slide> whole) {
        if(closed || whole.isEmpty()) return;
        List<PhotoSlides.Slide> now=new ArrayList<>(slides); now.addAll(pending);
        List<String> old=uris(now),next=uris(whole);
        boolean same=settings.order==CollectionOrder.RANDOM?new HashSet<>(old).equals(new HashSet<>(next)):old.equals(next);
        arranged=same?null:whole;
    }
    private static List<String> uris(List<PhotoSlides.Slide> slides) {
        List<String> result=new ArrayList<>(); for(PhotoSlides.Slide slide:slides) { result.add(slide.first.uri); if(slide.paired()) result.add(slide.second.uri); } return result;
    }
    private List<PhotoSlides.Slide> nextRound(List<PhotoSlides.Slide> played) {
        List<PhotoSlides.Slide> next=played;
        if(arranged!=null) {
            Set<String> present=new HashSet<>(uris(arranged));
            next=settings.order==CollectionOrder.RANDOM?SessionRecovery.remove(played,0,entry->!present.contains(entry.uri),false).slides:SessionRecovery.remove(arranged,0,health::hopeless,false).slides;
            arranged=null; if(next.isEmpty()) next=played;
        }
        return settings.order==CollectionOrder.RANDOM?CollectionOrder.round(next,new Random()):next;
    }
    void removeVolume(String path) {
        if(closed || path==null) return;
        arranged=null;
        SessionRecovery.Result result=SessionRecovery.removeVolume(slides,position,path,settings.loop);
        pending=SessionRecovery.removeVolume(pending,0,path,false).slides;
        if(result.slides.equals(slides)) return;
        PhotoSlides.Slide current=position<slides.size()?slides.get(position):null;
        if(result.index>=0 && result.slides.get(result.index)==current) { slides=result.slides; position=result.index; return; }
        long resume=0;
        if(current!=null && result.index>=0 && result.index<result.slides.size()) {
            PhotoSlides.Slide survivor=result.slides.get(result.index);
            boolean rightTurn=pair!=null && pair.phase()==VideoPairPlayback.Phase.RIGHT;
            if(rightTurn && survivor.first==current.first && current.paired()) {
                // Its audible turn is complete: do not turn a silent preview back into sound.
                List<PhotoSlides.Slide> remaining=new ArrayList<>(result.slides); remaining.remove(result.index);
                slides=remaining; settle(result.index); return;
            }
            if(survivor.first==current.first && left!=null) resume=left.getCurrentPosition();
            else if(rightTurn && survivor.first==current.second && right!=null) resume=right.getCurrentPosition();
        }
        slides=result.slides;
        if(result.index<0) settle(slides.size());
        else { position=result.index; open(resume); }
    }
    private void open() { open(0); }
    private void open(long resume) {
        release(); if(closed) return;
        if(slides.isEmpty() || position>=slides.size()) {
            message.setText(slides.isEmpty()?R.string.dream_empty:R.string.dream_finished); message.setVisibility(View.VISIBLE);
            if(info!=null) info.slide(null); if(session!=null && !slides.isEmpty()) session.clear(); if(sound!=null) sound.give(); return;
        }
        message.setVisibility(View.GONE); begun=false;
        PhotoSlides.Slide slide=slides.get(position); leftRatio=slide.firstRatio; rightRatio=slide.secondRatio;
        if(session!=null) session.save(slide); if(info!=null) info.slide(slide);
        leftSized=rightSized=geometryLocked=false;
        pair=slide.paired() && !slide.first.isPhoto()?new VideoPairPlayback():null;
        int token=generation; boolean heard=PlaybackContinuity.needsAudioFocus(slide.first,quiet());
        if(sound!=null) { if(!heard) sound.give(); else if(!sound.take()) silent=true; heard=false; }
        left=MediaPlayers.create(context,settings.photoLayout,settings.qualityMode,false); MediaPlayers.bind(leftView,left); left.setAudioAttributes(MediaPlayers.audio(),heard); left.setHandleAudioBecomingNoisy(true);
        rightView.setVisibility(slide.paired()?View.VISIBLE:View.GONE);
        if(slide.paired()) { right=MediaPlayers.create(context,settings.photoLayout,settings.qualityMode,false); MediaPlayers.bind(rightView,right); right.setAudioAttributes(MediaPlayers.audio(),false); right.setVolume(0); }
        listen(left,true,token); left.setMediaItem(MediaPlayers.item(slide.first,settings.seconds),Math.max(0,resume));
        if(right!=null) { listen(right,false,token); right.setMediaItem(MediaPlayers.item(slide.second,settings.seconds)); if(pair!=null) right.setRepeatMode(Player.REPEAT_MODE_ONE); right.prepare(); }
        left.prepare(); layout();
        armTimeout(left,true,token); if(right!=null) armTimeout(right,false,token);
    }
    private void listen(ExoPlayer source,boolean first,int token) {
        source.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if(closed || token!=generation || changing) return;
                if(state!=Player.STATE_BUFFERING) { if(first) leftBufferSince=0; else rightBufferSince=0; }
                if(state==Player.STATE_ENDED) ended(first,token);
                else { sync(); armTimeout(source,first,token); }
            }
            @Override public void onPlayerError(PlaybackException error) {
                handler.post(()-> { if(token==generation && !closed) failed(first,error,null); });
            }
            @Override public void onPlayWhenReadyChanged(boolean ready,int reason) {
                if(token==generation && !ready && (reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS || reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)) handler.post(()-> { if(token==generation && !closed) silence(); });
            }
            @Override public void onTracksChanged(Tracks tracks) {
                if(closed || token!=generation || position>=slides.size()) return;
                MediaEntry entry=first?slides.get(position).first:slides.get(position).second;
                if(entry==null || entry.isPhoto()) return;
                if(MediaPlayers.noPicture(tracks)) {
                    String mime=MediaPlayers.sampleMime(tracks,C.TRACK_TYPE_VIDEO);
                    handler.post(()-> { if(token==generation && !closed) failed(first,null,"Sem descodificador para este vídeo ("+mime+")."); });
                }
            }
            @Override public void onVideoSizeChanged(VideoSize size) {
                if(token!=generation || geometryLocked) return;
                double ratio=PhotoSlides.displayedRatio(size.width,size.height,size.pixelWidthHeightRatio); if(ratio<=0) return;
                if(first) { leftRatio=ratio; leftSized=true; } else { rightRatio=ratio; rightSized=true; }
                if(pair!=null && ratio>=1) { handler.post(()-> { if(token==generation) singles(); }); return; }
                if(pair==null || leftSized && rightSized) {
                    if(pair!=null && settings.layoutMode==PhotoSlides.AUTOMATIC && root.getHeight()>0 && !PhotoSlides.comfortable(leftRatio,rightRatio,(double)root.getWidth()/root.getHeight())) {
                        handler.post(()-> { if(token==generation) singles(); }); return;
                    }
                    geometryLocked=true; layout();
                }
            }
        });
    }
    private boolean quiet() { return settings.muted || silent; }
    /** Another app owns the sound: keep the images moving instead of freezing the screensaver. */
    private void silence() {
        silent=true;
        if(left!=null) left.setAudioAttributes(MediaPlayers.audio(),false); if(right!=null) right.setAudioAttributes(MediaPlayers.audio(),false);
        if(sound!=null) sound.give();
        sync();
    }
    private void sync() {
        if(left==null || changing) return;
        if(!begun) begun=left.getPlaybackState()==Player.STATE_READY && (right==null || right.getPlaybackState()==Player.STATE_READY);
        boolean rightTurn=pair!=null && pair.phase()==VideoPairPlayback.Phase.RIGHT;
        left.setVolume(quiet() || rightTurn?0:1);
        if(right!=null) right.setVolume(quiet() || !rightTurn?0:1);
        boolean go=begun && (sound==null || !sound.waiting());
        left.setPlayWhenReady(go); if(right!=null) right.setPlayWhenReady(go);
    }
    private void ended(boolean first,int token) {
        if(token!=generation) return;
        if(pair==null) { if(first) handler.post(()-> { if(token==generation) next(); }); return; }
        VideoPairPlayback.Action action=pair.ended(first);
        if(action==VideoPairPlayback.Action.START_RIGHT) {
            changing=true; left.pause(); right.pause(); left.setVolume(0); right.setVolume(0);
            left.setAudioAttributes(MediaPlayers.audio(),false); right.setAudioAttributes(MediaPlayers.audio(),sound==null && !quiet());
            left.setRepeatMode(Player.REPEAT_MODE_ONE); right.setRepeatMode(Player.REPEAT_MODE_OFF);
            left.seekTo(0); right.seekTo(0); changing=false; sync();
        } else if(action==VideoPairPlayback.Action.ADVANCE) handler.post(()-> { if(token==generation) next(); });
    }
    private void armTimeout(ExoPlayer source,boolean first,int token) {
        if(source.getPlaybackState()!=Player.STATE_BUFFERING) return;
        long start=SystemClock.elapsedRealtime();
        if(first) leftBufferSince=start; else rightBufferSince=start;
        handler.postDelayed(()-> {
            if(!closed && token==generation && (first?leftBufferSince:rightBufferSince)==start && source.getPlaybackState()==Player.STATE_BUFFERING && SystemClock.elapsedRealtime()-start>=30000) failed(first,null,"Tempo limite de leitura.",true);
        },30000);
    }
    private void failed(boolean first,PlaybackException error,String reason) { failed(first,error,reason,false); }
    /** silence: the source never answered, as when a network folder is away. */
    private void failed(boolean first,PlaybackException error,String reason,boolean silence) {
        if(position>=slides.size()) return;
        PhotoSlides.Slide slide=slides.get(position); MediaEntry entry=first?slide.first:slide.second;
        if(error!=null) diagnostics.playback(entry==null?"Protetor":entry.name,error);
        else diagnostics.record(entry==null?"Protetor":entry.name,"Protetor de ecrã",reason);
        if(slide.paired()) { singles(first); return; }
        if(entry!=null) { health.failed(entry.uri,silence || error!=null && MediaPlayers.away(error)); if(health.missed()) missed.run(); }
        slides.remove(position); settle(position);
    }
    private void singles() { singles(null); }
    private void singles(Boolean failedFirst) {
        if(position>=slides.size() || !slides.get(position).paired()) return;
        PhotoSlides.Slide slide=slides.get(position);
        VideoPairPlayback.Phase phase=pair==null?VideoPairPlayback.Phase.LEFT:pair.phase();
        long resume=phase==VideoPairPlayback.Phase.RIGHT && right!=null?right.getCurrentPosition():left==null?0:left.getCurrentPosition();
        // Retry the failed audible original from its beginning, once, with one decoder.
        if(failedFirst!=null && (phase==VideoPairPlayback.Phase.RIGHT?!failedFirst:failedFirst)) resume=0;
        slides.remove(position); slides.addAll(position,DreamProgression.singles(slide,phase)); open(resume);
    }
    private void next() {
        settle(position+1);
    }
    private void settle(int next) {
        DreamProgression.Result result=DreamProgression.settle(slides,pending,next,settings.loop);
        slides=result.index==0 && next>=result.slides.size()?nextRound(result.slides):result.slides; pending=new ArrayList<>(); position=result.index<0?slides.size():result.index;
        open();
    }
    private void layout() {
        if(position>=slides.size()) return;
        PhotoSlides.Slide slide=slides.get(position);
        if(!slide.paired() || !(leftRatio>0) || !(rightRatio>0) || root.getWidth()<2 || root.getHeight()<1) {
            place(leftView,-1,-1,0,0); return;
        }
        int[] fit=PhotoSlides.fit(root.getWidth(),root.getHeight(),leftRatio,rightRatio);
        place(leftView,fit[2],fit[3],fit[0],fit[1]); place(rightView,fit[6],fit[7],fit[4],fit[5]);
    }
    /** Nothing is asked of the screen when the place is the same. */
    static void place(View view,int width,int height,int start,int top) {
        FrameLayout.LayoutParams old=(FrameLayout.LayoutParams)view.getLayoutParams();
        if(old.width==width && old.height==height && old.getMarginStart()==start && old.topMargin==top) return;
        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(width,height,Gravity.TOP|Gravity.START);
        params.setMarginStart(start); params.topMargin=top; view.setLayoutParams(params);
    }
    private void release() {
        generation++; handler.removeCallbacksAndMessages(null); pair=null;
        MediaPlayers.bind(leftView,null); MediaPlayers.bind(rightView,null);
        if(left!=null) { left.release(); left=null; } if(right!=null) { right.release(); right=null; }
    }
    void close() { closed=true; if(info!=null) info.stop(); release(); if(sound!=null) sound.give(); }
}
