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
    static List<PhotoSlides.Slide> prepare(Context context,List<MediaEntry> input,int order,int photoLayout,int layout,int motionMode,int liveMode,
                                         PlaybackFilter filter,double screenRatio,PhotoMetadata metadata,BooleanSupplier cancelled) {
        return analyze(context,input,order,photoLayout,layout,motionMode,liveMode,filter,screenRatio,metadata,cancelled,true).slides;
    }
    static Result analyze(Context context,List<MediaEntry> input,int order,int photoLayout,int layout,int motionMode,int liveMode,
                          PlaybackFilter filter,double screenRatio,PhotoMetadata metadata,BooleanSupplier cancelled,boolean makeSlides) {
        metadata.cancelWhen(cancelled);
        List<MediaEntry> originals=new ArrayList<>();
        for(MediaEntry entry:CollectionOrder.arrange(input,order==3?0:order,new Random())) originals.add(entry.isRaw()?entry.withPreview(RawPreviewProvider.uri(context,entry.uri).toString()):entry);
        FilterPreview preview=new FilterPreview(originals.size());
        try {
            List<List<MediaEntry>> selected=new ArrayList<>();
            for(List<MediaEntry> group:LivePhotos.groups(originals,liveMode)) {
                if(cancelled.getAsBoolean()) return new Result(Collections.emptyList(),preview);
                List<MediaEntry> parts=new ArrayList<>();
                for(MediaEntry entry:group) {
                    boolean potentialVideo=filter.videos.enabled && filter.videos.formats.contains("motion");
                    boolean motion=motionMode!=MotionPhotos.PHOTO && entry.isPhoto() && !entry.isRaw()
                        && (filter.mayAccept(entry) || potentialVideo) && metadata.inspect(entry).motion;
                    if(!motion || motionMode==MotionPhotos.PHOTO_THEN_VIDEO) parts.add(entry);
                    if(motion) parts.add(entry.asMotionVideo());
                }
                List<MediaEntry> eligible=new ArrayList<>();
                for(MediaEntry entry:parts) {
                    if(cancelled.getAsBoolean()) return new Result(Collections.emptyList(),preview);
                    double ratio=filter.mayAccept(entry) && filter.needsRatio(entry)?metadata.ratio(entry):0;
                    if(preview.accept(entry,filter,ratio)) eligible.add(entry);
                }
                if(!eligible.isEmpty()) selected.add(eligible);
            }
            if(order==3) {
                Map<String,Long> dates=new HashMap<>();
                for(List<MediaEntry> group:selected) {
                    if(cancelled.getAsBoolean()) return new Result(Collections.emptyList(),preview);
                    MediaEntry first=group.get(0); dates.put(first.uri,CaptureDates.orderKey(metadata.readCapture(first),first.modified));
                }
                selected.sort(Comparator.comparingLong((List<MediaEntry> group)->dates.get(group.get(0).uri)).thenComparing(group->group.get(0).name,String.CASE_INSENSITIVE_ORDER));
            }
            List<MediaEntry> flattened=new ArrayList<>(); for(List<MediaEntry> group:selected) flattened.addAll(group);
            List<PhotoSlides.Slide> slides=makeSlides?PhotoSlides.arrange(flattened,photoLayout,layout,screenRatio,order==2,entry->cancelled.getAsBoolean()?0:metadata.ratio(entry)):Collections.emptyList();
            return new Result(slides,preview);
        } finally { metadata.flush(); metadata.cancelWhen(()->false); }
    }
}
