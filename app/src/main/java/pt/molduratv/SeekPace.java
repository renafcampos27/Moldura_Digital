package pt.molduratv;

/** Seeking while a button is held: calm at first, then in larger steps, never more than a few per second. */
final class SeekPace {
    static final long STEP=10_000,EVERY=250;
    private long last;
    /** Zero while it is too soon for the player to be asked again. held is zero for a single press. */
    long step(long held,long now,long duration) {
        if(held>0 && now-last<EVERY) return 0;
        last=now;
        long grown=held<2000?STEP:held<5000?3*STEP:6*STEP;
        // A short video would be over before the button is let go.
        return Math.min(grown,Math.max(STEP,duration/20));
    }
}
