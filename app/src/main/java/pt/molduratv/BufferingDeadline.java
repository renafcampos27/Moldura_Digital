package pt.molduratv;

/** Monotonic deadline for one continuous buffering interval, independent of the other decoder. */
public final class BufferingDeadline {
    private long since=-1;
    public long remaining(long now,boolean buffering,boolean active,long limit) {
        if(!buffering) { since=-1; return -1; }
        if(!active) { since=-1; return -1; }
        if(since<0) since=now;
        return Math.max(0,limit-Math.max(0,now-since));
    }
    public void reset() { since=-1; }
}
