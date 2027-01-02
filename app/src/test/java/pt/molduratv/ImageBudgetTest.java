package pt.molduratv;
import org.junit.Test;
import static org.junit.Assert.*;
public class ImageBudgetTest {
    private static int auto(int width,int height,long megabytes) { return ImageBudget.sample(width,height,false,4,1920,1080,false,ImageBudget.bytes(megabytes<<20,true,false,ImageBudget.AUTOMATIC),ImageBudget.AUTOMATIC); }
    @Test public void commonCamerasFillTheScreenOnACommonBox() {
        int[][] cameras={{4000,3000},{4032,3024},{4608,3456},{4608,2592},{5184,3888},{5184,3456},{6000,4000},{3264,2448},{3648,2736}};
        for(int[] c:cameras) { int s=auto(c[0],c[1],192); assertTrue(c[0]+"x"+c[1]+" / "+s,c[0]/s>=1920 || c[1]/s>=1080); }
    }
    @Test public void neverBeyondTheMemoryShare() {
        for(long heap:new long[]{16,64,128,192,256,512}) for(boolean paired:new boolean[]{true,false}) for(boolean wide:new boolean[]{true,false}) for(int quality=0;quality<3;quality++) for(int[] size:new int[][]{{4000,3000},{3000,4000},{12000,9000},{20000,1000},{640,480}}) {
            long budget=ImageBudget.bytes(heap<<20,paired,wide,quality); int s=ImageBudget.sample(size[0],size[1],true,8,1920,1080,false,budget,quality);
            assertTrue((long)(size[0]/s)*(size[1]/s)*8<=budget); assertTrue(Math.max(size[0],size[1])/s<=4096); assertEquals(1,Integer.bitCount(s));
        }
        assertTrue(ImageBudget.bytes(192L<<20,true,false,0)<ImageBudget.bytes(192L<<20,false,false,0)); assertEquals(32L<<20,ImageBudget.bytes(4096L<<20,false,false,ImageBudget.NATIVE)); assertEquals(64L<<20,ImageBudget.bytes(4096L<<20,false,true,ImageBudget.AUTOMATIC));
    }
    @Test public void noMoreThanTheScreenShows() {
        long plenty=1L<<30;
        assertEquals(2,ImageBudget.sample(3840,2160,false,4,1920,1080,false,plenty,0)); assertEquals(1,ImageBudget.sample(3800,2000,false,4,1920,1080,true,plenty,0));
        assertEquals("on its side it is 1080 wide at most",2,ImageBudget.sample(4000,3000,true,4,1920,1080,false,plenty,0)); assertEquals(1,ImageBudget.sample(640,480,false,4,1920,1080,false,plenty,0));
    }
    @Test public void qualityProfiles() {
        long plenty=1L<<30;
        assertEquals("economy stays small",4,ImageBudget.sample(4000,3000,false,4,1920,1080,false,plenty,ImageBudget.ECONOMY)); assertEquals(1,ImageBudget.sample(3648,2736,false,4,1920,1080,false,plenty,ImageBudget.NATIVE));
    }
}
