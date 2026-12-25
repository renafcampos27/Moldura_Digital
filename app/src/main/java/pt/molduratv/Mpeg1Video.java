package pt.molduratv;

import java.util.Arrays;
import pt.molduratv.MpegTables.*;

/** MPEG-1 video in plain Java, converted from pl_mpeg by Dominic Szablewski (MIT, assets/licenses/pl_mpeg.txt). */
final class Mpeg1Video {
    static final class Picture { byte[] y,cb,cr; long timeUs; }
    private static final int I=1,P=2,B=3;
    private final BitInput in=new BitInput();
    private final int[] intra=new int[64],inter=new int[64],block=new int[64],dc=new int[3];
    int width,height,stride,rows;
    private int columns,macroblocks,type,address,row,column,quantizer,kind,references;
    private boolean first,closed;
    private boolean forwardSet,backwardSet,forwardFull,backwardFull; private int forwardSize,backwardSize,forwardH,forwardV,backwardH,backwardV;
    private Picture current,forward,backward;
    void reset() { references=0; closed=false; }
    /** Takes one coded picture; returns the picture to show now, or null while a later one is still needed. */
    Picture decode(byte[] data,int length,long timeUs) {
        Picture shown=null;
        for(int at=0;at+4<=length;at++) {
            if(data[at]!=0 || data[at+1]!=0 || data[at+2]!=1) continue;
            int code=data[at+3]&255; in.set(data,at+4,length);
            if(code==0xB3) sequence();
            else if(code==0xB8) { in.bits(25); closed=in.bits(1)==1; }
            else if(code==0xB7) { shown=references>0?backward:null; references=0; return shown; }
            else if(code==0 && columns>0) { shown=picture(data,length,timeUs); return shown; }
            at+=3;
        }
        return shown;
    }
    private void sequence() {
        int w=in.bits(12),h=in.bits(12); if(w==0 || h==0 || w*h>1920*1088) return; // A damaged size must not exhaust the memory.
        in.bits(8); in.bits(19); in.bits(11);
        matrix(intra,MpegTables.INTRA); matrix(inter,MpegTables.INTER);
        if(w==width && h==height) return;
        width=w; height=h; columns=w+15>>4; rows=h+15>>4; stride=columns*16; macroblocks=columns*rows; references=0;
        current=create(); forward=create(); backward=create();
    }
    private void matrix(int[] target,int[] standard) {
        if(in.bits(1)==1) for(int i=0;i<64;i++) target[MpegTables.ZIGZAG[i]]=in.bits(8); else System.arraycopy(standard,0,target,0,64);
    }
    private Picture create() {
        Picture picture=new Picture(); int size=macroblocks*256; picture.y=new byte[size]; picture.cb=new byte[size/4]; picture.cr=new byte[size/4];
        Arrays.fill(picture.cb,(byte)128); Arrays.fill(picture.cr,(byte)128); return picture;
    }
    private Picture picture(byte[] data,int length,long timeUs) {
        in.bits(10); type=in.bits(3); in.bits(16); if(type<I || type>B) return null;
        if(type!=I) { forwardFull=in.bits(1)==1; int size=in.bits(3); if(size==0) return null; forwardSize=size-1; }
        if(type==B) { backwardFull=in.bits(1)==1; int size=in.bits(3); if(size==0) return null; backwardSize=size-1; }
        // After a seek, pictures that lean on something never decoded would only show noise.
        if(type==P && references==0 || type==B && references<(closed?1:2)) return null;
        Picture spare=forward; if(type!=B) forward=backward;
        current.timeUs=timeUs;
        for(int at=in.position>>3;at+4<=length;at++) {
            if(data[at]!=0 || data[at+1]!=0 || data[at+2]!=1) continue;
            int code=data[at+3]&255; if(code>=1 && code<=0xAF) { in.set(data,at+4,length); slice(code); if(address>=macroblocks-1) break; at=Math.max(at+3,(in.position>>3)-1); }
        }
        if(type==B) return current;
        backward=current; current=spare; boolean ready=references>0; references++; return ready?forward:null;
    }
    private void slice(int number) {
        first=true; address=(number-1)*columns-1; forwardH=forwardV=backwardH=backwardV=0; Arrays.fill(dc,128);
        quantizer=in.bits(5); while(in.bits(1)==1) in.bits(8);
        do macroblock(); while(address<macroblocks-1 && in.position<in.end && in.peek(23)!=0);
    }
    private void macroblock() {
        int start=in.position,increment=0,step=MpegTables.INCREMENT.read(in);
        while(step==34 && in.position<in.end) step=MpegTables.INCREMENT.read(in);
        while(step==35 && in.position<in.end) { increment+=33; step=MpegTables.INCREMENT.read(in); }
        increment+=step;
        if(in.position==start || increment<=0) { in.position=in.end; return; }
        if(first) { first=false; address+=increment; }
        else {
            if(address+increment>=macroblocks) { in.position=in.end; return; }
            if(increment>1) { Arrays.fill(dc,128); if(type==P) forwardH=forwardV=0; }
            while(increment-->1) { address++; row=address/columns; column=address%columns; predict(); }
            address++;
        }
        row=address/columns; column=address%columns; if(row>=rows) { in.position=in.end; return; }
        kind=(type==I?MpegTables.TYPE_I:type==P?MpegTables.TYPE_P:MpegTables.TYPE_B).read(in);
        boolean inside=(kind&1)!=0; forwardSet=(kind&8)!=0; backwardSet=(kind&4)!=0;
        if((kind&16)!=0) quantizer=in.bits(5);
        if(inside) forwardH=forwardV=backwardH=backwardV=0; else { Arrays.fill(dc,128); vectors(); predict(); }
        int pattern=(kind&2)!=0?MpegTables.PATTERN.read(in):inside?63:0;
        for(int i=0;i<6;i++) if((pattern&32>>i)!=0) block(i,inside);
    }
    private void vectors() {
        if(forwardSet) { forwardH=vector(forwardSize,forwardH); forwardV=vector(forwardSize,forwardV); } else if(type==P) forwardH=forwardV=0;
        if(backwardSet) { backwardH=vector(backwardSize,backwardH); backwardV=vector(backwardSize,backwardV); }
    }
    private int vector(int size,int motion) {
        int scale=1<<size,code=MpegTables.MOTION.read(in),delta=code;
        if(code!=0 && scale!=1) { delta=(Math.abs(code)-1<<size)+in.bits(size)+1; if(code<0) delta=-delta; }
        motion+=delta; if(motion>(scale<<4)-1) motion-=scale<<5; else if(motion<-(scale<<4)) motion+=scale<<5; return motion;
    }
    private void predict() {
        int h=forwardFull?forwardH*2:forwardH,v=forwardFull?forwardV*2:forwardV;
        if(type!=B) { copy(forward,h,v,false); return; }
        int bh=backwardFull?backwardH*2:backwardH,bv=backwardFull?backwardV*2:backwardV;
        if(forwardSet) { copy(forward,h,v,false); if(backwardSet) copy(backward,bh,bv,true); } else copy(backward,bh,bv,false);
    }
    private void copy(Picture from,int h,int v,boolean mix) {
        move(from.y,current.y,h,v,16,mix); move(from.cr,current.cr,h/2,v/2,8,mix); move(from.cb,current.cb,h/2,v/2,8,mix);
    }
    private void move(byte[] s,byte[] d,int h,int v,int size,boolean mix) {
        int wide=columns*size,from=(row*size+(v>>1))*wide+column*size+(h>>1),to=(row*wide+column)*size,limit=wide*(rows*size-size+1)-size;
        boolean oddH=(h&1)==1,oddV=(v&1)==1;
        if(from<0 || from>limit || to>limit || (oddH || oddV) && from+(size-1+(oddV?1:0))*wide+size-1+(oddH?1:0)>=s.length) return;
        if(!mix && !oddH && !oddV) { for(int y=0;y<size;y++,from+=wide,to+=wide) System.arraycopy(s,from,d,to,size); return; }
        for(int y=0;y<size;y++,from+=wide,to+=wide) for(int x=0;x<size;x++) {
            int a=from+x,value=s[a]&255;
            if(oddH && oddV) value=value+(s[a+1]&255)+(s[a+wide]&255)+(s[a+wide+1]&255)+2>>2; else if(oddH) value=value+(s[a+1]&255)+1>>1; else if(oddV) value=value+(s[a+wide]&255)+1>>1;
            d[to+x]=(byte)(mix?(d[to+x]&255)+value+1>>1:value);
        }
    }
    private void block(int index,boolean inside) {
        int n=0; int[] matrix=inter,b=block;
        if(inside) {
            int plane=index>3?index-3:0,size=(plane==0?MpegTables.DC_LUMA:MpegTables.DC_CHROMA).read(in),value=dc[plane];
            if(size>0) { int difference=in.bits(size); value+=(difference&1<<size-1)!=0?difference:(-1<<size)+difference+1; }
            dc[plane]=value; b[0]=value<<8; matrix=intra; n=1;
        }
        while(true) {
            int code=MpegTables.COEFFICIENT.read(in),run,level;
            if(code==1 && n>0 && in.bits(1)==0) break;
            if(code==-1) { run=in.bits(6); level=in.bits(8); if(level==0) level=in.bits(8); else if(level==128) level=in.bits(8)-256; else if(level>128) level-=256; }
            else { run=code>>8&255; level=code&255; if(in.bits(1)==1) level=-level; }
            n+=run; if(n>=64 || in.position>=in.end) { Arrays.fill(b,0); return; }
            int at=MpegTables.ZIGZAG[n++]; level*=2; if(!inside) level+=level<0?-1:1;
            level=level*quantizer*matrix[at]>>4; if((level&1)==0) level-=level>0?1:-1;
            b[at]=Math.max(-2048,Math.min(2047,level))*MpegTables.SCALE[at];
        }
        byte[] d; int wide,to;
        if(index<4) { d=current.y; wide=stride; to=(row*stride+column)*16+(index&1)*8+(index>>1)*8*stride; }
        else { d=index==4?current.cb:current.cr; wide=stride/2; to=row*stride*4+column*8; }
        if(n==1) {
            int value=b[0]+128>>8; b[0]=0;
            if(inside) { byte flat=clamp(value); for(int y=0;y<8;y++,to+=wide) Arrays.fill(d,to,to+8,flat); }
            else for(int y=0;y<8;y++,to+=wide) for(int x=0;x<8;x++) d[to+x]=clamp((d[to+x]&255)+value);
            return;
        }
        transform(b);
        if(inside) for(int y=0,i=0;y<8;y++,to+=wide) for(int x=0;x<8;x++) d[to+x]=clamp(b[i++]);
        else for(int y=0,i=0;y<8;y++,to+=wide) for(int x=0;x<8;x++) d[to+x]=clamp((d[to+x]&255)+b[i++]);
        Arrays.fill(b,0);
    }
    private static byte clamp(int value) { return (byte)(value<0?0:Math.min(value,255)); }
    private static void transform(int[] b) {
        for(int i=0;i<8;i++) line(b,i,8,0,0);
        for(int i=0;i<64;i+=8) line(b,i,1,128,8);
    }
    private static void line(int[] b,int i,int step,int round,int shift) {
        int s1=b[i+step],s2=b[i+2*step],s3=b[i+3*step],s5=b[i+5*step],s6=b[i+6*step],s7=b[i+7*step],m0=b[i],b1=b[i+4*step];
        int b3=s2+s6,b4=s5-s3,one=s1+s7,two=s3+s5,b6=s1-s7,b7=one+two;
        int x4=(b6*473-b4*196+128>>8)-b7,x0=x4-((one-two)*362+128>>8),x1=m0-b1,x2=((s2-s6)*362+128>>8)-b3,x3=m0+b1;
        int y3=x1+x2,y4=x3+b3,y5=x1-x2,y6=x3-b3,y7=-x0-(b4*473+b6*196+128>>8);
        b[i]=b7+y4+round>>shift; b[i+step]=x4+y3+round>>shift; b[i+2*step]=y5-x0+round>>shift; b[i+3*step]=y6-y7+round>>shift;
        b[i+4*step]=y6+y7+round>>shift; b[i+5*step]=x0+y5+round>>shift; b[i+6*step]=y3-x4+round>>shift; b[i+7*step]=y4-b7+round>>shift;
    }
    /** Android bitmap order (red in the lowest byte); out needs width x height entries. The rows are shared by the processor cores. */
    void colours(Picture picture,int[] out) { java.util.stream.IntStream.range(0,4).parallel().forEach(part->colours(picture,out,height*part/4,height*(part+1)/4)); }
    private void colours(Picture picture,int[] out,int from,int to) {
        for(int y=from,at=from*width;y<to;y++) {
            int luma=y*stride,chroma=(y>>1)*(stride>>1);
            for(int x=0;x<width;x+=2,chroma++) {
                int cr=(picture.cr[chroma]&255)-128,cb=(picture.cb[chroma]&255)-128,r=cr*104597>>16,g=cb*25674+cr*53278>>16,b=cb*132201>>16;
                int light=((picture.y[luma+x]&255)-16)*76309>>16; out[at++]=0xFF000000|limit(light+b)<<16|limit(light-g)<<8|limit(light+r);
                if(x+1<width) { light=((picture.y[luma+x+1]&255)-16)*76309>>16; out[at++]=0xFF000000|limit(light+b)<<16|limit(light-g)<<8|limit(light+r); }
            }
        }
    }
    private static int limit(int value) { return value<0?0:Math.min(value,255); }
}
