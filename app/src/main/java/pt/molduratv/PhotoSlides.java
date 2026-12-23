package pt.molduratv;

import java.util.*;
import java.util.function.ToDoubleFunction;

/** Ordered slides and fit-only geometry. Independent of Android for regression tests. */
public final class PhotoSlides {
    public static final int AUTOMATIC = 0, INDIVIDUAL = 1, PAIRS = 2;
    public static String modeName(int mode) {
        return new String[]{"Automático", "Individual", "Dois lado a lado"}[mode];
    }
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
        if (mode < AUTOMATIC || mode > PAIRS) throw new IllegalArgumentException("Invalid presentation mode");
        // Looking ahead for similar shapes revisits candidates: read each file's dimensions once.
        Map<MediaEntry, Double> known = new IdentityHashMap<>();
        ToDoubleFunction<MediaEntry> once = entry -> known.computeIfAbsent(entry, ratio::applyAsDouble);
        boolean[] paired = new boolean[entries.size()];
        List<Slide> slides = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            if (paired[i]) continue;
            MediaEntry first = entries.get(i);
            double a = mode != INDIVIDUAL ? once.applyAsDouble(first) : 0;
            int best = -1; double bestRatio = 0, score = Double.POSITIVE_INFINITY;
            if (mode != INDIVIDUAL && eligible(first, a, screenRatio)) {
                int checked = 0, limit = matchSimilar ? 12 : 1;
                for (int j = i + 1; j < entries.size() && checked < limit; j++) {
                    if (paired[j]) continue;
                    checked++;
                    MediaEntry candidate = entries.get(j);
                    if (candidate.isPhoto() != first.isPhoto()) break;
                    double b = once.applyAsDouble(candidate);
                    if (!eligible(candidate, b, screenRatio) || (mode == AUTOMATIC && !comfortable(a, b, screenRatio))) continue;
                    double difference = Math.abs(Math.log(a / b));
                    if (difference < score) { best = j; bestRatio = b; score = difference; }
                }
            }
            if (best >= 0) {
                paired[best] = true;
                MediaEntry second = entries.get(best);
                slides.add(new Slide(first, a, second, bestRatio)); continue;
            }
            slides.add(new Slide(first, a));
        }
        return slides;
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
    private static boolean eligible(MediaEntry entry, double ratio, double screenRatio) {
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
