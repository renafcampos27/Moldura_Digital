package pt.molduratv;

import org.junit.Test;
import java.io.InterruptedIOException;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;

public class HeaderBudgetTest {
    @Test public void totalReadBudgetSurvivesSeeksAndRequestsAreSmall() throws Exception {
        HeaderBudget budget=new HeaderBudget(100000,100,()->0);
        assertEquals(65536,budget.allowance(Integer.MAX_VALUE)); budget.consumed(65536);
        assertEquals(34464,budget.allowance(Integer.MAX_VALUE)); budget.consumed(34464);
        try { budget.check(); fail(); } catch(InterruptedIOException expected) { }
    }
    @Test public void deadlineAndThreadCancellationStopProbing() throws Exception {
        AtomicLong now=new AtomicLong(); HeaderBudget budget=new HeaderBudget(1000,100,now::get);
        now.set(99); budget.check(); now.set(100);
        try { budget.check(); fail(); } catch(InterruptedIOException expected) { }
        HeaderBudget other=new HeaderBudget(1000,100,()->0);
        Thread.currentThread().interrupt();
        try { other.check(); fail(); } catch(InterruptedIOException expected) { assertTrue(Thread.currentThread().isInterrupted()); }
        finally { Thread.interrupted(); }
    }
    @Test public void changedPreparationGenerationCancelsBetweenReads() throws Exception {
        java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();
        HeaderBudget budget=new HeaderBudget(1000,100,()->0,cancelled::get);
        budget.check(); cancelled.set(true);
        try { budget.allowance(100); fail(); } catch(InterruptedIOException expected) { assertFalse(Thread.currentThread().isInterrupted()); }
    }
}
