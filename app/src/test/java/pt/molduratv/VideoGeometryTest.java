package pt.molduratv;
import org.junit.Test;
import static org.junit.Assert.*;

public class VideoGeometryTest {
    @Test public void anamorphicAndRotatedDisplayRatiosUsePixelAspect() {
        assertEquals(16d/9,VideoGeometry.ratio(720,576,64f/45,0),0.000001);
        assertEquals(4d/3,VideoGeometry.ratio(720,576,16f/15,0),0.000001);
        assertEquals(9d/16,VideoGeometry.ratio(720,576,64f/45,90),0.000001);
        assertEquals(9d/16,VideoGeometry.ratio(1920,1080,1,270),0.000001);
    }
    @Test public void signedAndEquivalentRotationAnglesKeepPortraitGeometry() {
        for(int angle:new int[]{-90,-270,90,270,450,630})
            assertEquals(9d/16,VideoGeometry.ratio(1920,1080,1,angle),.000001);
        for(int angle:new int[]{0,180,360,-180})
            assertEquals(16d/9,VideoGeometry.ratio(1920,1080,1,angle),.000001);
    }
    @Test public void missingDimensionsDoNotInventARatio() {
        assertEquals(0,VideoGeometry.ratio(0,576,1,0),0);
        assertEquals(0,VideoGeometry.ratio(720,576,Float.NaN,0),0);
        assertEquals(0,VideoGeometry.ratio(720,576,0,0),0);
    }
}
