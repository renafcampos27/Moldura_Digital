package pt.molduratv;

import android.os.*;
import android.service.dreams.DreamService;
import java.util.*;
import java.util.concurrent.*;

/** Registered and enabled by default. Only Android/the user can choose the system's active dream. */
@androidx.media3.common.util.UnstableApi
public final class MolduraDreamService extends DreamService {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private DreamPlayback playback;
    private StorageWatcher watcher;
    private SettingsBackup.Data settings;
    private volatile int generation;
    private boolean running,showSaved;
    private PhotoMetadata metadata;
    private SessionPosition position;
    private volatile Future<?> preparation;
    /** What the last whole preparation was made from: finding the same again needs no other. Null when something may be missing. */
    private volatile List<MediaEntry> prepared;
    private final Runnable refresh=this::load;
    /** A screensaver may run for days: new contents, and those that were away, join it. */
    private final Runnable look=()-> { if(preparation!=null && !preparation.isDone()) look(SessionHealth.FIRST); else load(); };
    private void look(long delay) { if(delay<0) return; handler.removeCallbacks(this.look); handler.postDelayed(this.look,delay); }
    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow(); setInteractive(false); setFullscreen(true); setScreenBright(true);
        if(getWindow()!=null) getWindow().setColorMode(android.content.pm.ActivityInfo.COLOR_MODE_HDR);
    }
    @Override public void onDreamingStarted() {
        super.onDreamingStarted(); if(running) stop(); running=true; prepared=null;
        settings=new AppSettings(this).snapshot(); showSaved=true;
        PhotoMetadata reader=new PhotoMetadata(getContentResolver(),CollectionIndex.get(this)); metadata=reader;
        playback=new DreamPlayback(this,settings,new ScreenInfo(this,settings.screenInfo,worker,reader::readCapture),
            position=new SessionPosition(this,settings.resume,settings.order)); setContentView(playback.root);
        playback.missed=()->look(playback.health.early());
        watcher=new StorageWatcher(this,(mounted,path)-> {
            if(!running) return;
            prepared=null; playback.health.sourcesChanged(); if(!mounted) playback.removeVolume(path);
            generation++; handler.removeCallbacks(refresh); handler.postDelayed(refresh,1000);
        }); watcher.start(); load();
    }
    private void load() {
        if(!running) return;
        if(playback.health.missed()) prepared=null; // Files that were away deserve another try.
        int token=++generation; look(playback.health.looked());
        if(preparation!=null) preparation.cancel(true);
        SettingsBackup.Data configuration=settings; PhotoMetadata reader=metadata;
        boolean saved=showSaved; showSaved=false;
        double ratio=(double)getResources().getDisplayMetrics().widthPixels/Math.max(1,getResources().getDisplayMetrics().heightPixels);
        // Start from the last known collection; the fresh scan only adds what is new.
        run(token,()-> {
            List<MediaEntry> known=saved?configuration.selection.visible(LocalFolders.reachable(CollectionIndex.get(this).load(configuration.roots),configuration.roots),configuration.roots):Collections.emptyList();
            if(known.isEmpty()) verify(configuration,ratio,reader,token);
            else prepareStep(session(known,false,configuration,ratio,reader,token),token,()->verify(configuration,ratio,reader,token),new ArrayList<>(),()->{});
        });
    }
    private void verify(SettingsBackup.Data configuration,double ratio,PhotoMetadata reader,int token) {
        LibraryScanner.Result result=LibraryScanner.scan(getContentResolver(),configuration.roots);
        if(token!=generation || Thread.currentThread().isInterrupted()) return;
        List<MediaEntry> found=CollectionOrder.arrange(result.entries,CollectionOrder.NAME,new Random());
        CollectionIndex.get(this).save(configuration.roots,found,result.absent);
        boolean again=result.unanswered(),complete=result.complete(); List<PhotoSlides.Slide> whole=new ArrayList<>();
        handler.post(()-> { if(running && token==generation) look(playback.health.unanswered(again)); });
        List<MediaEntry> visible=configuration.selection.visible(found,configuration.roots),last=prepared;
        if(last!=null && CollectionIndex.same(last,visible)) return;
        prepared=null;
        prepareStep(session(visible,true,configuration,ratio,reader,token),token,null,whole,
            ()-> { if(token==generation) prepared=visible; if(complete) handler.post(()-> { if(running && token==generation) playback.arranged(whole); }); });
    }
    private SessionPreparer.Session session(List<MediaEntry> entries,boolean scanned,SettingsBackup.Data configuration,double ratio,PhotoMetadata reader,int token) {
        return new SessionPreparer.Session(this,entries,configuration.order,configuration.photoLayout,configuration.layoutMode,configuration.motionMode,configuration.liveMode,configuration.filter,ratio,reader,
            ()->token!=generation || Thread.currentThread().isInterrupted()).until(position.wanted(entries)).scanned(scanned);
    }
    /** Shows the first slides without waiting for the others; the worker stays free between steps for the dates. */
    private void prepareStep(SessionPreparer.Session session,int token,Runnable then,List<PhotoSlides.Slide> whole,Runnable finished) {
        List<PhotoSlides.Slide> ready=session.advance(false); whole.addAll(ready);
        if(token!=generation) return;
        // The last delivery also counts when empty: it tells the screensaver that there is nothing to show.
        if(!ready.isEmpty() || session.done() && then==null) present(ready,token);
        if(!session.done()) { run(token,()->prepareStep(session,token,then,whole,finished)); return; }
        finished.run(); if(then!=null) run(token,then);
    }
    private void run(int token,Runnable task) {
        if(token!=generation) return;
        preparation=worker.submit(()-> {
            try { task.run(); }
            catch(RuntimeException error) {
                handler.post(()-> { if(running && token==generation) { new Diagnostics(this).record("Protetor de ecrã","Leitura","Não foi possível preparar a coleção."); playback.collection(Collections.emptyList()); } });
            }
        });
    }
    private void present(List<PhotoSlides.Slide> prepared,int token) {
        handler.post(()-> { if(running && token==generation) playback.collection(prepared); });
    }
    private void stop() {
        running=false; generation++; handler.removeCallbacksAndMessages(null);
        if(preparation!=null) { preparation.cancel(true); preparation=null; }
        if(watcher!=null) { watcher.stop(); watcher=null; } if(playback!=null) { playback.close(); playback=null; }
    }
    @Override public void onDreamingStopped() { stop(); super.onDreamingStopped(); }
    @Override public void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }
    @Override public void onDestroy() { stop(); worker.shutdownNow(); super.onDestroy(); }
}
