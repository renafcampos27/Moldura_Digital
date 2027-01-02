package pt.molduratv;

import org.junit.Test;
import static org.junit.Assert.*;

public class LongSessionTest {
    private static MediaEntry photo(String uri) { return new MediaEntry(uri,"a.jpg","image/jpeg",1,10); }
    @Test public void aFileThatIsAwayIsTriedAgainAndADamagedOneIsNot() {
        SessionHealth health=new SessionHealth();
        health.failed("damaged",false); assertTrue(health.hopeless(photo("damaged"))); assertFalse(health.missed()); assertEquals(-1,health.early());
        health.failed("away",true); assertFalse(health.hopeless(photo("away"))); assertTrue(health.missed());
        health.failed("away",true); assertFalse(health.hopeless(photo("away")));
        health.failed("away",true); assertTrue("it is there and never opens",health.hopeless(photo("away")));
        health.sourcesChanged(); assertFalse(health.hopeless(photo("away"))); assertFalse(health.hopeless(photo("damaged")));
    }
    @Test public void oneEarlyLookForManyFailuresAndLaterEachTime() {
        SessionHealth health=new SessionHealth(); assertEquals(SessionHealth.REGULAR,health.looked());
        long expected=SessionHealth.FIRST;
        for(int round=0;round<8;round++) {
            health.failed("file"+round,true); assertEquals(expected,health.early());
            health.failed("other"+round,true); assertEquals("already on its way",-1,health.early());
            assertEquals(SessionHealth.REGULAR,health.looked()); assertFalse(health.missed()); expected=Math.min(SessionHealth.REGULAR,expected*2);
        }
        health.looked(); health.failed("new",true); assertEquals("a quiet spell starts again",SessionHealth.FIRST,health.early());
    }
    @Test public void aHeldButtonGoesFurtherButNeverFloodsThePlayer() {
        SeekPace pace=new SeekPace(); long hour=3_600_000,total=0; int asked=0;
        assertEquals(10_000,pace.step(0,1000,hour)); assertEquals("quick presses all count",10_000,pace.step(0,1050,hour));
        for(long held=500;held<=10_000;held+=50) { long step=pace.step(held,10_000+held,hour); if(step>0) asked++; total+=step; }
        assertTrue("asked "+asked,asked<=39); assertTrue("moved "+total,total>=20*60_000L);
        SeekPace shorter=new SeekPace(); for(long held=500;held<=10_000;held+=250) assertEquals(10_000,shorter.step(held,20_000+held,180_000));
        assertEquals("unknown duration",10_000,new SeekPace().step(9000,50_000,-1));
    }
    @Test public void anyCollectionIsCrossedInAboutTwentySeconds() {
        for(int count:new int[]{30,100,1000,3000,20000}) {
            SeekPace pace=new SeekPace(); int at=0,calm=0; long held=500; for(;at<count && held<60_000;held+=50) { int step=pace.contents(held,10_000+held,count); at+=step; if(held<1500) calm=at; }
            assertTrue(count+" in "+held,held<=22_000); assertTrue("precise at first",calm<=4);
        }
    }
    @Test public void onlyAVideoLeftHalfwayKeepsItsPlace() {
        assertEquals(2_400_000,SessionPosition.worthKeeping(2_400_000,3_600_000));
        assertEquals(0,SessionPosition.worthKeeping(20_000,3_600_000)); assertEquals(0,SessionPosition.worthKeeping(3_590_000,3_600_000));
        assertEquals("unknown duration",0,SessionPosition.worthKeeping(60_000,Long.MIN_VALUE+1));
    }
}
