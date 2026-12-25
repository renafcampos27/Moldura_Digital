package pt.molduratv;

import androidx.media3.extractor.*;
import androidx.media3.extractor.mp4.Mp4Extractor;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Finds the movie description, usually at the end of old files. Other movies go to Media3, with old sound added when it would be missing. */
@androidx.media3.common.util.UnstableApi
final class OldQuickTimeExtractor extends IndexedExtractor {
    private static final Set<String> FRONT=new HashSet<>(Arrays.asList("moov","mdat","wide","skip","free","pnot"));
    private static final int MAX_MOVIE=32<<20;
    private final Extractor modern;
    private boolean decided; private Extractor delegate;
    private boolean side,sounding,pictureEnded; private int nextSound; private long pictureTime,resume=-1;
    OldQuickTimeExtractor(Extractor modern) { this.modern=modern; }
    private static String name(byte[] data,int at) { return new String(data,at,4,StandardCharsets.ISO_8859_1); }
    @Override public boolean sniff(ExtractorInput input) throws IOException {
        byte[] top=new byte[12]; if(!input.peekFully(top,0,12,true)) return false;
        String type=name(top,4); return type.equals("ftyp")?name(top,8).equals("qt  "):FRONT.contains(type);
    }
    @Override public int read(ExtractorInput input,PositionHolder holder) throws IOException {
        if(delegate!=null) return side?together(input,holder):delegate.read(input,holder);
        if(decided) return readIndexed(input,holder);
        byte[] head=new byte[16]; long start=input.getPosition();
        if(!input.readFully(head,0,8,true)) return leave(input,holder);
        long size=(head[0]&255L)<<24|(head[1]&255)<<16|(head[2]&255)<<8|head[3]&255; int header=8;
        if(size==1) { input.readFully(head,8,8); header=16; size=0; for(int i=8;i<16;i++) size=size<<8|head[i]&255; }
        if(size<header || input.getLength()!=-1 && size>input.getLength()-start) return leave(input,holder);
        if(name(head,4).equals("moov")) {
            if(size>MAX_MOVIE) return leave(input,holder);
            byte[] movie=new byte[(int)size-header]; input.readFully(movie,0,movie.length); index=QuickTimeIndex.parse(movie);
            if(index==null) {
                index=QuickTimeIndex.sound(movie); side=index!=null; if(side) register("video/quicktime",1000);
                return leave(input,holder);
            }
            decided=true; start("video/quicktime",true,0); return RESULT_CONTINUE;
        }
        return reach(input,holder,start+size)?RESULT_CONTINUE:RESULT_SEEK;
    }
    private int leave(ExtractorInput input,PositionHolder holder) {
        delegate=modern; delegate.init(side?new PictureOnly():output);
        if(input.getPosition()==0) return RESULT_CONTINUE;
        holder.position=0; return RESULT_SEEK;
    }
    /** Reads picture and sound in turns, about one second at a time, because old files keep them apart. */
    private int together(ExtractorInput input,PositionHolder holder) throws IOException {
        boolean left=nextSound<index.count; if(left && !sounding) sounding=pictureEnded || index.times[nextSound]<=pictureTime+200_000;
        if(sounding && (!left || !pictureEnded && index.times[nextSound]>pictureTime+1_200_000)) sounding=false;
        if(sounding) {
            if(resume<0) resume=input.getPosition();
            long offset=index.offsets[nextSound]; int size=index.sizes[nextSound];
            if(input.getLength()!=-1 && offset+size>input.getLength()) { nextSound=index.count; return RESULT_CONTINUE; }
            if(!reach(input,holder,offset)) return RESULT_SEEK;
            deliver(input,index.owners[nextSound],size,index.times[nextSound],true); nextSound++; return RESULT_CONTINUE;
        }
        if(pictureEnded) return RESULT_END_OF_INPUT;
        if(resume>=0) { long back=resume; resume=-1; if(input.getPosition()!=back) { holder.position=back; return RESULT_SEEK; } }
        int result=delegate.read(input,holder); if(result==RESULT_END_OF_INPUT) { pictureEnded=true; return RESULT_CONTINUE; }
        return result;
    }
    private final class PictureOnly implements ExtractorOutput {
        @Override public TrackOutput track(int id,int type) {
            if(type==androidx.media3.common.C.TRACK_TYPE_AUDIO) return new DiscardingTrackOutput();
            TrackOutput real=output.track(id,type);
            return new ForwardingTrackOutput(real) {
                @Override public void sampleMetadata(long timeUs,int flags,int size,int offset,CryptoData crypto) { pictureTime=Math.max(pictureTime,timeUs); super.sampleMetadata(timeUs,flags,size,offset,crypto); }
            };
        }
        @Override public void endTracks() { output.endTracks(); }
        @Override public void seekMap(SeekMap map) { output.seekMap(map); }
    }
    @Override public void seek(long position,long timeUs) {
        if(delegate==null) { restart(position); return; }
        delegate.seek(position,timeUs); if(!side) return;
        pictureTime=timeUs; resume=-1; sounding=pictureEnded=false; nextSound=0; while(nextSound+1<index.count && index.times[nextSound+1]<=timeUs) nextSound++;
    }
    @Override public void release() { modern.release(); }
}
