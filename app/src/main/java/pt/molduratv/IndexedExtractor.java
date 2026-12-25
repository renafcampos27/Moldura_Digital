package pt.molduratv;

import androidx.media3.common.*;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.extractor.*;
import java.io.IOException;
import java.util.List;

/** Reads old AVI and QuickTime files through a SampleIndex; sound leaves here as ordinary PCM. */
@androidx.media3.common.util.UnstableApi
abstract class IndexedExtractor implements Extractor {
    static final int NEAR=256*1024;
    private static final int MAX_SAMPLE=16<<20;
    protected ExtractorOutput output;
    protected SampleIndex index;
    private TrackOutput[] tracks;
    private byte[] scratch=new byte[0];
    private int next;
    @Override public void init(ExtractorOutput output) { this.output=output; }
    @Override public void release() { }
    protected final void start(String container,boolean seekable,long durationUs) {
        register(container,0); output.endTracks(); output.seekMap(seekable?new Map(index):new SeekMap.Unseekable(durationUs>0?durationUs:C.TIME_UNSET));
    }
    protected final void register(String container,int firstId) {
        tracks=new TrackOutput[index.tracks.size()];
        for(int i=0;i<tracks.length;i++) {
            SampleIndex.Track track=index.tracks.get(i); tracks[i]=output.track(firstId+i,track.video?C.TRACK_TYPE_VIDEO:C.TRACK_TYPE_AUDIO);
            Format.Builder format=new Format.Builder().setId(firstId+i).setContainerMimeType(container);
            if(track.video) format.setSampleMimeType(track.mime).setWidth(track.width).setHeight(track.height).setFrameRate((float)track.fps);
            else {
                format.setSampleMimeType(track.audio==null?track.mime:MimeTypes.AUDIO_RAW).setChannelCount(track.channels).setSampleRate(track.rate);
                if(track.audio!=null) format.setPcmEncoding(C.ENCODING_PCM_16BIT);
            }
            tracks[i].format(format.build());
        }
    }
    protected final int readIndexed(ExtractorInput input,PositionHolder holder) throws IOException {
        if(next>=index.count) return RESULT_END_OF_INPUT;
        long offset=index.offsets[next]; int size=index.sizes[next];
        // A battery that died while recording leaves an index longer than the file.
        if(input.getLength()!=C.LENGTH_UNSET && offset+size>input.getLength()) return RESULT_END_OF_INPUT;
        if(!reach(input,holder,offset)) return RESULT_SEEK;
        deliver(input,index.owners[next],size,index.times[next],index.keys[next]); next++; return RESULT_CONTINUE;
    }
    protected static boolean reach(ExtractorInput input,PositionHolder holder,long offset) throws IOException {
        long gap=offset-input.getPosition();
        if(gap==0) return true;
        if(gap>0 && gap<=NEAR) { input.skipFully((int)gap); return true; }
        holder.position=offset; return false;
    }
    protected final void deliver(ExtractorInput input,int owner,int size,long time,boolean key) throws IOException {
        if(size>MAX_SAMPLE) throw ParserException.createForMalformedContainer("Sample too large",null);
        SampleIndex.Track track=index.tracks.get(owner); int length=size;
        if(track.audio==null) { for(int left=size;left>0;) { int read=tracks[owner].sampleData(input,left,false); left-=read; } }
        else {
            if(scratch.length<size) scratch=new byte[size];
            input.readFully(scratch,0,size); byte[] pcm=track.audio.decode(scratch,size,track.channels,track.blockAlign,track.memory); length=pcm.length;
            if(length==0) return;
            tracks[owner].sampleData(new ParsableByteArray(pcm),length);
        }
        tracks[owner].sampleMetadata(time,key?C.BUFFER_FLAG_KEY_FRAME:0,length,0,null);
    }
    protected final void restart(long position) { next=index==null?0:index.at(position); }
    private static final class Map implements SeekMap {
        private final SampleIndex index;
        Map(SampleIndex index) { this.index=index; }
        @Override public boolean isSeekable() { return true; }
        @Override public long getDurationUs() { return index.durationUs; }
        @Override public SeekPoints getSeekPoints(long time) { int key=index.keyAt(time); return new SeekPoints(new SeekPoint(index.times[key],index.offsets[index.startFor(key)])); }
    }
}
