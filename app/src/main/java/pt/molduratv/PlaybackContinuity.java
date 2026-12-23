package pt.molduratv;

import java.util.List;

/** Individual playlists can advance natively; pairs need a full two-reader boundary. */
final class PlaybackContinuity {
    static boolean needsBoundaryPause(List<PhotoSlides.Slide> slides) {
        for(PhotoSlides.Slide slide:slides) if(slide.paired()) return true;
        return false;
    }
    /** Photographs and muted sessions must not take the audio focus from another app's music. */
    static boolean needsAudioFocus(MediaEntry entry,boolean muted) { return entry!=null && !muted && !entry.isPhoto(); }
}
