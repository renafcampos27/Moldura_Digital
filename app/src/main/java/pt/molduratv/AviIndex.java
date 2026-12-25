package pt.molduratv;

import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** AVI headers and idx1 of old cameras. Files that Media3 already plays are left to Media3. */
final class AviIndex {
    private static final Set<String> JPEG=new HashSet<>(Arrays.asList("MJPG","JPEG","AVRN","DMB1","IJPG","MJPA"));
    private static final Set<String> MPEG4=new HashSet<>(Arrays.asList("MP4V","M4S2","MP4S","SEDG","DM4V","3IV2","RMP4","3VID","DIVX","DX50","FMP4","XVID"));
    private static final Set<String> KNOWN=new HashSet<>(Arrays.asList("3VID","DIVX","DX50","FMP4","XVID"));
    private AviIndex() {}
    private static String code(ByteBuffer data,int at) { byte[] name=new byte[4]; for(int i=0;i<4;i++) name[i]=data.get(at+i); return new String(name,StandardCharsets.ISO_8859_1); }
    /** Receives the body of LIST hdrl; null when the file needs no special handling. */
    static SampleIndex header(byte[] body) {
        try {
            ByteBuffer data=ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN); SampleIndex index=new SampleIndex();
            boolean special=false; int stream=0;
            for(int at=0;at+8<=body.length;) {
                int size=data.getInt(at+4); if(size<0) return null;
                if(code(data,at).equals("LIST") && size>=4 && code(data,at+8).equals("strl")) special|=stream(data,at+12,Math.min(body.length,at+8+size),stream++,index);
                at+=8+size+(size&1); if(at<0) return null;
            }
            return special && index.video()!=null?index:null;
        } catch(IndexOutOfBoundsException | ArithmeticException damaged) { return null; }
    }
    private static boolean stream(ByteBuffer data,int at,int end,int number,SampleIndex index) {
        int header=-1,format=-1,length=0;
        while(at+8<=end) {
            int size=data.getInt(at+4); if(size<0) return false; String name=code(data,at);
            if(name.equals("strh")) header=at+8; if(name.equals("strf")) { format=at+8; length=size; }
            at+=8+size+(size&1);
        }
        if(header<0 || format<0) return false;
        String type=code(data,header);
        long scale=data.getInt(header+20)&0xFFFFFFFFL,ticks=data.getInt(header+24)&0xFFFFFFFFL;
        if(type.equals("vids") && length>=20 && index.video()==null) {
            String codec=code(data,format+16).toUpperCase(Locale.ROOT); if(!JPEG.contains(codec) && !MPEG4.contains(codec)) return false;
            SampleIndex.Track track=new SampleIndex.Track(true,number); track.width=data.getInt(format+4); track.height=Math.abs(data.getInt(format+8));
            if(track.width<=0 || track.height<=0 || scale==0 || ticks==0) return false;
            track.mime=JPEG.contains(codec)?"video/mjpeg":"video/mp4v-es"; track.scale=scale; track.ticks=ticks; track.fps=(double)ticks/scale; track.declared=data.getInt(header+32)&0xFFFFFFFFL;
            index.tracks.add(track); return !KNOWN.contains(codec);
        }
        if(type.equals("auds") && length>=14) {
            SampleIndex.Track track=new SampleIndex.Track(false,number); int tag=data.getShort(format)&0xFFFF,bits=length>=16?data.getShort(format+14):8;
            track.channels=data.getShort(format+2); track.rate=data.getInt(format+4); track.bytesPerSecond=data.getInt(format+8); track.blockAlign=data.getShort(format+12)&0xFFFF;
            if(track.channels<1 || track.channels>2 || track.rate<4000 || track.rate>192000) return false;
            boolean special=true;
            switch(tag) {
                case 1 -> { track.audio=bits==8?LegacyAudio.PCM_U8:bits==16?LegacyAudio.PCM_S16LE:null; special=false; }
                case 2 -> track.audio=track.blockAlign>7*track.channels?LegacyAudio.MS_ADPCM:null;
                case 6 -> track.audio=LegacyAudio.ALAW;
                case 7 -> track.audio=LegacyAudio.MULAW;
                case 0x11 -> track.audio=track.blockAlign>4*track.channels?LegacyAudio.IMA_WAV:null;
                case 0x50 -> { track.mime="audio/mpeg-L2"; }
                case 0x55 -> { track.mime="audio/mpeg"; special=false; }
                default -> { return false; }
            }
            if(track.audio==null && track.mime==null || track.mime!=null && track.bytesPerSecond<=0) return false;
            index.tracks.add(track); return special;
        }
        return false;
    }
    /** Track position for a chunk such as 00dc or 01wb; -1 when it is not picture or sound. */
    static int track(SampleIndex index,byte[] data,int at) {
        int high=Character.digit(data[at],16),low=Character.digit(data[at+1],16); if(high<0 || low<0) return -1;
        boolean video=data[at+2]=='d' && (data[at+3]=='c' || data[at+3]=='b'),audio=data[at+2]=='w' && data[at+3]=='b';
        for(int i=0;i<index.tracks.size();i++) { SampleIndex.Track track=index.tracks.get(i); if(track.stream==high*16+low && (track.video?video:audio)) return i; }
        return -1;
    }
    /** movi is the position of the "movi" name, from which most cameras count. */
    static boolean entries(SampleIndex index,byte[] idx1,long movi) {
        ByteBuffer data=ByteBuffer.wrap(idx1).order(ByteOrder.LITTLE_ENDIAN); if(idx1.length<16) return false;
        long base=(data.getInt(8)&0xFFFFFFFFL)>=movi?0:movi;
        for(int at=0;at+16<=idx1.length;at+=16) {
            int track=track(index,idx1,at); if(track<0) continue;
            int size=data.getInt(at+12); if(size<0) return false;
            long time=index.advance(index.tracks.get(track),size);
            // An empty entry repeats the previous picture: only the clock moves.
            if(size>0) index.add(track,base+(data.getInt(at+8)&0xFFFFFFFFL)+8,size,time,!index.tracks.get(track).video || index.tracks.get(track).mime.equals("video/mjpeg") || (data.getInt(at+4)&16)!=0);
        }
        for(int i=0;i<index.count;i++) if(index.tracks.get(index.owners[i]).video) return true;
        return false;
    }
}
