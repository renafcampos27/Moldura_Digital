package pt.molduratv;

import android.content.Context;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Shared cancellable preparation; cheap filters precede capture reads and RAW previews. */
final class SessionPreparer {
    static final class Result {
        final List<PhotoSlides.Slide> slides; final FilterPreview preview;
        Result(List<PhotoSlides.Slide> slides,FilterPreview preview) { this.slides=slides; this.preview=preview; }
    }
    /** For entries just found in the folders. */
    static List<PhotoSlides.Slide> prepare(Context context,List<MediaEntry> input,int order,int photoLayout,int layout,int motionMode,int liveMode,
                                         PlaybackFilter filter,double screenRatio,PhotoMetadata metadata,BooleanSupplier cancelled) {
        return new Session(context,input,order,photoLayout,layout,motionMode,liveMode,filter,screenRatio,metadata,cancelled).scanned(true).step(Long.MAX_VALUE);
    }
    static Result analyze(Context context,List<MediaEntry> input,int order,int photoLayout,int layout,int motionMode,int liveMode,
                          PlaybackFilter filter,double screenRatio,PhotoMetadata metadata,BooleanSupplier cancelled,boolean makeSlides) {
        Session session=new Session(context,input,order,photoLayout,layout,motionMode,liveMode,filter,screenRatio,metadata,cancelled);
        return new Result(makeSlides?session.step(Long.MAX_VALUE):session.count(),session.preview);
    }

