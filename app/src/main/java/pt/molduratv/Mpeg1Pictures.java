package pt.molduratv;

import java.util.Arrays;

/** Splits MPEG-1 video into pictures and gives each one its display time. */
final class Mpeg1Pictures {
    interface Output { void sequence(int width,int height,float pixelRatio,double fps,byte[] header); void picture(byte[] data,int offset,int length,long timeUs,boolean key); }
    private static final double[] RATES={0,24000/1001d,24,25,30000/1001d,30,50,60000/1001d,60};
    /** MPEG-1 stores the height/width shape of one pixel, unlike MPEG-2. */
    private static final float[] SHAPES={0,1,.6735f,.7031f,.7615f,.8055f,.8437f,.8935f,.9157f,.9815f,1.0255f,1.0695f,1.0950f,1.1575f,1.2015f};
    private static final long NONE=Long.MIN_VALUE;
    private final Output output;
    private byte[] buffer=new byte[256*1024]; private int length,scan;
    private int picture=-1; private long stamp=NONE,pictureStamp=NONE; private int stampFrom;
    private boolean group,started,declared; private long base=NONE; private int inGroup; private double frameUs=40000;
    Mpeg1Pictures(Output output) { this.output=output; }
    void reset() { length=scan=0; picture=-1; stamp=pictureStamp=base=NONE; group=started=false; inGroup=0; }
    /** timeUs is Long.MIN_VALUE when the packet carries no time. */
    void add(byte[] data,int offset,int size,long timeUs) {
        if(length+size>buffer.length) { if(length+size>8<<20) { reset(); return; } buffer=Arrays.copyOf(buffer,Math.max(buffer.length*2,length+size)); }
        if(timeUs!=NONE) { stamp=timeUs; stampFrom=length; }
        System.arraycopy(data,offset,buffer,length,size); length+=size; split();
    }
    void end() { if(picture>=0) emit(length); length=scan=0; picture=-1; }
    private void split() {
        while(scan+12<=length) {
            if(buffer[scan]!=0 || buffer[scan+1]!=0 || buffer[scan+2]!=1) { scan++; continue; }
            int code=buffer[scan+3]&255;
            if(code==0 || code==0xB3 || code==0xB8) {
                if(picture>=0) emit(scan);
                if(!started) { if(code!=0xB3) { scan+=4; continue; } drop(scan); started=true; }
                if(code==0xB3) sequence(scan);
                if(code==0xB8) group=true;
                if(code==0) { picture=scan; pictureStamp=NONE; if(stamp!=NONE && scan>=stampFrom) { pictureStamp=stamp; stamp=NONE; } }
            }
            scan+=4;
        }
    }
    private void drop(int bytes) { System.arraycopy(buffer,bytes,buffer,0,length-bytes); length-=bytes; scan-=bytes; stampFrom=Math.max(0,stampFrom-bytes); }
    private void sequence(int at) {
        int width=(buffer[at+4]&255)<<4|(buffer[at+5]&255)>>4,height=(buffer[at+5]&15)<<8|buffer[at+6]&255,shape=(buffer[at+7]&255)>>4,rate=buffer[at+7]&15;
        if(width==0 || height==0) return;
        double fps=rate<RATES.length && rate>0?RATES[rate]:25; frameUs=1_000_000/fps;
        if(!declared) { declared=true; output.sequence(width,height,shape>0 && shape<SHAPES.length?1/SHAPES[shape]:1,fps,Arrays.copyOfRange(buffer,at,at+12)); }
    }
    private void emit(int end) {
        int order=(buffer[picture+4]&255)<<2|(buffer[picture+5]&255)>>6,type=buffer[picture+5]>>3&7;
        if(group) { if(base!=NONE) base+=Math.round(inGroup*frameUs); inGroup=0; group=false; }
        if(pictureStamp!=NONE) base=pictureStamp-Math.round(order*frameUs); else if(base==NONE) base=0;
        inGroup++;
        output.picture(buffer,0,end,base+Math.round(order*frameUs),type==1);
        picture=-1; drop(end);
    }
}
