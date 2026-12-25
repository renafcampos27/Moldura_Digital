package pt.molduratv;

import java.util.Arrays;
import pt.molduratv.MpegTables.BitInput;

/** MPEG audio layer II in plain Java, converted from pl_mpeg by Dominic Szablewski (MIT, assets/licenses/pl_mpeg.txt). */
final class Mp2Audio {
    private static final int[] RATES={44100,48000,32000,22050,24000,16000};
    private static final int[] BITS={32,48,56,64,80,96,112,128,160,192,224,256,320,384,8,16,24,32,40,48,56,64,80,96,112,128,144,160};
    private static final float[] POWERS=new float[64];
    static { for(int i=0;i<63;i++) POWERS[i]=(float)(131072*Math.pow(2,-i/3d)); }
    private static final int[][] CLASS={{0,0,1,1,1,2,2,2,2,2,2,2,2,2},{0,0,0,0,0,0,1,1,1,2,2,2,2,2}},TABLE={{8,8,12},{27|64,27|64,27|64},{30|64,27|64,30|64}};
    private static final int[][] BANDS={{0x44,0x44,0x34,0x34,0x34,0x34,0x34,0x34,0x34,0x34,0x34,0x34},
        {0x43,0x43,0x43,0x42,0x42,0x42,0x42,0x42,0x42,0x42,0x42,0x31,0x31,0x31,0x31,0x31,0x31,0x31,0x31,0x31,0x31,0x31,0x31,0x20,0x20,0x20,0x20,0x20,0x20,0x20},
        {0x45,0x45,0x45,0x45,0x34,0x34,0x34,0x34,0x34,0x34,0x34,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24,0x24}};
    private static final int[][] ROWS={{0,1,2,17},{0,1,2,3,4,5,6,17},{0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,17},{0,1,3,5,6,7,8,9,10,11,12,13,14,15,16,17},{0,1,2,4,5,6,7,8,9,10,11,12,13,14,15,17},{0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15}};
    private static final int[] LEVELS={0,3,5,7,9,15,31,63,127,255,511,1023,2047,4095,8191,16383,32767,65535},SIZES={0,5,7,3,10,4,5,6,7,8,9,10,11,12,13,14,15,16};
    private final BitInput in=new BitInput();
    private final int[][] allocation=new int[2][32],selector=new int[2][32]; private final int[][][] factor=new int[2][32][3]; private final float[][][] sample=new float[2][32][3];
    private final float[][] history=new float[2][1024]; private final float[] sum=new float[32],window=new float[1024];
    private byte[] pending=new byte[4096]; private int stored,position;
    int channels,rate;
    Mp2Audio() { for(int i=0;i<1024;i++) window[i]=MpegTables.WINDOW[i&511]/2f; }
    void reset() { stored=0; position=0; for(float[] channel:history) Arrays.fill(channel,0); }
    /** Bytes of the frame that starts here, zero when it is not layer II. */
    private static int size(byte[] data,int at) {
        if((data[at]&255)!=0xFF || (data[at+1]&0xE0)!=0xE0) return 0;
        int version=data[at+1]>>3&3,bits=data[at+2]>>4&15,rate=data[at+2]>>2&3; if(version<2 || (data[at+1]>>1&3)!=2 || bits==0 || bits==15 || rate==3) return 0;
        boolean low=version==2; return 144000*BITS[bits-1+(low?14:0)]/RATES[rate+(low?3:0)]+(data[at+2]>>1&1);
    }
    /** Accepts any slice of the stream and returns 16-bit PCM for every frame completed by it. */
    byte[] decode(byte[] data,int offset,int length) {
        if(stored+length>pending.length) pending=Arrays.copyOf(pending,Math.max(pending.length*2,stored+length));
        System.arraycopy(data,offset,pending,stored,length); stored+=length;
        byte[] out=new byte[0]; int used=0,at=0;
        while(at+4<=stored) {
            int size=size(pending,at); if(size<24) { at++; continue; }
            if(at+size>stored) break;
            int now=(pending[at+3]>>6&3)==3?1:2; if(channels!=now) { channels=now; for(float[] channel:history) Arrays.fill(channel,0); }
            int bytes=1152*channels*2; if(used+bytes>out.length) out=Arrays.copyOf(out,Math.max(out.length*2,used+bytes));
            frame(at,size,out,used); used+=bytes; at+=size;
        }
        System.arraycopy(pending,at,pending,0,stored-at); stored-=at; return used==out.length?out:Arrays.copyOf(out,used);
    }
    private void frame(int start,int size,byte[] out,int to) {
        in.set(pending,start,start+size); in.bits(12); boolean low=in.bits(1)==0; in.bits(2); boolean check=in.bits(1)==0; int bits=in.bits(4)-1,speed=in.bits(2); in.bits(2);
        int mode=in.bits(2),joint=in.bits(2); in.bits(4); if(check) in.bits(16);
        rate=RATES[speed+(low?3:0)];
        int table=low?30|128:TABLE[CLASS[mode==3?0:1][bits]][speed],limit=table&63,bound=Math.min(limit,mode==3?0:mode==1?joint+1<<2:32); table>>=6;
        for(int band=0;band<limit;band++) { allocation[0][band]=allocation(table,band); allocation[1][band]=band<bound?allocation(table,band):allocation[0][band]; }
        for(int band=0;band<limit;band++) for(int c=0;c<channels;c++) if(allocation[c][band]!=0) selector[c][band]=in.bits(2);
        for(int band=0;band<limit;band++) for(int c=0;c<channels;c++) if(allocation[c][band]!=0) {
            int[] f=factor[c][band]; f[0]=in.bits(6);
            switch(selector[c][band]) { case 0 -> { f[1]=in.bits(6); f[2]=in.bits(6); } case 1 -> { f[1]=f[0]; f[2]=in.bits(6); } case 2 -> f[1]=f[2]=f[0]; default -> f[1]=f[2]=in.bits(6); }
        }
        for(int granule=0;granule<12;granule++) {
            int part=granule>>2;
            for(int band=0;band<32;band++) {
                if(band>=limit) { Arrays.fill(sample[0][band],0); Arrays.fill(sample[1][band],0); continue; }
                read(0,band); if(band<bound) read(1,band); else System.arraycopy(sample[0][band],0,sample[1][band],0,3);
                for(int c=0;c<channels;c++) scale(c,band,part);
            }
            for(int step=0;step<3;step++) {
                position=position-64&1023;
                for(int c=0;c<channels;c++) {
                    float[] v=history[c]; spread(sample[c],step,v,position); Arrays.fill(sum,0);
                    int d=512-(position>>1),from=position%128>>1;
                    while(from<1024) { for(int i=0;i<32;i++) sum[i]+=window[d++]*v[from++]; from+=96; d+=32; }
                    d-=480; from=1120-from;
                    while(from<1024) { for(int i=0;i<32;i++) sum[i]+=window[d++]*v[from++]; from+=96; d+=32; }
                    int target=to+2*c; for(int i=0;i<32;i++,target+=2*channels) {
                        int value=Math.max(-32768,Math.min(32767,Math.round(sum[i]*(-32768f/1073741824f)))); out[target]=(byte)value; out[target+1]=(byte)(value>>8);
                    }
                }
                to+=64*channels;
            }
        }
    }
    private int allocation(int table,int band) { int entry=BANDS[table][band]; return ROWS[entry&15][in.bits(entry>>4)]; }
    private void read(int c,int band) {
        int kind=allocation[c][band]; float[] s=sample[c][band]; if(kind==0) { s[0]=s[1]=s[2]=0; return; }
        int levels=LEVELS[kind],bits=SIZES[kind];
        if(kind==1 || kind==2 || kind==4) { int value=in.bits(bits); s[0]=value%levels; value/=levels; s[1]=value%levels; s[2]=value/levels; }
        else { s[0]=in.bits(bits); s[1]=in.bits(bits); s[2]=in.bits(bits); }
    }
    private void scale(int c,int band,int part) {
        int kind=allocation[c][band]; if(kind==0) return;
        // ISO 11172-3 divides by the number of levels; pl_mpeg rounds that to a power of two and loses precision.
        int levels=LEVELS[kind],middle=levels-1>>1; float unit=POWERS[factor[c][band][part]]/levels;
        for(int i=0;i<3;i++) sample[c][band][i]=(middle-sample[c][band][i])*unit;
    }
    private static void spread(float[][] s,int ss,float[] d,int dp) {
        float t01, t02, t03, t04, t05, t06, t07, t08, t09, t10, t11, t12,
         t13, t14, t15, t16, t17, t18, t19, t20, t21, t22, t23, t24,
         t25, t26, t27, t28, t29, t30, t31, t32, t33;

        t01 = s[0][ss] + s[31][ss]; t02 = (s[0][ss] - s[31][ss]) * 0.500602998235f;
        t03 = s[1][ss] + s[30][ss]; t04 = (s[1][ss] - s[30][ss]) * 0.505470959898f;
        t05 = s[2][ss] + s[29][ss]; t06 = (s[2][ss] - s[29][ss]) * 0.515447309923f;
        t07 = s[3][ss] + s[28][ss]; t08 = (s[3][ss] - s[28][ss]) * 0.53104259109f;
        t09 = s[4][ss] + s[27][ss]; t10 = (s[4][ss] - s[27][ss]) * 0.553103896034f;
        t11 = s[5][ss] + s[26][ss]; t12 = (s[5][ss] - s[26][ss]) * 0.582934968206f;
        t13 = s[6][ss] + s[25][ss]; t14 = (s[6][ss] - s[25][ss]) * 0.622504123036f;
        t15 = s[7][ss] + s[24][ss]; t16 = (s[7][ss] - s[24][ss]) * 0.674808341455f;
        t17 = s[8][ss] + s[23][ss]; t18 = (s[8][ss] - s[23][ss]) * 0.744536271002f;
        t19 = s[9][ss] + s[22][ss]; t20 = (s[9][ss] - s[22][ss]) * 0.839349645416f;
        t21 = s[10][ss] + s[21][ss]; t22 = (s[10][ss] - s[21][ss]) * 0.972568237862f;
        t23 = s[11][ss] + s[20][ss]; t24 = (s[11][ss] - s[20][ss]) * 1.16943993343f;
        t25 = s[12][ss] + s[19][ss]; t26 = (s[12][ss] - s[19][ss]) * 1.48416461631f;
        t27 = s[13][ss] + s[18][ss]; t28 = (s[13][ss] - s[18][ss]) * 2.05778100995f;
        t29 = s[14][ss] + s[17][ss]; t30 = (s[14][ss] - s[17][ss]) * 3.40760841847f;
        t31 = s[15][ss] + s[16][ss]; t32 = (s[15][ss] - s[16][ss]) * 10.1900081235f;

        t33 = t01 + t31; t31 = (t01 - t31) * 0.502419286188f;
        t01 = t03 + t29; t29 = (t03 - t29) * 0.52249861494f;
        t03 = t05 + t27; t27 = (t05 - t27) * 0.566944034816f;
        t05 = t07 + t25; t25 = (t07 - t25) * 0.64682178336f;
        t07 = t09 + t23; t23 = (t09 - t23) * 0.788154623451f;
        t09 = t11 + t21; t21 = (t11 - t21) * 1.06067768599f;
        t11 = t13 + t19; t19 = (t13 - t19) * 1.72244709824f;
        t13 = t15 + t17; t17 = (t15 - t17) * 5.10114861869f;
        t15 = t33 + t13; t13 = (t33 - t13) * 0.509795579104f;
        t33 = t01 + t11; t01 = (t01 - t11) * 0.601344886935f;
        t11 = t03 + t09; t09 = (t03 - t09) * 0.899976223136f;
        t03 = t05 + t07; t07 = (t05 - t07) * 2.56291544774f;
        t05 = t15 + t03; t15 = (t15 - t03) * 0.541196100146f;
        t03 = t33 + t11; t11 = (t33 - t11) * 1.30656296488f;
        t33 = t05 + t03; t05 = (t05 - t03) * 0.707106781187f;
        t03 = t15 + t11; t15 = (t15 - t11) * 0.707106781187f;
        t03 += t15;
        t11 = t13 + t07; t13 = (t13 - t07) * 0.541196100146f;
        t07 = t01 + t09; t09 = (t01 - t09) * 1.30656296488f;
        t01 = t11 + t07; t07 = (t11 - t07) * 0.707106781187f;
        t11 = t13 + t09; t13 = (t13 - t09) * 0.707106781187f;
        t11 += t13; t01 += t11;
        t11 += t07; t07 += t13;
        t09 = t31 + t17; t31 = (t31 - t17) * 0.509795579104f;
        t17 = t29 + t19; t29 = (t29 - t19) * 0.601344886935f;
        t19 = t27 + t21; t21 = (t27 - t21) * 0.899976223136f;
        t27 = t25 + t23; t23 = (t25 - t23) * 2.56291544774f;
        t25 = t09 + t27; t09 = (t09 - t27) * 0.541196100146f;
        t27 = t17 + t19; t19 = (t17 - t19) * 1.30656296488f;
        t17 = t25 + t27; t27 = (t25 - t27) * 0.707106781187f;
        t25 = t09 + t19; t19 = (t09 - t19) * 0.707106781187f;
        t25 += t19;
        t09 = t31 + t23; t31 = (t31 - t23) * 0.541196100146f;
        t23 = t29 + t21; t21 = (t29 - t21) * 1.30656296488f;
        t29 = t09 + t23; t23 = (t09 - t23) * 0.707106781187f;
        t09 = t31 + t21; t31 = (t31 - t21) * 0.707106781187f;
        t09 += t31; t29 += t09; t09 += t23; t23 += t31;
        t17 += t29; t29 += t25; t25 += t09; t09 += t27;
        t27 += t23; t23 += t19; t19 += t31;
        t21 = t02 + t32; t02 = (t02 - t32) * 0.502419286188f;
        t32 = t04 + t30; t04 = (t04 - t30) * 0.52249861494f;
        t30 = t06 + t28; t28 = (t06 - t28) * 0.566944034816f;
        t06 = t08 + t26; t08 = (t08 - t26) * 0.64682178336f;
        t26 = t10 + t24; t10 = (t10 - t24) * 0.788154623451f;
        t24 = t12 + t22; t22 = (t12 - t22) * 1.06067768599f;
        t12 = t14 + t20; t20 = (t14 - t20) * 1.72244709824f;
        t14 = t16 + t18; t16 = (t16 - t18) * 5.10114861869f;
        t18 = t21 + t14; t14 = (t21 - t14) * 0.509795579104f;
        t21 = t32 + t12; t32 = (t32 - t12) * 0.601344886935f;
        t12 = t30 + t24; t24 = (t30 - t24) * 0.899976223136f;
        t30 = t06 + t26; t26 = (t06 - t26) * 2.56291544774f;
        t06 = t18 + t30; t18 = (t18 - t30) * 0.541196100146f;
        t30 = t21 + t12; t12 = (t21 - t12) * 1.30656296488f;
        t21 = t06 + t30; t30 = (t06 - t30) * 0.707106781187f;
        t06 = t18 + t12; t12 = (t18 - t12) * 0.707106781187f;
        t06 += t12;
        t18 = t14 + t26; t26 = (t14 - t26) * 0.541196100146f;
        t14 = t32 + t24; t24 = (t32 - t24) * 1.30656296488f;
        t32 = t18 + t14; t14 = (t18 - t14) * 0.707106781187f;
        t18 = t26 + t24; t24 = (t26 - t24) * 0.707106781187f;
        t18 += t24; t32 += t18;
        t18 += t14; t26 = t14 + t24;
        t14 = t02 + t16; t02 = (t02 - t16) * 0.509795579104f;
        t16 = t04 + t20; t04 = (t04 - t20) * 0.601344886935f;
        t20 = t28 + t22; t22 = (t28 - t22) * 0.899976223136f;
        t28 = t08 + t10; t10 = (t08 - t10) * 2.56291544774f;
        t08 = t14 + t28; t14 = (t14 - t28) * 0.541196100146f;
        t28 = t16 + t20; t20 = (t16 - t20) * 1.30656296488f;
        t16 = t08 + t28; t28 = (t08 - t28) * 0.707106781187f;
        t08 = t14 + t20; t20 = (t14 - t20) * 0.707106781187f;
        t08 += t20;
        t14 = t02 + t10; t02 = (t02 - t10) * 0.541196100146f;
        t10 = t04 + t22; t22 = (t04 - t22) * 1.30656296488f;
        t04 = t14 + t10; t10 = (t14 - t10) * 0.707106781187f;
        t14 = t02 + t22; t02 = (t02 - t22) * 0.707106781187f;
        t14 += t02; t04 += t14; t14 += t10; t10 += t02;
        t16 += t04; t04 += t08; t08 += t14; t14 += t28;
        t28 += t10; t10 += t20; t20 += t02; t21 += t16;
        t16 += t32; t32 += t04; t04 += t06; t06 += t08;
        t08 += t18; t18 += t14; t14 += t30; t30 += t28;
        t28 += t26; t26 += t10; t10 += t12; t12 += t20;
        t20 += t24; t24 += t02;

        d[dp + 48] = -t33;
        d[dp + 49] = d[dp + 47] = -t21;
        d[dp + 50] = d[dp + 46] = -t17;
        d[dp + 51] = d[dp + 45] = -t16;
        d[dp + 52] = d[dp + 44] = -t01;
        d[dp + 53] = d[dp + 43] = -t32;
        d[dp + 54] = d[dp + 42] = -t29;
        d[dp + 55] = d[dp + 41] = -t04;
        d[dp + 56] = d[dp + 40] = -t03;
        d[dp + 57] = d[dp + 39] = -t06;
        d[dp + 58] = d[dp + 38] = -t25;
        d[dp + 59] = d[dp + 37] = -t08;
        d[dp + 60] = d[dp + 36] = -t11;
        d[dp + 61] = d[dp + 35] = -t18;
        d[dp + 62] = d[dp + 34] = -t09;
        d[dp + 63] = d[dp + 33] = -t14;
        d[dp + 32] = -t05;
        d[dp + 0] = t05; d[dp + 31] = -t30;
        d[dp + 1] = t30; d[dp + 30] = -t27;
        d[dp + 2] = t27; d[dp + 29] = -t28;
        d[dp + 3] = t28; d[dp + 28] = -t07;
        d[dp + 4] = t07; d[dp + 27] = -t26;
        d[dp + 5] = t26; d[dp + 26] = -t23;
        d[dp + 6] = t23; d[dp + 25] = -t10;
        d[dp + 7] = t10; d[dp + 24] = -t15;
        d[dp + 8] = t15; d[dp + 23] = -t12;
        d[dp + 9] = t12; d[dp + 22] = -t19;
        d[dp + 10] = t19; d[dp + 21] = -t20;
        d[dp + 11] = t20; d[dp + 20] = -t13;
        d[dp + 12] = t13; d[dp + 19] = -t24;
        d[dp + 13] = t24; d[dp + 18] = -t31;
        d[dp + 14] = t31; d[dp + 17] = -t02;
        d[dp + 15] = t02; d[dp + 16] = 0;
    }
}