    /**
     * One session prepared a little at a time, on a worker: the slides come out in their final order, so the first
     * ones can be shown while the rest of the collection is still being read. Capture order needs every date first.
     */
    static final class Session {
        private static final long STEP=300;
        final FilterPreview preview;
        private final Context context; private final List<MediaEntry> input; private final int order,motionMode,liveMode;
        private final PlaybackFilter filter; private final PhotoMetadata metadata; private final BooleanSupplier cancelled;
        private final PhotoSlides.Arranger arranger;
        private final Iterator<MediaEntry> entries=new Selected();
        private Iterator<List<MediaEntry>> groups;
        private final List<PhotoSlides.Slide> held=new ArrayList<>();
        private String wanted; private int sent;
        private boolean done,scanned;
        /** How many dates were read, of how many: this order can show nothing before it has them all. */
        private volatile int dated,toDate;
        int dated() { return dated; }
        int toDate() { return toDate; }
        Session(Context context,List<MediaEntry> input,int order,int photoLayout,int layout,int motionMode,int liveMode,
                PlaybackFilter filter,double screenRatio,PhotoMetadata metadata,BooleanSupplier cancelled) {
            this.context=context; this.input=input; this.order=order; this.motionMode=motionMode; this.liveMode=liveMode;
            this.filter=filter; this.metadata=metadata; this.cancelled=cancelled; preview=new FilterPreview(input.size());
            arranger=new PhotoSlides.Arranger(entries,photoLayout,layout,screenRatio,order==CollectionOrder.RANDOM,entry->cancelled.getAsBoolean()?0:metadata.ratio(entry));
        }
        boolean done() { return done; }
        /**
         * What can already be handed over after another step: the first slides at once, unless the session must first
         * reach the wanted original, and then in growing parts, so that a long list is not rebuilt at every step.
         */
        List<PhotoSlides.Slide> advance(boolean urgent) {
            List<PhotoSlides.Slide> next=step(STEP); held.addAll(next);
            if(wanted!=null && SessionPosition.has(next,wanted)) wanted=null;
            if(!done && (wanted!=null || !urgent && held.size()*2<sent)) return Collections.emptyList();
            List<PhotoSlides.Slide> result=new ArrayList<>(held); held.clear(); sent+=result.size(); return result;
        }
        Session until(String original) { wanted=original; return this; }
        /** See PhotoMetadata.scanned. */
        Session scanned(boolean now) { scanned=now; return this; }
        /** The next slides, at least one while there are any, for about this long. Empty when cancelled. */
        List<PhotoSlides.Slide> step(long millis) {
            List<PhotoSlides.Slide> result=new ArrayList<>(); long start=System.nanoTime();
            metadata.cancelWhen(cancelled); metadata.scanned(scanned);
            try {
                do {
                    PhotoSlides.Slide slide=arranger.next();
                    if(slide==null) done=true; else result.add(slide);
                } while(!done && !cancelled.getAsBoolean() && (System.nanoTime()-start)/1_000_000<millis);
                return cancelled.getAsBoolean()?Collections.emptyList():result;
            } finally { if(done || cancelled.getAsBoolean()) metadata.flush(); metadata.forgetAhead(); metadata.cancelWhen(()->false); metadata.scanned(false); }
        }
        private List<PhotoSlides.Slide> count() {
            metadata.cancelWhen(cancelled);
            try { while(entries.hasNext()) entries.next(); return Collections.emptyList(); }
            finally { metadata.flush(); metadata.cancelWhen(()->false); }
        }
        private Iterator<List<MediaEntry>> open() {
            List<MediaEntry> originals=new ArrayList<>();
            for(MediaEntry entry:CollectionOrder.arrange(input,order,new Random())) originals.add(entry.isRaw()?entry.withPreview(RawPreviewProvider.uri(context,entry.uri).toString()):entry);
            Iterator<List<MediaEntry>> all=LivePhotos.groups(originals,liveMode).iterator();
            if(!CollectionOrder.captured(order)) return all;
            List<List<MediaEntry>> selected=new ArrayList<>(); Map<String,Long> dates=new HashMap<>();
            while(all.hasNext() && !cancelled.getAsBoolean()) {
                List<MediaEntry> group=select(all.next()); if(!group.isEmpty()) selected.add(group);
            }
            toDate=selected.size();
            int asked=0;
            for(List<MediaEntry> group:selected) {
                if(cancelled.getAsBoolean()) return Collections.emptyIterator();
                while(asked<selected.size() && asked<dated+8) metadata.ahead(selected.get(asked++).get(0));
                MediaEntry first=group.get(0); long date=CaptureDates.orderKey(metadata.readCapture(first),first.modified);
                // Without any date it goes to the end in both directions.
                dates.put(first.uri,date==Long.MAX_VALUE && order==CollectionOrder.CAPTURED_NEWEST?Long.MIN_VALUE:date); dated++;
            }
            Comparator<List<MediaEntry>> captured=Comparator.comparingLong(group->dates.get(group.get(0).uri));
            selected.sort((order==CollectionOrder.CAPTURED_NEWEST?captured.reversed():captured).thenComparing(group->group.get(0).name,NameOrder.names()));
            return selected.iterator();
        }
        /** The parts of one original, or of a Live Photo, that the filters accept. */
        private List<MediaEntry> select(List<MediaEntry> group) {
            List<MediaEntry> parts=new ArrayList<>(),eligible=new ArrayList<>();
            for(MediaEntry entry:group) {
                boolean potentialVideo=filter.videos.enabled && filter.videos.formats.contains("motion");
                boolean motion=motionMode!=MotionPhotos.PHOTO && entry.isPhoto() && !entry.isRaw()
                    && (filter.mayAccept(entry) || potentialVideo) && metadata.inspect(entry).motion;
                if(!motion || motionMode==MotionPhotos.PHOTO_THEN_VIDEO) parts.add(entry);
                if(motion) parts.add(entry.asMotionVideo());
            }
            for(MediaEntry entry:parts) {
                if(cancelled.getAsBoolean()) return Collections.emptyList();
                double ratio=filter.mayAccept(entry) && filter.needsRatio(entry)?metadata.ratio(entry):0;
                if(preview.accept(entry,filter,ratio)) eligible.add(entry);
            }
            return eligible;
        }
        /** The selected entries in order, read from the files only as they are asked for. */
        private final class Selected implements Iterator<MediaEntry> {
            private final Deque<MediaEntry> ready=new ArrayDeque<>();
            @Override public boolean hasNext() {
                if(groups==null) groups=open();
                while(ready.isEmpty() && groups.hasNext() && !cancelled.getAsBoolean()) {
                    List<MediaEntry> group=groups.next();
                    ready.addAll(CollectionOrder.captured(order)?group:select(group));
                }
                return !ready.isEmpty();
            }
            @Override public MediaEntry next() { if(!hasNext()) throw new NoSuchElementException(); return ready.remove(); }
        }
    }
}
