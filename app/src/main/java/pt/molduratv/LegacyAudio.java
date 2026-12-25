package pt.molduratv;

/** Sound of old digital cameras, always decoded to 16-bit little-endian PCM so no device codec is needed. */
enum LegacyAudio {
    PCM_U8,PCM_S8,PCM_S16LE,PCM_S16BE,MULAW,ALAW,IMA_WAV,MS_ADPCM,IMA_QT;
    private static final int[] STEPS={7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,
        724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767};
    private static final int[] SHIFTS={-1,-1,-1,-1,2,4,6,8},ADAPT={230,230,230,230,307,409,512,614,768,614,512,409,307,230,230,230};
    private static final int[] FIRST={256,512,0,192,240,460,392},SECOND={0,-256,0,64,0,-208,-232};
    /** Smallest number of bytes that can be decoded on its own. */
    int unit(int channels,int blockAlign) {
        return switch(this) { case PCM_S16LE,PCM_S16BE -> 2*channels; case IMA_WAV,MS_ADPCM -> blockAlign; case IMA_QT -> 34*channels; default -> channels; };
    }
    int frames(int bytes,int channels,int blockAlign) {
        int unit=unit(channels,blockAlign),whole=bytes/unit,rest=bytes%unit;
        return switch(this) {
            case IMA_QT -> whole*64;
            case IMA_WAV -> whole*imaFrames(unit,channels)+(rest>=4*channels?imaFrames(rest,channels):0);
            case MS_ADPCM -> whole*msFrames(unit,channels)+(rest>=7*channels?msFrames(rest,channels):0);
            default -> whole;
        };
    }
    private static int imaFrames(int bytes,int channels) { return 1+(bytes-4*channels)/(4*channels)*8; }
    private static int msFrames(int bytes,int channels) { return 2+(bytes-7*channels)*2/channels; }
    byte[] decode(byte[] in,int length,int channels,int blockAlign) { return decode(in,length,channels,blockAlign,new int[channels][]); }
    /** memory carries the exact level of each channel from one piece to the next (ima4 only). */
    byte[] decode(byte[] in,int length,int channels,int blockAlign,int[][] memory) {
        int frames=frames(length,channels,blockAlign); short[] out=new short[frames*channels];
        int unit=unit(channels,blockAlign);
        switch(this) {
            case PCM_U8 -> { for(int i=0;i<out.length;i++) out[i]=(short)(((in[i]&255)-128)<<8); }
            case PCM_S8 -> { for(int i=0;i<out.length;i++) out[i]=(short)(in[i]<<8); }
            case PCM_S16LE -> { for(int i=0;i<out.length;i++) out[i]=(short)(in[2*i]&255|in[2*i+1]<<8); }
            case PCM_S16BE -> { for(int i=0;i<out.length;i++) out[i]=(short)(in[2*i+1]&255|in[2*i]<<8); }
            case MULAW -> { for(int i=0;i<out.length;i++) out[i]=mulaw(in[i]); }
            case ALAW -> { for(int i=0;i<out.length;i++) out[i]=alaw(in[i]); }
            case IMA_QT -> { for(int block=0,at=0;block+unit<=length;block+=unit,at+=64) for(int c=0;c<channels;c++) memory[c]=quickTime(in,block+34*c,out,at*channels+c,channels,memory[c]); }
            case IMA_WAV -> { for(int block=0,at=0;length-block>=4*channels;block+=unit) { int size=Math.min(unit,length-block); ima(in,block,size,out,at,channels); at+=imaFrames(size,channels); } }
            case MS_ADPCM -> { for(int block=0,at=0;length-block>=7*channels;block+=unit) { int size=Math.min(unit,length-block); microsoft(in,block,size,out,at,channels); at+=msFrames(size,channels); } }
        }
        byte[] bytes=new byte[out.length*2];
        for(int i=0;i<out.length;i++) { bytes[2*i]=(byte)out[i]; bytes[2*i+1]=(byte)(out[i]>>8); }
        return bytes;
    }
    private static short mulaw(byte value) {
        int v=~value&255,t=((v&15)<<3)+132<<((v&112)>>4); return (short)((v&128)!=0?132-t:t-132);
    }
    private static short alaw(byte value) {
        int v=(value&255)^85,t=(v&15)<<4,segment=(v&112)>>4;
        t=segment==0?t+8:t+264<<segment-1; return (short)((v&128)!=0?t:-t);
    }
    private static int clamp(int value) { return Math.max(-32768,Math.min(32767,value)); }
    private static int s16(byte[] in,int at) { return (short)(in[at]&255|in[at+1]<<8); }
    /** state[0] is the last sample, state[1] the step index. */
    private static int step(int[] state,int nibble) {
        int step=STEPS[state[1]],delta=step>>3;
        if((nibble&1)!=0) delta+=step>>2; if((nibble&2)!=0) delta+=step>>1; if((nibble&4)!=0) delta+=step;
        state[0]=clamp((nibble&8)!=0?state[0]-delta:state[0]+delta);
        state[1]=Math.max(0,Math.min(88,state[1]+SHIFTS[nibble&7])); return state[0];
    }
    private static void ima(byte[] in,int block,int size,short[] out,int at,int channels) {
        for(int c=0;c<channels;c++) {
            int[] state={s16(in,block+4*c),Math.min(88,in[block+4*c+2]&255)}; out[at*channels+c]=(short)state[0];
            int groups=(size-4*channels)/(4*channels),frame=at+1;
            for(int g=0;g<groups;g++) for(int b=0;b<4;b++) {
                int value=in[block+4*channels+(g*channels+c)*4+b];
                out[frame++*channels+c]=(short)step(state,value&15); out[frame++*channels+c]=(short)step(state,value>>4&15);
            }
        }
    }
    /** Block headers only keep the top nine bits of the level; the previous block knows it exactly. */
    private static int[] quickTime(byte[] in,int at,short[] out,int first,int stride,int[] before) {
        int header=(in[at]&255)<<8|in[at+1]&255; int[] state={(short)(header&0xFF80),Math.min(88,header&127)};
        if(before!=null && before[1]==state[1] && Math.abs(before[0]-state[0])<=127) state=before;
        for(int i=0;i<64;i++) out[first+i*stride]=(short)step(state,i%2==0?in[at+2+i/2]&15:in[at+2+i/2]>>4&15);
        return state;
    }
    private static void microsoft(byte[] in,int block,int size,short[] out,int at,int channels) {
        int[] predictor=new int[channels],delta=new int[channels],one=new int[channels],two=new int[channels];
        for(int c=0;c<channels;c++) {
            predictor[c]=Math.min(6,in[block+c]&255); delta[c]=s16(in,block+channels+2*c);
            one[c]=s16(in,block+3*channels+2*c); two[c]=s16(in,block+5*channels+2*c);
            out[at*channels+c]=(short)two[c]; out[(at+1)*channels+c]=(short)one[c];
        }
        int position=(at+2)*channels,c=0;
        for(int i=block+7*channels;i<block+size;i++) for(int shift=4;shift>=0;shift-=4) {
            if(position>=out.length) return;
            int nibble=in[i]>>shift&15,signed=nibble>7?nibble-16:nibble;
            int value=clamp((one[c]*FIRST[predictor[c]]+two[c]*SECOND[predictor[c]]>>8)+signed*delta[c]);
            two[c]=one[c]; one[c]=value; delta[c]=Math.max(16,ADAPT[nibble]*delta[c]>>8); out[position++]=(short)value; c=(c+1)%channels;
        }
    }
}
