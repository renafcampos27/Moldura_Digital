package pt.molduratv;

import java.util.*;
import java.util.function.ToDoubleFunction;

/** Ordered slides and fit-only geometry. Independent of Android for regression tests. */
public final class PhotoSlides {
    public static final int AUTOMATIC = 0, INDIVIDUAL = 1, PAIRS = 2;
    public static String modeName(int mode) {
        return new String[]{"Automático", "Individual", "Dois lado a lado"}[mode];
    }
    /** How photographs share the screen; vertical videos keep their own setting. */
    public static final int PHOTO_AUTOMATIC=0,PHOTO_ONE=1,PHOTO_VERTICAL_PAIRS=2,PHOTO_EXCEPT_WIDE=3,PHOTO_ALWAYS_TWO=4;
    static final String[] PHOTO_LABELS={"Automático","Sempre uma","Duas, com 16:9 e 4:3 uma de cada vez","Duas, com 16:9 uma de cada vez","Sempre duas"};
    static final String[] PHOTO_NOTES={"Duas quando são seguidas e ficam com bom tamanho. As 16:9 aparecem sozinhas.","Cada fotografia ocupa o ecrã inteiro.",
        "Só as verticais e quadradas aparecem lado a lado.","As verticais, quadradas e 4:3 aparecem lado a lado.","Qualquer formato, incluindo 16:9. Se o total for ímpar, a última fica sozinha."};
    static final String[] VIDEO_LABELS={"Automático","Um de cada vez","Dois lado a lado"};
    static final String[] VIDEO_NOTES={"Dois quando ficam com bom tamanho.","Cada vídeo ocupa o ecrã inteiro.","Junta vídeos verticais seguidos. O som passa de um para o outro."};
    /** Keeps the behaviour chosen before photographs and videos were separate settings. */
    public static int photoModeFor(int layout) { return layout==INDIVIDUAL?PHOTO_ONE:layout==PAIRS?PHOTO_EXCEPT_WIDE:PHOTO_AUTOMATIC; }
    public static final class Slide {
        public final MediaEntry first, second;
        public final double firstRatio, secondRatio;
        public Slide(MediaEntry first, double ratio) { this(first, ratio, null, 0); }
        public Slide(MediaEntry first, double firstRatio, MediaEntry second, double secondRatio) {
            this.first = first; this.firstRatio = firstRatio;
            this.second = second; this.secondRatio = secondRatio;
        }
        public boolean paired() { return second != null; }
    }
    private PhotoSlides() {}
    public static List<Slide> arrange(List<MediaEntry> entries, boolean smart, double screenRatio,
                                      ToDoubleFunction<MediaEntry> ratio) {
        return arrange(entries, smart ? AUTOMATIC : INDIVIDUAL, screenRatio, false, ratio);
    }
    public static List<Slide> arrange(List<MediaEntry> entries, int mode, double screenRatio,
                                      boolean matchSimilar, ToDoubleFunction<MediaEntry> ratio) {
        return arrange(entries, photoModeFor(mode), mode, screenRatio, matchSimilar, ratio);
    }
    public static List<Slide> arrange(List<MediaEntry> entries, int photoMode, int videoMode, double screenRatio,
                                      boolean matchSimilar, ToDoubleFunction<MediaEntry> ratio) {
        Arranger arranger = new Arranger(entries.iterator(), photoMode, videoMode, screenRatio, matchSimilar, ratio);
        List<Slide> slides = new ArrayList<>();
        for (Slide slide = arranger.next(); slide != null; slide = arranger.next()) slides.add(slide);
        return slides;
    }
    /** Decides one slide at a time, asking only for the entries and dimensions that slide depends on. */
    static final class Arranger {
        private final Iterator<MediaEntry> source;
        private final List<MediaEntry> entries = new ArrayList<>();
        private final BitSet paired = new BitSet();
        private final int photoMode, videoMode;
        private final double screenRatio;
        private final boolean matchSimilar;
        private final ToDoubleFunction<MediaEntry> once;
        private int position;
        Arranger(Iterator<MediaEntry> source, int photoMode, int videoMode, double screenRatio, boolean matchSimilar, ToDoubleFunction<MediaEntry> ratio) {
            if (videoMode < AUTOMATIC || videoMode > PAIRS || photoMode < PHOTO_AUTOMATIC || photoMode > PHOTO_ALWAYS_TWO) throw new IllegalArgumentException("Invalid presentation mode");
            this.source = source; this.photoMode = photoMode; this.videoMode = videoMode;
            this.screenRatio = screenRatio; this.matchSimilar = matchSimilar;
            // Looking ahead for similar shapes revisits candidates: read each file's dimensions once.
            Map<MediaEntry, Double> known = new IdentityHashMap<>();
            once = entry -> known.computeIfAbsent(entry, ratio::applyAsDouble);
        }
        private boolean has(int index) {
            while (entries.size() <= index && source.hasNext()) entries.add(source.next());
            return index < entries.size();
        }
        /** Null when the collection is complete. */
        Slide next() {
            while (has(position) && paired.get(position)) position++;
            if (!has(position)) return null;
            int i = position++;
            MediaEntry first = entries.get(i);
            boolean photo = first.isPhoto(), single = photo ? photoMode == PHOTO_ONE : videoMode == INDIVIDUAL;
            boolean automatic = photo ? photoMode == PHOTO_AUTOMATIC : videoMode == AUTOMATIC;
            // An explicit choice for photographs looks past videos and unsuitable shapes for its partner.
            boolean reach = photo && photoMode >= PHOTO_VERTICAL_PAIRS;
            double a = single ? 0 : once.applyAsDouble(first);
            int best = -1; double bestRatio = 0, score = Double.POSITIVE_INFINITY;
            if (!single && eligible(first, a, screenRatio, photoMode)) {
                int checked = 0, matches = 0, limit = matchSimilar ? 12 : 1;
                int window = photoMode == PHOTO_ALWAYS_TWO ? Integer.MAX_VALUE : 24;
                for (int j = i + 1; (reach ? matches < limit && checked < window : checked < limit) && has(j); j++) {
                    if (paired.get(j)) continue;
                    MediaEntry candidate = entries.get(j);
                    if (candidate.isPhoto() != photo) { if (reach) continue; break; }
                    checked++;
                    double b = once.applyAsDouble(candidate);
                    if (!eligible(candidate, b, screenRatio, photoMode) || automatic && !comfortable(a, b, screenRatio)) continue;
                    matches++;
                    double difference = Math.abs(Math.log(a / b));
                    if (difference < score) { best = j; bestRatio = b; score = difference; }
                }
            }
            if (best < 0) return new Slide(first, a);
            paired.set(best);
            return new Slide(first, a, entries.get(best), bestRatio);
        }
    }
    public static boolean comfortable(double left, double right, double screenRatio) {
        double height = Math.min(1, screenRatio / (2 * Math.max(left, right)));
        return height >= 0.55 && height * Math.min(left, right) / screenRatio >= 0.12;
    }
    /** Dimensions reported by Media3 already include applied rotation; pixel aspect still matters. */
    public static double displayedRatio(int width, int height, double pixelRatio) {
        if (width <= 0 || height <= 0 || !Double.isFinite(pixelRatio) || pixelRatio <= 0) return 0;
        return width * pixelRatio / height;
    }
    private static boolean eligible(MediaEntry entry, double ratio, double screenRatio, int photoMode) {
        if (entry.isPhoto() && photoMode == PHOTO_ALWAYS_TWO) return Double.isFinite(ratio) && ratio > 0;
        // 5:4 and wider count as horizontal; square and almost square still share the screen.
        if (entry.isPhoto() && photoMode == PHOTO_VERTICAL_PAIRS && ratio > 1.1) return false;
        // A 16:9 landscape photo stays individual even on an ultrawide display.
        return narrow(ratio, screenRatio) && (entry.isPhoto() ? ratio < (16d / 9) * 0.95 : ratio < 1);
    }
    private static boolean narrow(double ratio, double screenRatio) {
        return Double.isFinite(ratio) && ratio > 0 && ratio < screenRatio * 0.95;
    }
    /** Two x,y,width,height rectangles, each centred inside its own half of the screen. */
    public static int[] fit(int width, int height, double left, double right) {
        if (width < 2 || height <= 0 || !Double.isFinite(left + right) || left <= 0 || right <= 0)
            throw new IllegalArgumentException("Invalid photo geometry");
        int split = width / 2;
        int[] a = fitHalf(0, split, height, left);
        int[] b = fitHalf(split, width - split, height, right);
        return new int[]{a[0],a[1],a[2],a[3],b[0],b[1],b[2],b[3]};
    }
    private static int[] fitHalf(int start,int width,int height,double ratio) {
        double h = Math.min(height,width / ratio);
        int w = Math.max(1,Math.min(width,(int)Math.round(h * ratio)));
        int pixels = Math.max(1,Math.min(height,(int)Math.round(h)));
        return new int[]{start+(width-w)/2,(height-pixels)/2,w,pixels};
    }
}
