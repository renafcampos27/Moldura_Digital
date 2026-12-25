package pt.molduratv;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Motion JPEG movies in QuickTime containers. Any other movie returns null and stays with Media3. */
final class QuickTimeIndex {
    private static final Set<String> JPEG=new HashSet<>(Arrays.asList("jpeg","mjpa","mjpg","MJPG"));
    private interface Visitor { void box(String type,int start,int end); }
    private QuickTimeIndex() {}
    private static String code(ByteBuffer data,int at) { byte[] name=new byte[4]; for(int i=0;i<4;i++) name[i]=data.get(at+i); return new String(name,StandardCharsets.ISO_8859_1); }
    private static void boxes(ByteBuffer data,int start,int end,Visitor visitor) {
        for(int at=start;at+8<=end;) { int size=data.getInt(at); if(size<8 || size>end-at) return; visitor.box(code(data,at+4),at+8,at+size); at+=size; }
    }
    private static Map<String,int[]> children(ByteBuffer data,int[] box) { Map<String,int[]> found=new HashMap<>(); if(box!=null) boxes(data,box[0],box[1],(type,start,end)->found.putIfAbsent(type,new int[]{start,end})); return found; }
    /** A whole Motion JPEG movie. */
    static SampleIndex parse(byte[] moov) { SampleIndex index=read(moov); return index==null || index.video()==null?null:index; }
    /** Only the sound of a modern video, when Media3 would leave it silent or split it into single bytes. */
    static SampleIndex sound(byte[] moov) {
        SampleIndex index=read(moov); if(index==null || index.video()!=null || index.tracks.size()!=1) return null;
        LegacyAudio audio=index.tracks.get(0).audio; return audio==LegacyAudio.PCM_S16LE || audio==LegacyAudio.PCM_S16BE?null:index;
    }
    private static SampleIndex read(byte[] moov) {
        try {
            ByteBuffer data=ByteBuffer.wrap(moov); SampleIndex index=new SampleIndex(); List<int[]> movies=new ArrayList<>();
            boxes(data,0,moov.length,(type,start,end)->{ if(type.equals("trak")) movies.add(new int[]{start,end}); });
            for(int[] movie:movies) track(data,movie,index);
            if(index.count==0) return null;
            index.sortByOffset(); return index;
        } catch(IndexOutOfBoundsException | ArithmeticException | IllegalArgumentException damaged) { return null; }
    }
    private static void track(ByteBuffer data,int[] movie,SampleIndex index) {
        Map<String,int[]> media=children(data,children(data,movie).get("mdia"));
        Map<String,int[]> table=children(data,children(data,media.get("minf")).get("stbl"));
        int[] head=media.get("mdhd"),kind=media.get("hdlr"),description=table.get("stsd"),chunks=table.containsKey("stco")?table.get("stco"):table.get("co64"),map=table.get("stsc"),lengths=table.get("stsz"),durations=table.get("stts");
        if(head==null || kind==null || description==null || chunks==null || map==null || lengths==null || durations==null) return;
        long scale=data.getInt(head[0]+(data.get(head[0])==1?20:12))&0xFFFFFFFFL; if(scale==0) return;
        String type=code(data,kind[0]+8); int entry=description[0]+8; String codec=code(data,entry+4);
        boolean wide=!table.containsKey("stco"); int total=data.getInt(chunks[0]+4);
        if(type.equals("vide") && JPEG.contains(codec) && index.video()==null) {
            SampleIndex.Track track=new SampleIndex.Track(true,index.tracks.size()); track.mime="video/mjpeg"; track.width=data.getShort(entry+32)&0xFFFF; track.height=data.getShort(entry+34)&0xFFFF;
            if(track.width==0 || track.height==0) return;
            index.tracks.add(track); int owner=index.tracks.size()-1,fixed=data.getInt(lengths[0]+4),samples=data.getInt(lengths[0]+8);
            int sample=0,run=0,left=0; long clock=0,duration=0;
            for(int chunk=0;chunk<total && sample<samples;chunk++) {
                long offset=offset(data,chunks[0],chunk,wide);
                for(int i=perChunk(data,map[0],chunk);i>0 && sample<samples;i--,sample++) {
                    if(left==0 && run<data.getInt(durations[0]+4)) { left=data.getInt(durations[0]+8+8*run); duration=data.getInt(durations[0]+12+8*run)&0xFFFFFFFFL; run++; }
                    int size=fixed!=0?fixed:data.getInt(lengths[0]+12+4*sample); if(size<0) return;
                    if(size>0) index.add(owner,offset,size,clock*1_000_000L/scale,true);
                    offset+=size; clock+=duration; left--;
                }
            }
            index.durationUs=Math.max(index.durationUs,clock*1_000_000L/scale); track.fps=clock>0?(double)sample*scale/clock:0;
        } else if(type.equals("soun")) {
            SampleIndex.Track track=new SampleIndex.Track(false,index.tracks.size());
            int version=data.getShort(entry+16),bits=data.getShort(entry+26); track.channels=data.getShort(entry+24); track.rate=data.getInt(entry+32)>>>16;
            if(version>1 || track.channels<1 || track.channels>2 || track.rate<4000) return;
            if(version==1) track.blockAlign=data.getInt(entry+44);
            track.audio=switch(codec) {
                case "raw ","NONE","\0\0\0\0" -> bits==16?LegacyAudio.PCM_S16BE:LegacyAudio.PCM_U8;
                case "twos" -> bits==8?LegacyAudio.PCM_S8:LegacyAudio.PCM_S16BE;
                case "sowt" -> bits==8?LegacyAudio.PCM_S8:LegacyAudio.PCM_S16LE;
                case "ulaw" -> LegacyAudio.MULAW; case "alaw" -> LegacyAudio.ALAW; case "ima4" -> LegacyAudio.IMA_QT;
                case "ms\0\u0011" -> track.blockAlign>4*track.channels?LegacyAudio.IMA_WAV:null;
                case "ms\0\u0002" -> track.blockAlign>7*track.channels?LegacyAudio.MS_ADPCM:null;
                default -> null;
            };
            if(track.audio==null) return;
            index.tracks.add(track); int owner=index.tracks.size()-1,unit=track.audio.unit(track.channels,track.blockAlign),packet=track.audio.frames(unit,track.channels,track.blockAlign);
            int piece=Math.max(1,track.rate/4/packet)*unit; // A quarter of a second at most, however large the chunk.
            // Classic QuickTime counts sound frames of one byte; other writers count whole packets.
            int fixed=data.getInt(lengths[0]+4); boolean packets=packet>1 && fixed>1;
            for(int chunk=0;chunk<total;chunk++) {
                long offset=offset(data,chunks[0],chunk,wide),amount=perChunk(data,map[0],chunk),bytes=packets?amount*fixed:amount/packet*unit;
                while(bytes>0) { int size=(int)Math.min(piece,bytes); index.add(owner,offset,size,index.advance(track,size),true); offset+=size; bytes-=size; }
            }
        }
    }
    private static long offset(ByteBuffer data,int table,int chunk,boolean wide) { return wide?data.getLong(table+8+8*chunk):data.getInt(table+8+4*chunk)&0xFFFFFFFFL; }
    private static int perChunk(ByteBuffer data,int table,int chunk) {
        int entries=data.getInt(table+4),low=0,high=entries-1; // First chunk numbers start at one and only grow.
        while(low<high) { int middle=(low+high+1)>>>1; if(data.getInt(table+8+12*middle)<=chunk+1) low=middle; else high=middle-1; }
        return data.getInt(table+12+12*low);
    }
}
