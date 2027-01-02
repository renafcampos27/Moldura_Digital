package pt.molduratv;

/** Moving while a button is held, in a video or along the collection: calm at first, then in larger steps, a few per second. */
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
    /** How many contents to move: one by one at first; held on, any collection is crossed in about twenty seconds. */
    int contents(long held,long now,int count) {
        if(now-last<EVERY) return 0;
        last=now;
        return held<1500?1:held<4000?Math.max(3,count/300):Math.max(5,count/60);
    }
}
