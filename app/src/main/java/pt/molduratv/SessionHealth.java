package pt.molduratv;

import java.util.*;

/** What a long session does about files it could not open, and when it looks at the folders again. */
final class SessionHealth {
    static final long REGULAR=30*60_000L,FIRST=60_000L;
    static final int TRIES=3,ASKS=5;
    private final Map<String,Integer> failures=new HashMap<>();
    private long wait=FIRST;
    private boolean missed,asked;
    private int asks;
    /** away: the file could not be read, which may be only for now; otherwise its format will not open later either. */
    void failed(String uri,boolean away) {
        if(away) { missed=true; failures.merge(uri,1,Integer::sum); } else failures.put(uri,TRIES);
    }
    /** Not worth opening again in this session, even when the folder still has it. */
    boolean hopeless(MediaEntry entry) { return failures.getOrDefault(entry.uri,0)>=TRIES; }
    /** Something may only be away since the last look. */
    boolean missed() { return missed; }
    /** How long until an early look, or -1 when none is needed or one is already on its way. */
    long early() { if(!missed || asked) return -1; asked=true; return wait; }
    /** The folders are being looked at now: how long until the next regular look. */
    long looked() {
        wait=missed?Math.min(REGULAR,wait*2):FIRST; missed=asked=false; return REGULAR;
    }
    /** After looking: how long until a folder that gave no answer is asked again, 1, 2, 4, 8 and 16 minutes, or -1. */
    long unanswered(boolean some) { if(!some) asks=0; return some && asks<ASKS?FIRST<<asks++:-1; }
    /** A disk came or went: everything deserves another try. */
    void sourcesChanged() { failures.clear(); wait=FIRST; asks=0; }
}
