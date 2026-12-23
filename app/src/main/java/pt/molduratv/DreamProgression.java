package pt.molduratv;

import java.util.*;

/** Pure queue decisions. Refreshes append novel content only at a complete slide boundary. */
public final class DreamProgression {
    private DreamProgression() {}
    private static String key(MediaEntry entry) { return entry.uri+"\u0000"+entry.motionVideo; }
    public static List<PhotoSlides.Slide> queue(List<PhotoSlides.Slide> current,List<PhotoSlides.Slide> pending,List<PhotoSlides.Slide> incoming) {
        Set<String> known=new HashSet<>();
        for(List<PhotoSlides.Slide> list:Arrays.asList(current,pending)) for(PhotoSlides.Slide slide:list) {
            known.add(key(slide.first)); if(slide.paired()) known.add(key(slide.second));
        }
        List<PhotoSlides.Slide> result=new ArrayList<>(pending);
        for(PhotoSlides.Slide slide:incoming) {
            boolean first=known.add(key(slide.first));
            boolean second=slide.paired() && known.add(key(slide.second));
            if(first && (!slide.paired() || second)) result.add(slide);
            else if(first) result.add(new PhotoSlides.Slide(slide.first,slide.firstRatio));
            else if(second) result.add(new PhotoSlides.Slide(slide.second,slide.secondRatio));
        }
        return result;
    }
    public static final class Result {
        public final List<PhotoSlides.Slide> slides;
        /** -1 means finished, rather than a request to wrap. */
        public final int index;
        Result(List<PhotoSlides.Slide> slides,int index) { this.slides=slides; this.index=index; }
    }
    public static Result settle(List<PhotoSlides.Slide> current,List<PhotoSlides.Slide> pending,int next,boolean loop) {
        List<PhotoSlides.Slide> result=new ArrayList<>(current);
        result.addAll(queue(current,Collections.emptyList(),pending));
        int index=next<0?current.size():next;
        if(index>=result.size()) index=loop && !result.isEmpty()?0:-1;
        return new Result(result,index);
    }
    /** During the right turn the left original has already completed its audible turn. */
    public static List<PhotoSlides.Slide> singles(PhotoSlides.Slide slide,VideoPairPlayback.Phase phase) {
        List<PhotoSlides.Slide> result=new ArrayList<>();
        if(slide.first.isPhoto() || phase!=VideoPairPlayback.Phase.RIGHT) result.add(new PhotoSlides.Slide(slide.first,slide.firstRatio));
        if(slide.paired()) result.add(new PhotoSlides.Slide(slide.second,slide.secondRatio));
        return result;
    }
}
