package pt.molduratv;

import android.content.Context;
import android.media.*;
import android.os.*;
import android.view.KeyEvent;
import java.util.function.IntConsumer;

/**
 * Borrows the sound only while a video is heard, so that the music of another app pauses for it and
 * returns with the photographs. Media3 can only take the sound for good, which stops that music.
 */
final class SoundTurn {
    /** The device's sound; a test replaces it. */
    interface Line { boolean request(IntConsumer changes); void abandon(); }
    /** stopped is true when another app took the sound for good; false when a brief wait starts or ends. */
    interface Host { void changed(boolean stopped); }
    private final Line line;
    private final Host host;
    private boolean held,waiting;
    private int turn;
    SoundTurn(Line line,Host host) { this.line=line; this.host=host; }
    boolean held() { return held; }
    /** A call or an announcement interrupted the video; it continues when the sound comes back. */
    boolean waiting() { return waiting; }
    /** False when the device refuses the sound, as during a call. */
    boolean take() {
        if(held) return true;
        int mine=++turn; waiting=false;
        held=line.request(change->{ if(mine==turn && held) changed(change); });
        return held;
    }
    void give() {
        if(held) line.abandon();
        held=false; waiting=false; turn++;
    }
    private void changed(int change) {
        if(change==AudioManager.AUDIOFOCUS_GAIN) { if(!waiting) return; waiting=false; host.changed(false); }
        else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) { if(waiting) return; waiting=true; host.changed(false); }
        else if(change==AudioManager.AUDIOFOCUS_LOSS) { give(); host.changed(true); }
        // A request to lower the volume is carried out by Android itself.
    }
    static Line line(Context context) {
        AudioManager manager=context.getSystemService(AudioManager.class);
        return new Line() {
            private AudioFocusRequest request;
            @Override public boolean request(IntConsumer changes) {
                if(manager==null) return true;
                request=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                    .setOnAudioFocusChangeListener(changes::accept,new Handler(Looper.getMainLooper())).build();
                return manager.requestAudioFocus(request)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            }
            @Override public void abandon() { if(manager!=null && request!=null) manager.abandonAudioFocusRequest(request); request=null; }
        };
    }
    /** Presses a key of the remote for the app that plays the music: play/pause, next or previous. */
    static void press(Context context,int key) {
        AudioManager manager=context.getSystemService(AudioManager.class); if(manager==null) return;
        long now=SystemClock.uptimeMillis();
        manager.dispatchMediaKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,key,0));
        manager.dispatchMediaKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_UP,key,0));
    }
}
