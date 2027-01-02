package pt.molduratv;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.*;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import java.util.*;
import java.util.concurrent.*;

@androidx.media3.common.util.UnstableApi
public final class MainActivity extends ComponentActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService scanWorker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<MediaEntry> library = new ArrayList<>();
    private AppSettings settings;
    private BackupController backups;
    private StorageController storage;
    private UpdateController updates;
    private CollectionIndex index;
    private Diagnostics diagnostics;
    private StorageWatcher storageWatcher;
    private boolean bootstrapping = true, cachedCollection, pendingRescan, startedOnce;
    private volatile int volumeGeneration;
    private final List<PhotoSlides.Slide> recoveredSlides = new ArrayList<>();
    private final ActivityResultLauncher<Intent> folderPicker = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result -> acceptFolder(result.getResultCode(), result.getData()));
    private boolean backupBusy;
    private LinearLayout home;
    private TextView summary, status;
    private Button playButton, albumButton, addButton;
    private MenuPanel menu;
    private HomeMenus menus;
    private FrameLayout playback;
    private PlayerView playerView;
    private ExoPlayer player;
    private PlayerView companionView;
    /** Holds the picture; shrinks while the controls are open so that they never cover it. */
    private FrameLayout stage;
    private PresentationBar controls;
    private SoundTurn sound;
    private int infoGeneration;
    private volatile int previewGeneration;
    private AlertDialog filterProgress;
    private boolean infoBusy,infoResumeIntent,restartAfterScan;
    private SessionHealth health = new SessionHealth();
    private final SeekPace seekPace = new SeekPace(), browsePace = new SeekPace();
    /** Where the viewer is while an arrow is held. */
    private TextView place;
    private final Runnable hidePlace = () -> { if (place != null) place.setVisibility(View.GONE); };
    /** Every content became unreachable at once: the presentation returns with them, unless someone uses the remote. */
    private boolean awaitingSource;
    private int awaited;
    private static final int LONGEST_WAIT = 30;
    private final Runnable refresh = this::refreshSources;
    private Toast skipped;
    /** Why the presentation stopped by itself: a check of the folders must not erase it before it is read. */
    private String notice;
    /** The whole collection in its own order, when contents joined at the end of the current round: the next one uses it. */
    private List<PhotoSlides.Slide> arranged;
    /** The shuffled round before this one: Previous, at the start, goes back to what was just seen. */
    private List<PhotoSlides.Slide> behind;
    /** What the filters leave out of this session, so that each look at the folders does not prepare it all again. */
    private final Set<String> leftOut = new HashSet<>();
    /** The only folder of this presentation, chosen for one time; null for the whole collection. */
    private String album;
    /** The last look at the folders had an answer from all of them. */
    private boolean completeLook;
    /** The content on screen was deleted: it leaves the list as soon as another one is shown. */
    private boolean lastSight;
    private final Runnable remember = this::rememberMoment;
    private AlertDialog infoDialog;
    private ExoPlayer infoSource;
    private PhotoSlides.Slide infoSlide;
    private final BufferingDeadline mainDeadline=new BufferingDeadline(),peerDeadline=new BufferingDeadline();
    private ExoPlayer companion;
    private PhotoMetadata photoMetadata;
    private List<PhotoSlides.Slide> slides = new ArrayList<>();
    private boolean companionLoading, playIntent;
    private boolean firstFinished, secondFinished;
    private boolean companionHasFocus;
    private boolean mainHasFocus = true, pairChanging, leftEndQueued, rightEndQueued;
    private VideoPairPlayback videoPair;
    private VideoPairPlayback.Phase savedVideoPhase = VideoPairPlayback.Phase.LEFT;
    private boolean savedFirstFinished, savedSecondFinished;
    private long savedCompanionPosition;
    private double firstDisplayRatio, secondDisplayRatio;
    private boolean firstSizeConfirmed, secondSizeConfirmed, geometryLocked;
    private PresentationCover cover;
    private boolean transitionBusy, firstFrameReady, secondFrameReady;
    private volatile int presentationGeneration;
    private ScreenInfo overlay;
    private SessionPosition sessionPosition;
    private View parkedFocus;
    private long coverSettled;
    private final Runnable reveal = this::revealPresentation;
    private final Runnable controlsTick = this::updateControls;
    private final Runnable hideControls = this::hidePresentationControls;
    private final Runnable companionTimeout = () -> { PhotoSlides.Slide slide = currentSlide(); if (slide != null) unplayable(slide.second, true); dropCompanion("O segundo conteúdo demorou demasiado a abrir."); };
    private boolean scanning, scanAgain, presenting, stopped, resumePlaying;
    /** The collection is still being read while its first slides are shown; what depends on its end waits. */
    private boolean preparing, recoverWhenPrepared;
    private volatile boolean waitingForMore;
    private final Runnable rest = this::restDue;
    /** The time without using the remote is over; a video still plays to its end. */
    private boolean resting;
    private final Runnable rescanStorage = () -> { if (!stopped) scan(presenting); };
    private int scanGeneration, savedIndex;
    private long savedPosition;
    private final Runnable timeout = () -> { PhotoSlides.Slide slide = currentSlide(); if (slide != null) unplayable(slide.first, true); skipFailed("O conteúdo demorou demasiado a abrir."); };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new AppSettings(this);
        index = CollectionIndex.get(this);
        diagnostics = new Diagnostics(this);
        worker.execute(() -> diagnostics.previousExits(getApplicationContext()));
        photoMetadata = new PhotoMetadata(getContentResolver(),index);
        sound = new SoundTurn(SoundTurn.line(this), this::soundChanged);
        storageWatcher = new StorageWatcher(this,this::storageChanged);
        storage = new StorageController(this, this::scan);
        backups = new BackupController(this, settings, worker, new BackupController.Host() {
            @Override public boolean canEdit() { return !scanning && !presenting && !backupBusy; }
            @Override public void busy(boolean value) { backupBusy = value; updateSummary(); }
            @Override public void changed() { updateSummary(); scan(); }
        }, storage, state);
        updates = new UpdateController(this, state);
        menus = new HomeMenus(this, settings, storage, backups, updates, diagnostics, new HomeMenus.Host() {
            @Override public boolean presenting() { return presenting; }
            @Override public boolean backupBusy() { return backupBusy; }
            @Override public boolean working() { return scanning || backupBusy; }
            @Override public void changed() { settings.save(); updateSummary(); }
            @Override public void scan() { MainActivity.this.scan(); }
            @Override public void pickFolder() { MainActivity.this.pickFolder(); }
            @Override public void pickSystemFolder() { MainActivity.this.pickSystemFolder(); }
            @Override public void previewFilters() { MainActivity.this.previewFilters(); }
            @Override public void rebuildIndex() { MainActivity.this.rebuildIndex(); }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if(infoBusy) finishInfo(true);
                else if(presenting && controls!=null && controls.shown()) hidePresentationControls();
                else if (presenting) endPresentation(); else finish();
            }
        });
        WindowInsetsControllerCompat insets = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        insets.hide(WindowInsetsCompat.Type.systemBars());
        insets.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        buildHome();
        loadIndex();
    }

    private int dp(int value) { return TvStyle.dp(this, value); }
    private TextView text(String value, int size, int color) { return TvStyle.text(this, value, size, color); }
    private Button button(String title, Runnable click) { return TvStyle.button(this, title, false, click); }

    private void buildHome() {
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(TvStyle.BG);
        home = new LinearLayout(this); home.setOrientation(LinearLayout.VERTICAL);
        home.setPadding(dp(48), dp(40), dp(48), dp(28)); scroll.addView(home);
        TextView title = text("MolduraTV", 42, TvStyle.TEXT); title.setTypeface(null, Typeface.BOLD); home.addView(title);
        summary = text("", 18, TvStyle.TEXT); home.addView(summary);
        status = text("", 15, TvStyle.MUTED); home.addView(status);
        LinearLayout actions = new LinearLayout(this); actions.setPadding(0, dp(20), 0, dp(20));
        playButton = TvStyle.button(this, "▶  Iniciar apresentação", true, () -> { awaited = 0; album = null; startPresentation(); });
        albumButton = button("Ver uma pasta", this::chooseAlbum);
        addButton = button("Adicionar pasta", this::pickFolder);
        actions.addView(playButton); actions.addView(albumButton); actions.addView(addButton); home.addView(actions);
        home.addView(text("Configurar", 14, TvStyle.ACCENT));
        LinearLayout options = new LinearLayout(this);
        options.addView(button("Opções da apresentação", menus::options));
        options.addView(button("Pastas", menus::folders));
        options.addView(button("Protetor de ecrã", () -> ScreensaverSettings.show(this)));
        options.addView(button("Backups e manutenção", menus::maintenance));
        home.addView(options);
        TextView help = text("Na apresentação: ← → mudam de conteúdo (manter acelera) · OK abre os controlos · INFO mostra os detalhes · Voltar termina", 14, TvStyle.MUTED);
        help.setPadding(0, dp(24), 0, 0); home.addView(help);
        setContentView(scroll); updateSummary(); addButton.requestFocus();
    }
    private void updateSummary() {
        if (summary == null) return;
        int photos = (int) library.stream().filter(MediaEntry::isPhoto).count();
        int videos = library.size() - photos, folders = settings.roots.size();
        summary.setText(getString(R.string.collection_summary,
            getResources().getQuantityString(R.plurals.folders, folders, folders),
            getResources().getQuantityString(R.plurals.photos, photos, photos),
            getResources().getQuantityString(R.plurals.videos, videos, videos), menus.durationLabel()));
        // Before the first folder, a row of zeros only hides what to do next.
        summary.setVisibility(folders == 0 ? View.GONE : View.VISIBLE);
        int off = settings.selection.paused.size();
        if (off > 0) summary.append(" · " + getResources().getQuantityString(R.plurals.folders_off, off, off));
        if (!settings.selection.hidden.isEmpty()) summary.append(" · " + menus.hiddenCount());
        playButton.setEnabled(!restartAfterScan && (!scanning || cachedCollection) && !presenting && !backupBusy && !library.isEmpty());
        playButton.setAlpha(playButton.isEnabled() ? 1f : 0.4f);
        albumButton.setVisibility(folders == 0 ? View.GONE : View.VISIBLE); albumButton.setEnabled(playButton.isEnabled()); albumButton.setAlpha(playButton.getAlpha());
        addButton.setEnabled(!scanning && !presenting && !backupBusy);
    }

    private void pickFolder() {
        if (presenting) return;
        storage.choose(StorageController.Mode.FOLDER, null, null, folder -> {
            try { addFolder(FolderSource.fromFile(folder)); }
            catch (java.io.IOException | IllegalArgumentException error) { message("Não foi possível guardar esta pasta."); }
        });
    }
    private void addFolder(String root) {
        FolderSource.validate(root, true);
        if (settings.roots.contains(root)) { message("Esta pasta já faz parte da coleção."); return; }
        if (settings.roots.size() >= SettingsBackup.MAX_FOLDERS) { message("A coleção já atingiu o limite de 512 pastas."); return; }
        settings.roots.add(root); settings.save(); scan();
    }
    private void pickSystemFolder() {
        if (presenting) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { folderPicker.launch(intent); }
        catch (ActivityNotFoundException e) {
            message("O seletor do Android não está disponível nesta box. Para armazenamento interno e discos, usa Adicionar pasta. Para rede, é necessário um seletor compatível com o fornecedor de rede.");
        }
    }

    private void acceptFolder(int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            addFolder(uri.toString());
        } catch (SecurityException e) { message("Não foi possível guardar o acesso. Escolhe outra pasta ou fornecedor."); }
    }

    private void loadIndex() {
        List<String> roots = new ArrayList<>(settings.roots);
        scanWorker.execute(() -> {
            List<MediaEntry> saved = LocalFolders.reachable(index.load(roots), roots);
            handler.post(() -> {
                if (isDestroyed()) return;
                bootstrapping=false;
                if (roots.equals(settings.roots) && !saved.isEmpty()) {
                    library.clear(); library.addAll(saved); cachedCollection=true; updateSummary();
                }
                scanAgain=false; scan();
            });
        });
    }

    private void scan() {
        scan(false);
    }
    private void scan(boolean duringPresentation) {
        if (bootstrapping) { scanAgain=true; return; }
        if (scanning) { scanAgain = true; return; }
        if (presenting && !duringPresentation || backupBusy) { pendingRescan=true; return; }
        scanning = true; int generation = ++scanGeneration;
        int volumes=volumeGeneration;
        status.setText(cachedCollection ? R.string.verifying_index : R.string.searching);
        View before = getCurrentFocus();
        updateSummary();
        // Disabling a focused button lets Android park the focus elsewhere; remember where, to give it back.
        if (before == playButton || before == albumButton || before == addButton) parkedFocus = getCurrentFocus();
        List<String> roots = new ArrayList<>(settings.roots);
        scanWorker.execute(() -> {
            LibraryScanner.Result found = LibraryScanner.scan(getContentResolver(), roots);
            if (Thread.currentThread().isInterrupted()) return;
            if (volumes!=volumeGeneration) {
                handler.post(() -> { if(!isDestroyed() && generation==scanGeneration) { scanning=false; scan(presenting); } });
                return;
            }
            List<MediaEntry> ordered = CollectionOrder.arrange(found.entries,0,new Random());
            boolean stored = index.save(roots,ordered,found.absent);
            handler.post(() -> {
                if (isDestroyed() || generation != scanGeneration) return;
                if(volumes!=volumeGeneration) { scanning=false; scan(presenting); return; }
                library.clear(); library.addAll(ordered); completeLook = found.complete();
                scanning = false; cachedCollection=false; updateSummary();
                if (!stored) diagnostics.record("Coleção","Índice","Não foi possível atualizar o índice; a coleção continua disponível nesta sessão.");
                for (int i=0; i<Math.min(20,found.warnings.size()); i++) diagnostics.record("Pastas selecionadas","Acesso à origem",found.warnings.get(i));
                status.setText(!found.warnings.isEmpty() ? found.warnings.get(0)
                    : library.isEmpty() ? "Adiciona uma pasta com fotografias ou vídeos para começar."
                    : getString(R.string.ready));
                // Background checks must not move the remote's focus while another button is in use.
                View focused = getCurrentFocus();
                if (focused == null || focused == parkedFocus) { if (!library.isEmpty()) playButton.requestFocus(); else addButton.requestFocus(); }
                parkedFocus = null;
                if (presenting) prepareRecoveredSources();
                else if((restartAfterScan || awaitingSource) && !stopped) { restartAfterScan=false; pendingRescan=false; if(!library.isEmpty()) startPresentation(); else updateSummary(); }
                long again = stopped || awaitingSource ? -1 : health.unanswered(found.unanswered());
                if (again > 0) { scheduleRefresh(again); if (!presenting) status.append(" A app volta a tentar sozinha."); }
                if (awaitingSource) status.setText(R.string.awaiting_source); else if (notice != null && !presenting) status.setText(notice);
                if (scanAgain) { scanAgain = false; scan(presenting); }
            });
        });
    }

    private List<MediaEntry> chosen() {
        List<MediaEntry> visible = settings.selection.visible(library, settings.roots);
        return new ArrayList<>(album == null ? visible : Albums.inside(visible, album));
    }
    private void chooseAlbum() {
        if (presenting || backupBusy) return;
        List<MediaEntry> entries = new ArrayList<>(settings.selection.visible(library, settings.roots)); List<String> roots = new ArrayList<>(settings.roots);
        worker.execute(() -> {
            List<Albums.Album> albums = Albums.of(entries, roots);
            handler.post(() -> {
                if (isDestroyed() || stopped || presenting) return;
                if (albums.size() < 2) { message("Os conteúdos da coleção estão todos na mesma pasta."); return; }
                String[] labels = new String[albums.size()];
                for (int i = 0; i < labels.length; i++) { Albums.Album each = albums.get(i);
                    labels[i] = each.name + "\n" + getResources().getQuantityString(R.plurals.contents, each.count, each.count) + (each.where.isEmpty() ? " · com todas as subpastas" : " · em " + each.where); }
                new AlertDialog.Builder(this).setTitle("Ver só uma pasta, desta vez")
                    .setItems(labels, (dialog, which) -> { awaited = 0; album = albums.get(which).key; startPresentation(); })
                    .setNegativeButton("Cancelar", null).show();
            });
        });
    }
    private void startPresentation() {
        if (library.isEmpty() || scanning && !cachedCollection || backupBusy || presenting) return;
        stopAwaiting(); health = new SessionHealth();
        List<MediaEntry> entries = chosen();
        if (entries.isEmpty()) { message(album != null ? "Esta pasta já não tem conteúdos para apresentar." : "As pastas com conteúdos estão desligadas ou os conteúdos estão escondidos. Revê o menu Pastas."); return; }
        int order = settings.order;
        sessionPosition = new SessionPosition(this, settings.resume && album == null, order);
        recoveredSlides.clear(); arranged = behind = null; leftOut.clear(); lastSight = false;
        slides = new ArrayList<>(); playback = null;
        presenting = true; savedIndex = 0; savedPosition = 0; resumePlaying = true;
        savedCompanionPosition = 0; savedFirstFinished = false; savedSecondFinished = false;
        savedVideoPhase = VideoPairPlayback.Phase.LEFT;
        int generation = ++presentationGeneration;
        int volumes=volumeGeneration;
        preparing = true; waitingForMore = recoverWhenPrepared = false;
        updateSummary(); status.setText(R.string.preparing_photos);
        int photoLayout = settings.photoLayout, layoutMode = settings.layoutMode;
        int motionMode = settings.motionMode;
        int liveMode=settings.liveMode;
        PlaybackFilter filter = settings.filter;
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        double screenRatio = (double) metrics.widthPixels / metrics.heightPixels;
        SessionPreparer.Session session = new SessionPreparer.Session(this,entries,order,photoLayout,layoutMode,motionMode,liveMode,filter,screenRatio,photoMetadata,
            () -> generation!=presentationGeneration || volumes!=volumeGeneration || Thread.currentThread().isInterrupted()).scanned(!cachedCollection);
        // Resuming needs the slide where the viewer stopped before the presentation can open.
        session.until(sessionPosition.wanted(entries)); showPreparation(session, generation);
        worker.execute(() -> prepareStep(session, generation, volumes));
    }
    /** Ordering by capture reads every date first; on a large new collection the wait must be seen to move. */
    private void showPreparation(SessionPreparer.Session session, int generation) {
        handler.postDelayed(() -> {
            if (!presenting || playback != null || generation != presentationGeneration) return;
            int all = session.toDate();
            if (all > 0) status.setText(getString(R.string.reading_dates, session.dated(), all));
            showPreparation(session, generation);
        }, 500);
    }
    /** One step on the worker, which stays free between steps for dates and content details. */
    private void prepareStep(SessionPreparer.Session session,int generation,int volumes) {
        if (generation != presentationGeneration) return;
        try {
            List<PhotoSlides.Slide> ready = session.advance(waitingForMore);
            boolean last = session.done() || volumes != volumeGeneration;
            if (last || !ready.isEmpty()) handler.post(() -> slidesReady(ready, last, generation, volumes));
            if (!last) worker.execute(() -> prepareStep(session, generation, volumes));
        } catch(RuntimeException error) {
            handler.post(() -> preparationFailed(generation));
        }
    }
    private void preparationFailed(int generation) {
        if(isDestroyed() || !presenting || generation!=presentationGeneration) return;
        diagnostics.record("Coleção","Preparação","Não foi possível preparar a apresentação.");
        if(playback!=null) { collectionReady(Collections.emptyList(),true); return; } // Keep showing what is already prepared.
        finishPreparation(); message("Não foi possível preparar a apresentação. Verifica as origens e tenta novamente.");
    }
    private void slidesReady(List<PhotoSlides.Slide> ready,boolean last,int generation,int volumes) {
        if (isDestroyed() || !presenting || generation != presentationGeneration) return;
        if (volumes != volumeGeneration) {
            // An open presentation goes on; the scan that follows a volume change brings what is missing.
            if (playback == null) invalidatePreparation(); else collectionReady(Collections.emptyList(), true);
            return;
        }
        if (playback != null) { collectionReady(ready, last); return; }
        preparing = !last;
        if (ready.isEmpty()) {
            finishPreparation();
            message("Nenhum conteúdo corresponde aos filtros. Revê Opções da apresentação → Filtros de reprodução."); return;
        }
        slides = ready; savedIndex = sessionPosition.start(ready); savedPosition = sessionPosition.moment(ready.get(savedIndex));
        if (savedPosition > 0) Toast.makeText(this, getString(R.string.resuming_video, PresentationBar.time(savedPosition)), Toast.LENGTH_SHORT).show();
        else if (savedIndex > 0) Toast.makeText(this, getString(R.string.resuming, savedIndex + 1), Toast.LENGTH_SHORT).show();
        openPresentation();
        if (last) recoverPrepared();
    }
    /** More of the collection for a presentation that is already open. */
    private void collectionReady(List<PhotoSlides.Slide> more,boolean last) {
        preparing = !last;
        if (!settings.selection.hidden.isEmpty()) more = SessionRecovery.remove(more, 0, this::hidden, false).slides; // Hidden while it was being read.
        slides.addAll(more);
        if (player != null) {
            if (!more.isEmpty()) player.addMediaItems(mediaItems(more));
            applyContinuity();
            if (waitingForMore && (last || !more.isEmpty())) {
                boolean ended = more.isEmpty() && recoveredSlides.isEmpty() && !settings.loop;
                waitingForMore = false; next();
                if (ended) message("A apresentação terminou.");
            } else updateControls();
        } else if (!stopped && (last || !more.isEmpty()) && continueAt(savedIndex, resumePlaying)) showPauseOrHide();
        if (last && presenting) recoverPrepared();
    }
    private void recoverPrepared() { if (recoverWhenPrepared) { recoverWhenPrepared = false; prepareRecoveredSources(); } }
    private List<MediaItem> mediaItems(List<PhotoSlides.Slide> from) {
        List<MediaItem> items = new ArrayList<>(from.size());
        for (PhotoSlides.Slide slide : from) items.add(mediaItem(slide.first));
        return items;
    }

    private List<PhotoSlides.Slide> prepareSlides(List<MediaEntry> entries,int order,int photoLayout,int layoutMode,int motionMode,int liveMode,double screenRatio,int generation,int volumes,PlaybackFilter filter) {
        return SessionPreparer.prepare(this,entries,order,photoLayout,layoutMode,motionMode,liveMode,filter,screenRatio,photoMetadata,
            () -> generation!=presentationGeneration || volumes!=volumeGeneration || Thread.currentThread().isInterrupted());
    }
    private void finishPreparation() {
        presenting=preparing=false; presentationGeneration++; updateSummary(); status.setText(R.string.ready); playButton.requestFocus();
        if(pendingRescan) { pendingRescan=false; scan(); }
    }
    private void previewFilters() {
        if(presenting || backupBusy) return;
        int token=++previewGeneration,volumes=volumeGeneration;
        SettingsBackup.Data configuration=settings.snapshot(); List<MediaEntry> entries=new ArrayList<>(settings.selection.visible(library,settings.roots));
        boolean provisional=scanning || bootstrapping;
        filterProgress=new AlertDialog.Builder(this).setTitle("Prévia dos filtros").setMessage("A contar conteúdos e verificar metadados…")
            .setNegativeButton("Cancelar",(d,w)->previewGeneration++).create();
        filterProgress.setOnCancelListener(d->previewGeneration++); filterProgress.show(); AlertDialog progress=filterProgress;
        worker.execute(()-> {
            try {
                SessionPreparer.Result result=SessionPreparer.analyze(this,entries,configuration.order,configuration.photoLayout,configuration.layoutMode,configuration.motionMode,configuration.liveMode,configuration.filter,16d/9,photoMetadata,
                    ()->token!=previewGeneration || volumes!=volumeGeneration || isDestroyed() || Thread.currentThread().isInterrupted(),false);
                handler.post(()-> {
                    if(isDestroyed() || token!=previewGeneration) return;
                    progress.dismiss(); filterProgress=null;
                    if(volumes!=volumeGeneration) { message("O armazenamento mudou. Atualiza a coleção e volta a abrir a prévia."); return; }
                    new AlertDialog.Builder(this).setTitle("Prévia dos filtros").setMessage((provisional?"Coleção ainda em verificação; contagem provisória.\n\n":"")+result.preview.describe()).setPositiveButton("Fechar",null).show();
                });
            } catch(RuntimeException error) {
                handler.post(()-> { if(!isDestroyed() && token==previewGeneration) { progress.dismiss(); filterProgress=null; message("Não foi possível concluir a prévia. Verifica as origens e tenta novamente."); } });
            }
        });
    }
    private void invalidatePreparation() {
        if(isDestroyed()) return;
        presenting=preparing=false; presentationGeneration++; restartAfterScan=true; pendingRescan=true;
        updateSummary(); status.setText(R.string.searching);
        handler.removeCallbacks(rescanStorage); handler.postDelayed(rescanStorage,1000);
    }

    private void prepareRecoveredSources() {
        pendingRescan=false;
        if(preparing) { recoverWhenPrepared=true; return; } // What is still being read is not new.
        Set<String> existing=new HashSet<>();
        for (PhotoSlides.Slide slide : slides) { existing.add(slide.first.uri); if(slide.paired()) existing.add(slide.second.uri); }
        for (PhotoSlides.Slide slide : recoveredSlides) { existing.add(slide.first.uri); if(slide.paired()) existing.add(slide.second.uri); }
        if(completeLook) dropDeleted();
        // Association needs the complete collection, including companions already in the session.
        List<MediaEntry> collection=chosen();
        List<MediaEntry> added=new ArrayList<>(); for(MediaEntry entry:collection) if(!existing.contains(entry.uri) && !health.hopeless(entry) && !leftOut.contains(version(entry))) added.add(entry);
        if(added.isEmpty()) return;
        int generation=presentationGeneration, volumes=volumeGeneration, order=settings.order, photoLayout=settings.photoLayout, layout=settings.layoutMode, motion=settings.motionMode;
        PlaybackFilter filter=settings.filter;
        int liveMode=settings.liveMode;
        android.util.DisplayMetrics display=getResources().getDisplayMetrics(); double ratio=(double)display.widthPixels/display.heightPixels;
        worker.execute(() -> {
            List<PhotoSlides.Slide> prepared=prepareSlides(collection,order,photoLayout,layout,motion,liveMode,ratio,generation,volumes,filter);
            handler.post(() -> {
                if(!presenting || isDestroyed() || generation!=presentationGeneration || volumes!=volumeGeneration) return;
                Set<String> chosen=new HashSet<>(); for(PhotoSlides.Slide slide:prepared) { chosen.add(slide.first.uri); if(slide.paired()) chosen.add(slide.second.uri); }
                for(MediaEntry entry:added) if(!chosen.contains(entry.uri)) leftOut.add(version(entry));
                List<PhotoSlides.Slide> known=new ArrayList<>(slides); known.addAll(recoveredSlides);
                recoveredSlides.addAll(SessionRecovery.remove(SessionRecovery.onlyNew(prepared,known),0,this::unwanted,false).slides);
                if(order!=CollectionOrder.RANDOM && !recoveredSlides.isEmpty()) arranged=prepared;
                if(player!=null && videoPair==null && !recoveredSlides.isEmpty()) player.setRepeatMode(Player.REPEAT_MODE_OFF);
            });
        });
    }

    /** What was deleted since the session began leaves it quietly, instead of failing file by file. The current one stays. */
    private void dropDeleted() {
        if(currentSlide()==null) return;
        if(transitionBusy) { handler.postDelayed(()-> { if(completeLook) dropDeleted(); },500); return; } // It holds the number of its target.
        java.util.function.Predicate<MediaEntry> gone=SessionRecovery.deleted(library,settings.roots);
        int current=player.getCurrentMediaItemIndex(); PhotoSlides.Slide shown=slides.get(current);
        lastSight=gone.test(shown.first) || shown.paired() && gone.test(shown.second);
        List<PhotoSlides.Slide> before=slides.subList(0,current),after=slides.subList(current+1,slides.size());
        List<PhotoSlides.Slide> earlier=SessionRecovery.remove(before,0,gone,false).slides,later=SessionRecovery.remove(after,0,gone,false).slides;
        boolean changed=!earlier.equals(before) || !later.equals(after);
        // One change on each side of the current one, however many files were deleted.
        if(!later.equals(after)) player.replaceMediaItems(current+1,slides.size(),mediaItems(later));
        if(!earlier.equals(before)) player.replaceMediaItems(0,current,mediaItems(earlier));
        if(changed) { List<PhotoSlides.Slide> left=new ArrayList<>(earlier); left.add(shown); left.addAll(later); slides=left; }
        List<PhotoSlides.Slide> waiting=SessionRecovery.remove(recoveredSlides,0,gone,false).slides; recoveredSlides.clear(); recoveredSlides.addAll(waiting);
        if(arranged!=null) arranged=SessionRecovery.remove(arranged,0,gone,false).slides;
        if(behind!=null) behind=SessionRecovery.remove(behind,0,gone,false).slides;
        if(changed) { applyContinuity(); updateControls(); }
    }

    private static String version(MediaEntry entry) { return entry.uri+"\n"+entry.modified; }

    private void openPresentation() {
        playback = new FrameLayout(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent event) {
                return handlePresentationKey(event) || super.dispatchKeyEvent(event);
            }
        };
        playback.setBackgroundColor(Color.BLACK);
        stage = new FrameLayout(this); playback.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        getWindow().setColorMode(android.content.pm.ActivityInfo.COLOR_MODE_HDR);
        playback.setFocusable(true); playback.setFocusableInTouchMode(true);
        playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setKeepContentOnPlayerReset(true);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        stage.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
        companionView = new PlayerView(this); companionView.setUseController(false);
        companionView.setKeepContentOnPlayerReset(true);
        companionView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        companionView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        companionView.setVisibility(View.GONE);
        stage.addView(companionView, new FrameLayout.LayoutParams(-1, -1));
        cover = new PresentationCover(this, handler);
        stage.addView(cover.layer, new FrameLayout.LayoutParams(-1, -1));
        overlay = new ScreenInfo(this, settings.screenInfo, worker, photoMetadata::readCapture);
        stage.addView(overlay.view);
        controls = new PresentationBar(this, new PresentationBar.Actions() {
            @Override public void previous() { keepControls(); MainActivity.this.previous(); }
            @Override public void playPause() { keepControls(); requestPlaying(!playIntent); }
            @Override public void next() { keepControls(); MainActivity.this.next(); }
            @Override public void seek(int direction, long held, long now) { keepControls(); seekBy(direction, held, now); }
            @Override public void info() { showContentInfo(); }
            @Override public void music() { musicControls(); }
        }, settings.music);
        playback.addView(controls, new FrameLayout.LayoutParams(-1, dp(PresentationBar.HEIGHT), Gravity.BOTTOM));
        playback.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) layoutPhotos();
        });
        playback.setOnClickListener(v -> showControls());
        setContentView(playback); keepAwake(true);
        if (!stopped) createPlayer();
        showPauseOrHide(); scheduleRest(); scheduleRefresh(health.looked());
    }
    @Override public void onUserInteraction() { super.onUserInteraction(); notice = null; if (presenting) scheduleRest(); else stopAwaiting(); }
    /** Paused, the screen may rest: the same picture for hours wears the panel out. */
    private void keepAwake(boolean on) {
        int flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if (((getWindow().getAttributes().flags & flag) != 0) == on) return;
        if (on) getWindow().addFlags(flag); else getWindow().clearFlags(flag);
    }
    private void scheduleRefresh(long delay) {
        if (delay < 0) return;
        handler.removeCallbacks(refresh); handler.postDelayed(refresh, delay);
    }
    /** New photographs, and those that were away for a while, join a presentation that may be open for days. */
    private void refreshSources() {
        if (stopped) return;
        if (!presenting && !awaitingSource) { // A folder gave no answer. Nothing moves under an open menu.
            if (hasWindowFocus()) scan(); else scheduleRefresh(SessionHealth.FIRST);
            return;
        }
        if (awaitingSource) {
            if (++awaited > LONGEST_WAIT) { stopAwaiting(); return; }
            scheduleRefresh(SessionHealth.FIRST);
        } else { if (!health.missed()) awaited = 0; scheduleRefresh(health.looked()); }
        scan(presenting);
    }
    private void awaitSource() {
        endPresentation(); awaitingSource = true; keepAwake(true);
        status.setText(R.string.awaiting_source); scheduleRefresh(SessionHealth.FIRST);
    }
    private void stopAwaiting() {
        if (!awaitingSource) return;
        awaitingSource = false; handler.removeCallbacks(refresh); keepAwake(false); status.setText(R.string.ready);
    }
    /** away: unreachable or without an answer, as when a network folder fails, rather than a file this box cannot show. */
    private void unplayable(MediaEntry entry, boolean away) {
        if (entry == null) return;
        health.failed(entry.uri, away); scheduleRefresh(health.early());
    }
    private void scheduleRest() {
        handler.removeCallbacks(rest); resting = false;
        if (presenting && playback != null && settings.stopHours > 0) handler.postDelayed(rest, settings.stopHours * 3_600_000L);
    }
    private void restDue() {
        if (!presenting) return;
        PhotoSlides.Slide slide = currentSlide(); resting = true;
        if (slide == null || slide.first.isPhoto() || !playIntent) restNow();
    }
    private void restNow() {
        if (!presenting || !resting) return;
        endPresentation(); notice = getString(R.string.stopped_by_itself, SettingsBackup.stopLabel(settings.stopHours).toLowerCase(Locale.ROOT)); status.setText(notice);
    }
    /** A paused presentation never looks like a frozen picture: its controls stay in sight. */
    private void showPauseOrHide() { if (player != null && !playIntent) showControls(); else hidePresentationControls(); }

    private void hidePresentationControls() {
        handler.removeCallbacks(hideControls); handler.removeCallbacks(controlsTick);
        if(controls!=null && controls.shown()) { controls.setVisibility(View.GONE); layoutStage(); }
        if(presenting && playback!=null && !infoBusy) playback.requestFocus();
    }
    /** The picture and the bar change place in the same frame. */
    private void layoutStage() {
        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(-1,-1);
        params.bottomMargin=controls.shown()?dp(PresentationBar.HEIGHT):0; stage.setLayoutParams(params); layoutPhotos();
    }
    private void showControls() {
        if(controls==null) return;
        if(!controls.shown()) { controls.setVisibility(View.VISIBLE); layoutStage(); controls.focusPlay(); }
        updateControls(); keepControls();
    }
    private void keepControls() {
        if(controls==null || !controls.shown()) return;
        handler.removeCallbacks(hideControls);
        if(infoBusy?!infoResumeIntent:!playIntent) return; // Paused: the controls wait for the viewer.
        int delay=5000;
        android.view.accessibility.AccessibilityManager access=getSystemService(android.view.accessibility.AccessibilityManager.class);
        if(Build.VERSION.SDK_INT>=29 && access!=null) delay=access.getRecommendedTimeoutMillis(delay,android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS);
        handler.postDelayed(hideControls,delay);
    }
    private boolean singleVideo(PhotoSlides.Slide slide) { return slide!=null && !slide.paired() && !slide.first.isPhoto(); }
    private String position() {
        int number=player.getCurrentMediaItemIndex()+1;
        return preparing?getString(R.string.item_position_preparing,number):getString(R.string.item_position,number,player.getMediaItemCount());
    }
    private void updateControls() {
        handler.removeCallbacks(controlsTick);
        PhotoSlides.Slide slide=currentSlide();
        if(controls==null || !controls.shown() || slide==null) return;
        boolean timed=singleVideo(slide) && player.isCurrentMediaItemSeekable();
        controls.state(slide.first.name+(slide.paired()?"  ·  "+slide.second.name:""),position(),
            playIntent,timed,player.getCurrentPosition(),player.getDuration());
        if(timed) handler.postDelayed(controlsTick,500);
    }
    private void seekBy(int direction,long held,long now) {
        if(player==null || !singleVideo(currentSlide()) || !player.isCurrentMediaItemSeekable()) return;
        long duration=player.getDuration(),step=seekPace.step(held,now,duration); if(step==0) return;
        long target=Math.max(0,player.getCurrentPosition()+direction*step);
        player.seekTo(duration>0?Math.min(target,Math.max(0,duration-500)):target); updateControls();
    }

    private MediaItem mediaItem(MediaEntry entry) {
        return MediaPlayers.item(entry,settings.seconds);
    }

    private ExoPlayer newPlayer() {
        return MediaPlayers.create(this,settings.photoLayout,settings.qualityMode,settings.crop);
    }

    private void createPlayer() {
        player = newPlayer();
        // syncPlayback asks for the audio focus only when the current item will really be heard.
        mainHasFocus = false; player.setAudioAttributes(MediaPlayers.audio(), false);
        player.setHandleAudioBecomingNoisy(true);
        MediaPlayers.bind(playerView,player); player.setVolume(settings.muted ? 0 : 1);
        playIntent = resumePlaying;
        // playIntent keeps the user's choice apart from the temporary pause while a second photo loads.
        player.setRepeatMode(Player.REPEAT_MODE_OFF);
        player.setPauseAtEndOfMediaItems(true);
        player.setMediaItems(mediaItems(slides), Math.min(savedIndex, slides.size() - 1), savedPosition);
        ExoPlayer source = player;
        player.addListener(new Player.Listener() {
            @Override public void onMediaItemTransition(MediaItem item, int reason) {
                if (player != source) return;
                if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
                        (videoPair!=null && videoPair.phase()==VideoPairPlayback.Phase.RIGHT || slides.size()==1 && !slides.get(0).paired())) {
                    if(resting && videoPair==null) { handler.post(MainActivity.this::restNow); return; }
                    firstFinished=false; syncPlayback(); refreshTimeouts(); return;
                }
                mainDeadline.reset();
                updateCompanion(false); updateCaption();
                if(lastSight) handler.post(()-> { if(completeLook) dropDeleted(); });
                if(resting) handler.post(MainActivity.this::restNow);
            }
            @Override public void onPlaybackStateChanged(int state) {
                if (player != source) return;
                if (state == Player.STATE_ENDED) {
                    firstFinished = true;
                    if (videoPair != null) videoEnded(true);
                }
                syncPlayback(); scheduleAdvance(); refreshTimeouts();
                revealPresentation();
            }
            @Override public void onTracksChanged(Tracks tracks) {
                PhotoSlides.Slide slide=currentSlide();
                if(player!=source || slide==null || slide.first.isPhoto()) return;
                if(MediaPlayers.noPicture(tracks)) handler.post(()-> {
                    if(player==source && slide==currentSlide()) { unplayable(slide.first,false); skipFailed(noDecoder(tracks)); }
                });
                else reportSilentAudio(slide.first,tracks);
            }
            @Override public void onRenderedFirstFrame() { if (source == player) { firstFrameReady = true; revealPresentation(); } }
            @Override public void onVideoSizeChanged(VideoSize size) {
                if (player == source) confirmVideoSize(true, size);
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
                if (player != source || reason != Player.DISCONTINUITY_REASON_SEEK
                        || oldPosition.mediaItemIndex != newPosition.mediaItemIndex) return;
                if (videoPair != null) return; // Preview restarts must not rewind the audible side.
                firstFinished = false; secondFinished = false;
                if (companion != null) {
                    long duration = companion.getDuration();
                    secondFinished = duration != C.TIME_UNSET && duration > 0 && newPosition.positionMs >= duration;
                    companion.seekTo(secondFinished ? duration : newPosition.positionMs);
                }
                syncPlayback(); refreshTimeouts();
            }
            @Override public void onPlayWhenReadyChanged(boolean ready, int reason) {
                if (player != source) return;
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    firstFinished = true;
                    if (videoPair != null) videoEnded(true);
                    scheduleAdvance();
                } else if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) { playIntent = ready; if (!ready) showControls(); }
                syncPlayback(); refreshTimeouts();
            }
            @Override public void onPlayerError(PlaybackException error) {
                PhotoSlides.Slide failedSlide=currentSlide();
                handler.post(() -> {
                    if (player == source && failedSlide==currentSlide()) {
                        PhotoSlides.Slide slide = currentSlide();
                        diagnostics.playback(slide == null ? "Conteúdo" : slide.first.name,error);
                        if (slide != null) unplayable(slide.first,MediaPlayers.away(error));
                        skipFailed("Não foi possível reproduzir este ficheiro.");
                    }
                });
            }
        });
        updateCompanion(true); player.prepare(); syncPlayback(); updateCaption();
        handler.removeCallbacks(remember); handler.postDelayed(remember, 60_000);
    }

    private void setMainPlaying(boolean playing) {
        if (player != null) player.setPlayWhenReady(playing);
    }

    private void requestPlaying(boolean ready) {
        playIntent = ready; syncPlayback(); refreshTimeouts(); scheduleAdvance(); updateControls(); keepControls();
    }

    private void syncPlayback() {
        if (player == null) return;
        keepAwake(playIntent);
        if (pairChanging || transitionBusy) { setMainPlaying(false); if (companion != null) companion.setPlayWhenReady(false); return; }
        boolean peerBuffering = companion != null && companion.getPlaybackState() == Player.STATE_BUFFERING;
        boolean mainBuffering = player.getPlaybackState() == Player.STATE_BUFFERING;
        boolean rightTurn = videoPair != null && videoPair.phase() == VideoPairPlayback.Phase.RIGHT;
        boolean complete = videoPair != null && videoPair.phase() == VideoPairPlayback.Phase.COMPLETE;
        boolean run = playIntent && !companionLoading && !complete;
        player.setVolume(settings.muted || rightTurn || complete ? 0 : 1);
        PhotoSlides.Slide audible = currentSlide();
        boolean mainFocus = !rightTurn && !complete && audible != null && PlaybackContinuity.needsAudioFocus(audible.first, settings.muted);
        boolean peerAudible = companion != null && !settings.muted && rightTurn && !secondFinished;
        if (settings.music) {
            // With background music the app borrows the sound itself, only while a video is heard.
            if (!mainFocus && !peerAudible) sound.give();
            else if (run && !sound.take()) { playIntent = run = false; handler.post(() -> { if (presenting && !playIntent) showControls(); }); }
            run &= !sound.waiting(); mainFocus = false;
        }
        if (mainFocus != mainHasFocus) {
            mainHasFocus = mainFocus;
            player.setAudioAttributes(MediaPlayers.audio(), mainFocus);
        }
        setMainPlaying(run && !firstFinished && (videoPair != null || !peerBuffering));
        if (companion != null) {
            companion.setVolume(peerAudible ? 1 : 0);
            boolean peerFocus = peerAudible && !settings.music;
            if (peerFocus != companionHasFocus) {
                companionHasFocus = peerFocus;
                companion.setAudioAttributes(MediaPlayers.audio(), peerFocus);
            }
            companion.setPlayWhenReady(run && !secondFinished && (videoPair != null || !mainBuffering));
        }
    }

    private void refreshTimeouts() {
        handler.removeCallbacks(timeout); handler.removeCallbacks(companionTimeout);
        boolean active=playIntent && player!=null && !stopped;
        long now=SystemClock.elapsedRealtime();
        long main=mainDeadline.remaining(now,player!=null && !firstFinished && player.getPlaybackState()==Player.STATE_BUFFERING,active,30000);
        long peer=peerDeadline.remaining(now,companion!=null && (companionLoading || companion.getPlaybackState()==Player.STATE_BUFFERING),active,30000);
        if(main>=0) handler.postDelayed(timeout,main);
        if(peer>=0) handler.postDelayed(companionTimeout,peer);
    }

    private void scheduleAdvance() {
        PhotoSlides.Slide slide = currentSlide();
        boolean finished = videoPair != null ? videoPair.phase() == VideoPairPlayback.Phase.COMPLETE : firstFinished;
        if (slide == null || !finished || !playIntent) return;
        ExoPlayer source = player;
        handler.post(() -> {
            if (source != player || slide != currentSlide() || !playIntent) return;
            if (videoPair != null ? videoPair.phase() == VideoPairPlayback.Phase.COMPLETE : firstFinished) {
                boolean last = player.getCurrentMediaItemIndex() == slides.size() - 1 && recoveredSlides.isEmpty() && !settings.loop && !preparing;
                next();
                if (last) message("A apresentação terminou.");
            }
        });
    }

    private void videoEnded(boolean left) {
        if (videoPair == null || (left ? leftEndQueued : rightEndQueued)) return;
        if (left) leftEndQueued = true; else rightEndQueued = true;
        VideoPairPlayback phase = videoPair;
        ExoPlayer mainSource = player, peerSource = companion;
        handler.post(() -> {
            if (phase != videoPair || mainSource != player || peerSource != companion || companion == null) return;
            VideoPairPlayback.Action action = phase.ended(left);
            if (action == VideoPairPlayback.Action.RESTART_LEFT || action == VideoPairPlayback.Action.RESTART_RIGHT) {
                // A muted preview restarting must not pause or rewind the audible original.
                if (left) {
                    firstFinished = false; player.seekTo(player.getCurrentMediaItemIndex(), 0); leftEndQueued = false;
                } else {
                    secondFinished = false; companion.seekTo(0); rightEndQueued = false;
                }
                syncPlayback(); refreshTimeouts(); return;
            }
            pairChanging = true;
            setMainPlaying(false); companion.setPlayWhenReady(false);
            player.setVolume(0); companion.setVolume(0);
            try {
                if (action == VideoPairPlayback.Action.START_RIGHT) {
                    firstFinished = false; secondFinished = false;
                    companion.setRepeatMode(Player.REPEAT_MODE_OFF);
                    player.setPauseAtEndOfMediaItems(false);
                    player.setRepeatMode(Player.REPEAT_MODE_ONE);
                    player.seekTo(player.getCurrentMediaItemIndex(), 0); companion.seekTo(0);
                }
            } finally {
                pairChanging = false; leftEndQueued = false; rightEndQueued = false;
            }
            syncPlayback(); refreshTimeouts(); scheduleAdvance();
        });
    }

    private PhotoSlides.Slide currentSlide() {
        if (player == null) return null;
        int index = player.getCurrentMediaItemIndex();
        return index >= 0 && index < slides.size() ? slides.get(index) : null;
    }

    private void releaseCompanion() {
        peerDeadline.reset();
        handler.removeCallbacks(companionTimeout); companionLoading = false;
        companionHasFocus = false;
        if (companion != null) {
            MediaPlayers.bind(companionView,null); companion.release(); companion = null;
        }
        if (companionView != null) companionView.setVisibility(View.GONE);
    }

    private void updateCompanion(boolean restoring) {
        releaseCompanion();
        videoPair = null; leftEndQueued = false; rightEndQueued = false;
        firstFinished = restoring && savedFirstFinished;
        secondFinished = restoring && savedSecondFinished;
        PhotoSlides.Slide slide = currentSlide();
        if (slide == null) return;
        applyContinuity();
        firstDisplayRatio = slide.firstRatio; secondDisplayRatio = slide.secondRatio;
        firstSizeConfirmed = false; secondSizeConfirmed = false; geometryLocked = false;
        firstFrameReady = false; secondFrameReady = false;
        if (!slide.paired()) { layoutPhotos(); syncPlayback(); return; }
        if (!slide.first.isPhoto()) videoPair = new VideoPairPlayback(restoring ? savedVideoPhase : VideoPairPlayback.Phase.LEFT);
        if(videoPair!=null && videoPair.phase()==VideoPairPlayback.Phase.RIGHT) {
            player.setPauseAtEndOfMediaItems(false); player.setRepeatMode(Player.REPEAT_MODE_ONE);
        }
        companionLoading = true; setMainPlaying(false);
        companion = newPlayer();
        ExoPlayer source = companion;
        source.setHandleAudioBecomingNoisy(true);
        MediaPlayers.bind(companionView,source); companionView.setVisibility(View.VISIBLE);
        source.setVolume(0);
        source.setRepeatMode(videoPair != null && videoPair.phase() == VideoPairPlayback.Phase.LEFT ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        MediaItem secondItem = mediaItem(slide.second);
        if (slide.second.isPhoto()) secondItem = secondItem.buildUpon().setImageDurationMs(settings.seconds * 1000L + 60_000).build();
        source.setMediaItem(secondItem, restoring ? savedCompanionPosition : 0);
        source.addListener(new Player.Listener() {
            @Override public void onTracksChanged(Tracks tracks) {
                if(source!=companion || slide!=currentSlide() || slide.second.isPhoto()) return;
                if(MediaPlayers.noPicture(tracks)) handler.post(()-> {
                    if(source==companion && slide==currentSlide()) { unplayable(slide.second,false); dropCompanion(noDecoder(tracks)); }
                });
                else reportSilentAudio(slide.second,tracks);
            }
            @Override public void onRenderedFirstFrame() {
                if (source == companion && slide == currentSlide()) { secondFrameReady = true; revealPresentation(); }
            }
            @Override public void onVideoSizeChanged(VideoSize size) {
                if (source == companion && slide == currentSlide()) confirmVideoSize(false, size);
            }
            @Override public void onPlaybackStateChanged(int state) {
                if (source != companion || slide != currentSlide()) return;
                if (state == Player.STATE_READY && companionLoading) {
                    handler.removeCallbacks(companionTimeout); companionLoading = false;
                }
                if (state == Player.STATE_ENDED) {
                    secondFinished = true; companionLoading = false;
                    if (videoPair != null) videoEnded(false);
                }
                syncPlayback(); scheduleAdvance(); refreshTimeouts();
                revealPresentation();
            }
            @Override public void onPlayerError(PlaybackException error) {
                handler.post(() -> {
                    if (source == companion && slide == currentSlide()) {
                        diagnostics.playback(slide.second.name,error); unplayable(slide.second,MediaPlayers.away(error));
                        dropCompanion("Não foi possível reproduzir o par neste equipamento.");
                    }
                });
            }
            @Override public void onPlayWhenReadyChanged(boolean ready, int reason) {
                if (source != companion) return;
                if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                        && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    playIntent = ready; syncPlayback(); refreshTimeouts(); if (!ready) showControls();
                }
            }
        });
        layoutPhotos(); source.prepare(); refreshTimeouts();
    }

    /** The player repeats by itself only when the next round is the same list, already complete. */
    private void applyContinuity() {
        if(player==null || videoPair!=null && videoPair.phase()!=VideoPairPlayback.Phase.LEFT) return;
        boolean boundary=PlaybackContinuity.needsBoundaryPause(slides);
        boolean same=settings.loop && !preparing && recoveredSlides.isEmpty() && arranged==null && (settings.order!=CollectionOrder.RANDOM || slides.size()==1);
        player.setRepeatMode(!boundary && same?Player.REPEAT_MODE_ALL:Player.REPEAT_MODE_OFF);
        player.setPauseAtEndOfMediaItems(boundary);
    }

    private boolean imageReady(PlayerView view) {
        View image = view.findViewById(androidx.media3.ui.R.id.exo_image);
        return image instanceof ImageView && image.getVisibility() == View.VISIBLE && ((ImageView)image).getDrawable() != null;
    }

    private static String noDecoder(Tracks tracks) {
        return "Este equipamento não tem descodificador para o vídeo ("+MediaPlayers.sampleMime(tracks,C.TRACK_TYPE_VIDEO)+").";
    }
    private void reportSilentAudio(MediaEntry entry,Tracks tracks) {
        if(!settings.muted && MediaPlayers.undecodable(tracks,C.TRACK_TYPE_AUDIO)) diagnostics.record(entry.name,"Áudio não suportado",
            "O vídeo é apresentado sem som: falta um descodificador para "+MediaPlayers.sampleMime(tracks,C.TRACK_TYPE_AUDIO)+".");
    }
    private static boolean settled(ExoPlayer source) {
        return source==null || source.getPlaybackState()==Player.STATE_READY || source.getPlaybackState()==Player.STATE_ENDED;
    }

    private void revealPresentation() {
        handler.removeCallbacks(reveal);
        if (cover == null || !cover.visible() || transitionBusy || player == null) return;
        PhotoSlides.Slide slide = currentSlide();
        if (slide == null) return;
        boolean left = slide.first.isPhoto() ? imageReady(playerView) && player.getPlaybackState() == Player.STATE_READY : firstFrameReady;
        boolean right = !slide.paired() || companion != null && (slide.second.isPhoto()
            ? imageReady(companionView) && companion.getPlaybackState() == Player.STATE_READY : secondFrameReady);
        long now = SystemClock.elapsedRealtime();
        if (!settled(player) || !settled(companion)) coverSettled = 0; else if (coverSettled == 0) coverSettled = now;
        // A file without video frames never reports one: do not leave the previous picture on screen.
        if (left && right || coverSettled > 0 && now - coverSettled >= 3000) { coverSettled = 0; cover.clear(); }
        else handler.postDelayed(reveal, 100);
    }

    private boolean hdr(ExoPlayer source) {
        Format format = source == null ? null : source.getVideoFormat();
        if(format!=null && ("video/dolby-vision".equals(format.sampleMimeType) || format.codecs!=null &&
                (format.codecs.startsWith("dvhe") || format.codecs.startsWith("dvh1") || format.codecs.startsWith("dvav") || format.codecs.startsWith("dva1")))) return true;
        ColorInfo color = format == null ? null : format.colorInfo;
        return color != null && (color.colorTransfer == C.COLOR_TRANSFER_ST2084 || color.colorTransfer == C.COLOR_TRANSFER_HLG);
    }

    private void transitionTo(int target) { transitionTo(target, null); }
    /** round, when present, replaces the whole list; target is then its first slide, or the last when going back. */
    private void transitionTo(int target, List<PhotoSlides.Slide> round) {
        mainDeadline.reset(); waitingForMore = false;
        if (transitionBusy || player == null) return;
        coverSettled = 0;
        ExoPlayer source = player;
        PhotoSlides.Slide oldSlide = currentSlide();
        transitionBusy = true; syncPlayback();
        Runnable change = () -> {
            if (player != source || !presenting || stopped) { transitionBusy = false; return; }
            transitionBusy = false;
            if (round != null) {
                behind = target == 0 && settings.order == CollectionOrder.RANDOM ? slides : null;
                slides = round; arranged = null; player.setMediaItems(mediaItems(round), target, 0);
            }
            else {
                if (target == player.getCurrentMediaItemIndex()) updateCompanion(false);
                player.seekTo(target, 0);
            }
            syncPlayback(); revealPresentation();
        };
        if (cover != null && oldSlide != null && !hdr(player) && !hdr(companion))
            cover.prepare(playerView, oldSlide.first.isPhoto() || MediaPlayers.showsFrames(playerView), companion == null ? null : companionView,
                oldSlide.second == null || oldSlide.second.isPhoto() || MediaPlayers.showsFrames(companionView), change);
        else change.run();
    }

    private void confirmVideoSize(boolean first, VideoSize size) {
        double ratio = PhotoSlides.displayedRatio(size.width, size.height, size.pixelWidthHeightRatio);
        if (ratio <= 0 || geometryLocked) return;
        PhotoSlides.Slide slide = currentSlide();
        if (slide == null || slide.first.isPhoto()) return;
        if (first) { firstDisplayRatio = ratio; firstSizeConfirmed = true; }
        else { secondDisplayRatio = ratio; secondSizeConfirmed = true; }
        if (slide.paired() && ratio >= 1) {
            handler.post(() -> { if (slide == currentSlide()) dropCompanion("O leitor identificou um vídeo horizontal."); });
            return;
        }
        if (!slide.paired() || firstSizeConfirmed && secondSizeConfirmed) {
            if (slide.paired() && settings.layoutMode == PhotoSlides.AUTOMATIC && playback.getHeight() > 0
                    && !PhotoSlides.comfortable(firstDisplayRatio, secondDisplayRatio, (double)playback.getWidth() / playback.getHeight())) {
                handler.post(() -> { if (slide == currentSlide()) dropCompanion("O formato fica mais legível individualmente."); });
                return;
            }
            layoutPhotos(); geometryLocked = slide.paired();
        }
    }

    private void layoutPhotos() {
        PhotoSlides.Slide slide = currentSlide();
        if (slide == null || playback == null) return;
        boolean pair = slide.paired() && companion != null;
        boolean whole = slide.first.isPhoto() ? settings.photoLayout != PhotoSlides.PHOTO_ONE
            : settings.layoutMode != PhotoSlides.INDIVIDUAL && slide.firstRatio > 0 && slide.firstRatio < 1;
        playerView.setResizeMode(pair || whole || !settings.crop ? AspectRatioFrameLayout.RESIZE_MODE_FIT : AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        int width = playback.getWidth(), height = playback.getHeight() - (controls != null && controls.shown() ? dp(PresentationBar.HEIGHT) : 0);
        if (pair && width > 0 && height > 0) {
            int[] fit = PhotoSlides.fit(width, height, firstDisplayRatio, secondDisplayRatio);
            DreamPlayback.place(playerView, fit[2], fit[3], fit[0], fit[1]);
            DreamPlayback.place(companionView, fit[6], fit[7], fit[4], fit[5]);
        } else DreamPlayback.place(playerView, -1, -1, 0, 0);
    }

    private void dropCompanion(String reason) {
        dropCompanion(reason,false);
    }
    private void dropCompanion(String reason,boolean mainFailed) {
        PhotoSlides.Slide slide = currentSlide();
        if (slide == null || !slide.paired()) return;
        diagnostics.record(slide.first.name+" / "+slide.second.name,"Apresentação individual",reason);
        if(!slide.first.isPhoto()) {
            int index=player.getCurrentMediaItemIndex(); boolean playing=playIntent;
            VideoPairPlayback.Phase phase=videoPair==null?VideoPairPlayback.Phase.LEFT:videoPair.phase();
            long position=phase==VideoPairPlayback.Phase.RIGHT?(mainFailed && companion!=null?companion.getCurrentPosition():0):mainFailed?0:player.getCurrentPosition();
            List<PhotoSlides.Slide> singles=DreamProgression.singles(slide,phase);
            releasePlayer(); slides.remove(index); slides.addAll(index,singles);
            savedIndex=index; savedPosition=position; savedCompanionPosition=0; savedFirstFinished=savedSecondFinished=false;
            savedVideoPhase=VideoPairPlayback.Phase.LEFT; resumePlaying=playing; createPlayer();
            Toast.makeText(this,reason+" A continuar individualmente com os vídeos por completar.",Toast.LENGTH_SHORT).show(); return;
        }
        slides.set(player.getCurrentMediaItemIndex(), new PhotoSlides.Slide(slide.first, slide.firstRatio));
        videoPair = null;
        releaseCompanion(); layoutPhotos(); syncPlayback(); updateCaption(); scheduleAdvance(); refreshTimeouts();
        revealPresentation();
        Toast.makeText(this, reason + " A manter a outra fotografia.", Toast.LENGTH_SHORT).show();
    }

    private void updateCaption() {
        if (player == null || controls == null || player.getCurrentMediaItem() == null) return;
        PhotoSlides.Slide slide = currentSlide();
        if (overlay != null) overlay.slide(slide);
        if (sessionPosition != null) sessionPosition.save(slide);
        updateControls();
    }

    private void skipFailed(String reason) {
        if (player == null || !presenting || stopped) return;
        handler.removeCallbacks(timeout);
        int index = player.getCurrentMediaItemIndex();
        MediaItem failed = player.getCurrentMediaItem();
        if (failed == null) return;
        PhotoSlides.Slide slide = currentSlide();
        diagnostics.record(slide == null ? "Conteúdo" : slide.first.name,"Elemento ignorado",reason);
        if (slide != null && !slide.paired() && slide.first.motionVideo && settings.motionMode == MotionPhotos.VIDEO
                && settings.filter.mayAccept(new MediaEntry(slide.first.uri,slide.first.name,slide.first.mime,slide.first.modified,slide.first.size))
                && !settings.filter.needsRatio(new MediaEntry(slide.first.uri,slide.first.name,slide.first.mime,slide.first.modified,slide.first.size))) {
            MediaEntry still = new MediaEntry(slide.first.uri,slide.first.name,slide.first.mime,slide.first.modified,slide.first.size);
            slides.set(index,new PhotoSlides.Slide(still,slide.firstRatio));
            player.replaceMediaItem(index,mediaItem(still)); player.seekTo(index,0); player.prepare(); updateCompanion(false); updateCaption(); return;
        }
        if (slide != null && slide.paired()) {
            if (!slide.first.isPhoto()) {
                dropCompanion("Não foi possível reproduzir o par neste equipamento.",true); return;
            }
            slides.set(index, new PhotoSlides.Slide(slide.second, slide.secondRatio));
            releaseCompanion(); player.replaceMediaItem(index, mediaItem(slide.second));
            player.seekTo(index, 0); player.prepare(); updateCompanion(false); updateCaption(); return;
        }
        boolean playing=playIntent;
        releasePlayer(); slides.remove(index);
        if(!recoveredSlides.isEmpty()) { slides.addAll(recoveredSlides); recoveredSlides.clear(); }
        if (continueAt(index, playing)) {
            // Only the latest notice: many files failing in a row would leave a long queue of old ones.
            if (skipped != null) skipped.cancel();
            skipped = Toast.makeText(this, reason + " A passar ao seguinte.", Toast.LENGTH_SHORT); skipped.show();
        }
    }
    /** Opens a player at this slide, waiting for the collection when it is not that far yet. False when nothing is left. */
    private boolean continueAt(int index,boolean playing) {
        savedIndex=index; savedPosition=0; savedCompanionPosition=0;
        savedFirstFinished=savedSecondFinished=false; savedVideoPhase=VideoPairPlayback.Phase.LEFT; resumePlaying=playing;
        if (index >= slides.size()) {
            if (preparing) return true; // collectionReady comes back here.
            if (slides.isEmpty() && health.missed()) { awaitSource(); return false; }
            if (slides.isEmpty()) {
                endPresentation(); message("Não foi possível reproduzir os conteúdos. Verifica os formatos e o acesso às pastas."); return false;
            }
            if (!settings.loop) {
                sessionPosition.clear();
                endPresentation(); message("A apresentação terminou. O último ficheiro não pôde ser reproduzido."); return false;
            }
            List<PhotoSlides.Slide> round = following();
            if (round != null) { slides = round; arranged = behind = null; }
            savedIndex = 0;
        }
        createPlayer(); return true;
    }

    private void endPresentation() {
        restartAfterScan=false; finishInfo(false); handler.removeCallbacks(rest); handler.removeCallbacks(refresh); resting = false;
        leaveVideo();
        presenting = preparing = false; presentationGeneration++; releasePlayer(); sound.give();
        if (menu != null) menu.close();
        getWindow().setColorMode(android.content.pm.ActivityInfo.COLOR_MODE_DEFAULT);
        keepAwake(false);
        buildHome(); status.setText(R.string.ready); playButton.requestFocus();
        if (pendingRescan) { pendingRescan=false; scan(); }
    }
    /** The next presentation continues a long video where it was left. */
    private void leaveVideo() {
        if (player != null && sessionPosition != null) sessionPosition.leave(currentSlide(), player.getCurrentPosition(), player.getDuration());
    }
    /** A box is often unplugged, without leaving the presentation: the place in a long video is kept every minute. */
    private void rememberMoment() {
        if (player == null || !presenting) return;
        leaveVideo(); handler.postDelayed(remember, 60_000);
    }
    private void storageChanged(boolean mounted,String path) {
        if (isDestroyed()) return;
        volumeGeneration++; health.sourcesChanged(); arranged = behind = null; leftOut.clear();
        if(presenting && player==null && playback==null) invalidatePreparation();
        pendingRescan=true;
        String name = path == null ? "Armazenamento" : new java.io.File(path).getName();
        diagnostics.record(name,mounted ? "Disco ligado" : "Disco indisponível",
            mounted ? "A coleção será atualizada; as pastas guardadas são mantidas." : "Os conteúdos dessa origem podem estar temporariamente indisponíveis.");
        if (!mounted && presenting && player != null && path != null) {
            SessionRecovery.Result left = removeFromSession(entry -> SessionRecovery.inside(entry.uri,path));
            if (left != null && left.index < 0) {
                // Nothing is left, or the rest was still being read: go on with what the next scans find.
                if (preparing || left.slides.isEmpty()) awaitSource(); else endPresentation();
                Toast.makeText(this,"O disco ficou indisponível. As pastas guardadas foram mantidas.",Toast.LENGTH_LONG).show();
            } else if (left != null) Toast.makeText(this,"Disco indisponível. A continuar com as outras origens.",Toast.LENGTH_SHORT).show();
        }
        handler.removeCallbacks(rescanStorage); handler.postDelayed(rescanStorage,1000);
    }
    /**
     * Takes contents out of the open session and goes on, keeping the current one in its place when it stays.
     * Null when nothing changed; a negative index when nothing follows, which is left for the caller to handle.
     */
    private SessionRecovery.Result removeFromSession(java.util.function.Predicate<MediaEntry> gone) {
        List<PhotoSlides.Slide> waiting=SessionRecovery.remove(recoveredSlides,0,gone,false).slides;
        recoveredSlides.clear(); recoveredSlides.addAll(waiting);
        PhotoSlides.Slide current = currentSlide();
        SessionRecovery.Result left = SessionRecovery.remove(slides,player.getCurrentMediaItemIndex(),gone,settings.loop);
        if (left.slides.equals(slides)) return null;
        if (left.index < 0) return left;
        boolean same = left.slides.get(left.index) == current;
        long position = player.getCurrentPosition(), peerPosition = companion == null ? 0 : companion.getCurrentPosition();
        VideoPairPlayback.Phase phase = videoPair == null ? VideoPairPlayback.Phase.LEFT : videoPair.phase();
        boolean leftEnded=firstFinished, rightEnded=secondFinished, playing=playIntent;
        releasePlayer(); slides=left.slides;
        savedIndex=left.index; savedPosition=same ? position : 0; savedCompanionPosition=same ? peerPosition : 0;
        savedFirstFinished=same && leftEnded; savedSecondFinished=same && rightEnded;
        savedVideoPhase=same ? phase : VideoPairPlayback.Phase.LEFT; resumePlaying=playing;
        createPlayer(); return left;
    }
    private boolean unwanted(MediaEntry entry) { return health.hopeless(entry) || hidden(entry); }
    /** The next round when it is not the same list again: shuffled, or with what joined in its own place. */
    private List<PhotoSlides.Slide> following() {
        if (settings.order == CollectionOrder.RANDOM) return slides.size() > 1 ? CollectionOrder.round(slides, new Random()) : null;
        List<PhotoSlides.Slide> next = arranged == null ? Collections.emptyList() : SessionRecovery.remove(arranged, 0, this::unwanted, false).slides;
        return next.isEmpty() ? null : next;
    }
    private boolean hidden(MediaEntry entry) { return settings.selection.hidden.contains(entry.uri); }
    private void chooseToHide(PhotoSlides.Slide slide) {
        if (!slide.paired()) { hide(slide.first.uri); return; }
        new AlertDialog.Builder(this).setTitle("Esconder da apresentação")
            .setItems(new String[]{"Esquerda · " + slide.first.name, "Direita · " + slide.second.name, "As duas"}, (dialog, which) -> {
                if (which == 0) hide(slide.first.uri); else if (which == 1) hide(slide.second.uri); else hide(slide.first.uri, slide.second.uri);
            }).setNegativeButton("Cancelar", null).show();
    }
    /** Never touches the files: the contents stay out of the presentation and of the screensaver until shown again. */
    private void hide(String... contents) {
        if (!presenting || player == null) return;
        Set<String> uris = new LinkedHashSet<>();
        for (String uri : contents) uris.addAll(LivePhotos.together(library, uri, settings.liveMode));
        try { settings.selection = settings.selection.hide(uris); }
        catch (IllegalArgumentException full) { message("Já há " + Selection.MAX_HIDDEN + " conteúdos escondidos. Volta a mostrar alguns em Pastas → Conteúdos escondidos."); return; }
        settings.save();
        SessionRecovery.Result left = removeFromSession(this::hidden);
        if (left != null && left.index < 0) {
            if (!preparing) { endPresentation(); message("Escondido. A apresentação terminou. Para voltar a mostrar: Pastas → Conteúdos escondidos."); return; }
            boolean playing = playIntent; releasePlayer(); slides = left.slides; continueAt(slides.size(), playing);
        }
        Toast.makeText(this, "Escondido. Para voltar a mostrar: Pastas → Conteúdos escondidos.", Toast.LENGTH_LONG).show();
    }
    private void rebuildIndex() {
        if (presenting || backupBusy) return;
        cachedCollection=false; updateSummary();
        worker.execute(() -> {
            photoMetadata.invalidate(); boolean cleared=index.clearIndex();
            handler.post(() -> {
                if (isDestroyed()) return;
                if (!cleared) diagnostics.record("Coleção","Índice","Não foi possível limpar o índice privado.");
                scan(presenting);
            });
        });
    }
    private void releasePlayer() {
        mainDeadline.reset(); peerDeadline.reset(); finishInfo(false); waitingForMore = false;
        handler.removeCallbacks(timeout); handler.removeCallbacks(remember);
        handler.removeCallbacks(hideControls); handler.removeCallbacks(controlsTick); handler.removeCallbacks(reveal); releaseCompanion();
        if (overlay != null) overlay.stop();
        transitionBusy = false;
        if (cover != null) cover.clear();
        if (player != null) {
            playerView.setKeepContentOnPlayerReset(false);
            MediaPlayers.bind(playerView,null); player.release(); player = null;
            playerView.setKeepContentOnPlayerReset(true);
        }
        controls = presenting ? controls : null;
    }
    /** The sound borrowed for a video was interrupted for a moment (false) or taken by another app (true). */
    private void soundChanged(boolean stopped) {
        if (!presenting || player == null) return;
        if (stopped) { requestPlaying(false); showControls(); } else { syncPlayback(); refreshTimeouts(); }
    }
    private void musicControls() {
        keepControls();
        menu = new MenuPanel(this, "Música de fundo", "Comanda a app que está a tocar música nesta box.")
            .row("Pausa ou continuar", (String) null, () -> SoundTurn.press(this, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            .row("Música seguinte", (String) null, () -> SoundTurn.press(this, KeyEvent.KEYCODE_MEDIA_NEXT))
            .row("Música anterior", (String) null, () -> SoundTurn.press(this, KeyEvent.KEYCODE_MEDIA_PREVIOUS)).show();
    }
    private void message(String value) { new AlertDialog.Builder(this).setMessage(value).setPositiveButton("OK", null).show(); }
    private void showContentInfo() {
        if(infoBusy) return;
        PhotoSlides.Slide slide=currentSlide(); if(player==null || slide==null) return;
        infoBusy=true; infoResumeIntent=playIntent; infoSource=player; infoSlide=slide; requestPlaying(false);
        int token=++infoGeneration,session=presentationGeneration;
        String first=ContentDetails.tracks(player.getVideoFormat(),player.getAudioFormat(),player.getDuration());
        String second=companion==null?"":ContentDetails.tracks(companion.getVideoFormat(),companion.getAudioFormat(),companion.getDuration());
        String firstPixels=slide.first.isPhoto()?decodedPhoto(playerView):"",secondPixels=slide.paired() && slide.second.isPhoto()?decodedPhoto(companionView):"";
        worker.execute(()-> {
            try {
            String details=ContentDetails.read(getContentResolver(),photoMetadata,slide.first,first+firstPixels,slide.paired()?"Esquerda · ":"");
            if(slide.paired()) details+="\n\n"+ContentDetails.read(getContentResolver(),photoMetadata,slide.second,second+secondPixels,"Direita · ");
            photoMetadata.flush(); final String result=details;
            handler.post(()-> {
                if(isDestroyed() || token!=infoGeneration) return;
                if(stopped || !presenting || session!=presentationGeneration || currentSlide()!=slide) { finishInfo(false); return; }
                infoDialog=new AlertDialog.Builder(this).setTitle("Informação do conteúdo").setMessage("Apresentação pausada enquanto consultas os detalhes.\n\n"+result).setPositiveButton("Fechar",null)
                    .setNeutralButton("Esconder da apresentação",(d,w)->{ finishInfo(true); chooseToHide(slide); }).create();
                infoDialog.setOnDismissListener(d->finishInfo(true)); infoDialog.show();
                // An absent-minded OK closes, never hides. The button only takes the focus once laid out.
                Button close=infoDialog.getButton(DialogInterface.BUTTON_POSITIVE); close.setFocusedByDefault(true); close.post(close::requestFocus);
            });
            } catch(RuntimeException failure) {
                handler.post(()-> { if(!isDestroyed() && token==infoGeneration) { finishInfo(true); if(!stopped) message("Não foi possível ler a informação deste conteúdo."); } });
            }
        });
    }
    private String decodedPhoto(PlayerView view) {
        if(view==null) return "";
        View image=view.findViewById(androidx.media3.ui.R.id.exo_image);
        if(image instanceof ImageView && ((ImageView)image).getDrawable() instanceof android.graphics.drawable.BitmapDrawable) {
            android.graphics.Bitmap bitmap=((android.graphics.drawable.BitmapDrawable)((ImageView)image).getDrawable()).getBitmap();
            return "Imagem descodificada: "+bitmap.getWidth()+"×"+bitmap.getHeight()+"\n";
        }
        return "";
    }
    private void finishInfo(boolean resume) {
        if(!infoBusy) return;
        infoBusy=false; infoGeneration++;
        AlertDialog dialog=infoDialog; infoDialog=null; if(dialog!=null) dialog.dismiss();
        if(resume && !stopped && presenting && player==infoSource && currentSlide()==infoSlide) requestPlaying(infoResumeIntent);
        infoSource=null; infoSlide=null;
    }

    private boolean handlePresentationKey(KeyEvent event) {
        if (presenting && player != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            int key = event.getKeyCode();
            if(key==KeyEvent.KEYCODE_INFO || key==KeyEvent.KEYCODE_MENU) { if(event.getRepeatCount()==0) showContentInfo(); return true; }
            if (key == KeyEvent.KEYCODE_MEDIA_NEXT) { move(1, event); return true; }
            if (key == KeyEvent.KEYCODE_MEDIA_PREVIOUS) { move(-1, event); return true; }
            boolean visible = controls != null && controls.shown();
            if (visible) keepControls();
            if (!visible) {
                if (key == KeyEvent.KEYCODE_DPAD_RIGHT) { move(1, event); return true; }
                if (key == KeyEvent.KEYCODE_DPAD_LEFT) { move(-1, event); return true; }
                if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                    showControls(); return true;
                }
            }
            boolean toggle = key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key == KeyEvent.KEYCODE_HEADSETHOOK;
            if (toggle || key == KeyEvent.KEYCODE_MEDIA_PLAY || key == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (event.getRepeatCount() > 0) return true; // Held down, it is still one press.
                requestPlaying(toggle ? !playIntent : key == KeyEvent.KEYCODE_MEDIA_PLAY);
                if (!playIntent) showControls(); // A pause must be seen, or it looks like a frozen picture.
                return true;
            }
            if (key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || key == KeyEvent.KEYCODE_MEDIA_REWIND) {
                seekBy(key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ? 1 : -1,
                    event.getRepeatCount() == 0 ? 0 : Math.max(1, event.getEventTime() - event.getDownTime()), event.getEventTime()); return true;
            }
        }
        return false;
    }
    private void move(int direction, KeyEvent event) {
        if (event.getRepeatCount() == 0) { if (direction > 0) next(); else previous(); return; }
        // Held down, it crosses the collection and waits at its ends: letting go too late must not end the presentation.
        int count = player.getMediaItemCount(), at = player.getCurrentMediaItemIndex();
        if (transitionBusy) return;
        int step = browsePace.contents(event.getEventTime() - event.getDownTime(), event.getEventTime(), count); if (step == 0) return;
        int target = Math.max(0, Math.min(count - 1, at + direction * step));
        finishInfo(true); if (target != at) transitionTo(target);
        showPlace(target, count);
    }
    private void showPlace(int index, int count) {
        if (controls != null && controls.shown()) return; // The bar already tells.
        if (place == null || place.getParent() != playback) {
            place = text("", 22, TvStyle.TEXT); place.setBackground(TvStyle.background(this, TvStyle.BG, 0)); place.setPadding(dp(20), dp(10), dp(20), dp(10)); place.setFocusable(false);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); params.bottomMargin = dp(40); playback.addView(place, params);
        }
        String folder = index < slides.size() ? NameOrder.place(slides.get(index).first.uri) : null;
        String where = preparing ? getString(R.string.item_position_preparing, index + 1) : getString(R.string.item_position, index + 1, count);
        if (folder != null) where = getString(R.string.place_in_folder, where, folder.substring(folder.lastIndexOf('/') + 1));
        place.setText(where);
        place.setVisibility(View.VISIBLE); handler.removeCallbacks(hidePlace); handler.postDelayed(hidePlace, 1200);
    }
    private void next() {
        finishInfo(true);
        if (resting) { restNow(); return; }
        int index = player.getCurrentMediaItemIndex() + 1;
        if (!recoveredSlides.isEmpty()) {
            transitionBusy=true; syncPlayback();
            List<PhotoSlides.Slide> additions=new ArrayList<>(recoveredSlides); recoveredSlides.clear(); behind = null;
            slides.addAll(additions);
            player.addMediaItems(mediaItems(additions)); transitionBusy=false; updateCaption();
        }
        if (index < player.getMediaItemCount()) transitionTo(index);
        else if (preparing) waitingForMore=true;
        else if (settings.loop) transitionTo(0,following());
        else { sessionPosition.clear(); endPresentation(); }
    }
    private void previous() {
        finishInfo(true);
        int index = player.getCurrentMediaItemIndex() - 1;
        if (index < 0 && behind != null) {
            List<PhotoSlides.Slide> earlier = SessionRecovery.remove(behind, 0, this::unwanted, false).slides;
            if (!earlier.isEmpty()) { transitionTo(earlier.size() - 1, earlier); return; }
        }
        int target = index >= 0 ? index : settings.loop ? player.getMediaItemCount() - 1 : 0;
        transitionTo(target);
    }
    @Override protected void onStart() {
        super.onStart(); stopped = false;
        storageWatcher.start();
        if (startedOnce && !bootstrapping) scan(presenting);
        startedOnce=true; scheduleRest(); if (presenting) scheduleRefresh(health.looked());
        if (presenting && player == null && playback != null) {
            if (!slides.isEmpty()) { createPlayer(); showPauseOrHide(); } else continueAt(0, false);
        }
    }
    @Override protected void onStop() {
        stopped = true; handler.removeCallbacks(rest); handler.removeCallbacks(refresh); stopAwaiting(); leaveVideo();
        previewGeneration++; if(filterProgress!=null) { filterProgress.dismiss(); filterProgress=null; }
        finishInfo(false);
        storageWatcher.stop(); handler.removeCallbacks(rescanStorage);
        if (presenting) resumePlaying = false; else health.sourcesChanged();
        if (player != null) {
            savedIndex = player.getCurrentMediaItemIndex(); savedPosition = player.getCurrentPosition();
            savedCompanionPosition = companion == null ? 0 : companion.getCurrentPosition();
            savedFirstFinished = firstFinished; savedSecondFinished = secondFinished;
            savedVideoPhase = videoPair == null ? VideoPairPlayback.Phase.LEFT : videoPair.phase();
            // Returning to the app requires an explicit play action, including during preparation.
            releasePlayer();
        }
        sound.give();
        super.onStop();
    }
    @Override protected void onDestroy() {
        scanGeneration++; presentationGeneration++; worker.shutdownNow(); scanWorker.shutdownNow(); storageWatcher.stop(); handler.removeCallbacksAndMessages(null); releasePlayer(); sound.give();
        if (menu != null) menu.close();
        menus.close(); updates.close(); storage.close(); super.onDestroy();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        backups.saveState(state); updates.saveState(state); super.onSaveInstanceState(state);
    }
}

