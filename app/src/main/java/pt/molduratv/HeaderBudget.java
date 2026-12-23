package pt.molduratv;

import java.io.InterruptedIOException;
import java.util.function.LongSupplier;
import java.util.function.BooleanSupplier;

/** Cumulative I/O bound for header probing, shared across seeks and sniff attempts. */
final class HeaderBudget {
    private final long limit,deadline; private final LongSupplier clock;
    private final BooleanSupplier cancelled;
    private long used;
    HeaderBudget(long limit,long durationNanos,LongSupplier clock) {
        this(limit,durationNanos,clock,()->false);
    }
    HeaderBudget(long limit,long durationNanos,LongSupplier clock,BooleanSupplier cancelled) {
        this.limit=limit; this.clock=clock; this.cancelled=cancelled; deadline=clock.getAsLong()+durationNanos;
    }
    void check() throws InterruptedIOException {
        if(Thread.currentThread().isInterrupted() || cancelled.getAsBoolean() || clock.getAsLong()-deadline>=0 || used>=limit)
            throw new InterruptedIOException("Header probe budget exhausted");
    }
    int allowance(int requested) throws InterruptedIOException {
        check(); return (int)Math.min(Math.min(requested,64*1024),limit-used);
    }
    void consumed(int count) { if(count>0) used+=count; }
}
