package pt.molduratv;

import androidx.media3.extractor.*;
import java.io.*;
import java.util.List;

/** AVI from digital cameras: Motion JPEG or unusual MPEG-4 names, with PCM, ADPCM or telephone sound. */
@androidx.media3.common.util.UnstableApi
final class OldAviExtractor extends IndexedExtractor {
    private static final int MAX_HEADER=256*1024,MAX_INDEX=32<<20;
    private enum State { HEADER,MOVIE,INDEX,INDEXED,STREAM }
    private State state=State.HEADER;
    private long movi,end;
    private final byte[] head=new byte[12];
    private static int le(byte[] data,int at) { return data[at]&255|(data[at+1]&255)<<8|(data[at+2]&255)<<16|(data[at+3]&255)<<24; }
    private static boolean named(byte[] data,int at,String name) { for(int i=0;i<4;i++) if(data[at+i]!=name.charAt(i)) return false; return true; }
    /** The header is always at the front, so the decision needs no seeking. */
    private static SampleIndex peek(ExtractorInput input) throws IOException {
        byte[] top=new byte[24]; if(!input.peekFully(top,0,24,true)) return null;
        if(!named(top,0,"RIFF") || !named(top,8,"AVI ") || !named(top,12,"LIST") || !named(top,20,"hdrl")) return null;
        int size=le(top,16)-4; if(size<=0 || size>MAX_HEADER) return null;
        byte[] body=new byte[size]; return input.peekFully(body,0,size,true)?AviIndex.header(body):null;
    }
    @Override public boolean sniff(ExtractorInput input) throws IOException { return peek(input)!=null; }
    @Override public int read(ExtractorInput input,PositionHolder holder) throws IOException {
        switch(state) {
            case HEADER -> {
                input.resetPeekPosition(); index=peek(input); input.resetPeekPosition(); if(index==null) return RESULT_END_OF_INPUT;
                input.skipFully(12); state=State.MOVIE; return RESULT_CONTINUE;
            }
            case MOVIE -> {
                if(!input.readFully(head,0,8,true)) return RESULT_END_OF_INPUT;
                long size=le(head,4)&0xFFFFFFFFL;
                if(named(head,0,"LIST")) {
                    input.readFully(head,8,4);
                    if(named(head,8,"movi")) {
                        movi=input.getPosition()-4; end=movi+size+(size&1);
                        // No size or no room for an index: the recording was interrupted.
                        if(size<=4 || input.getLength()!=-1 && end+16>=input.getLength()) return stream(input,holder);
                        state=State.INDEX; return reach(input,holder,end)?RESULT_CONTINUE:RESULT_SEEK;
                    }
                    size-=4;
                }
                return reach(input,holder,input.getPosition()+size+(size&1))?RESULT_CONTINUE:RESULT_SEEK;
            }
            case INDEX -> {
                if(!input.readFully(head,0,8,true)) return stream(input,holder);
                int size=le(head,4);
                if(named(head,0,"idx1") && size>=16 && size<=MAX_INDEX) {
                    if(input.getLength()!=-1) size=(int)Math.min(size,input.getLength()-input.getPosition());
                    byte[] entries=new byte[size]; input.readFully(entries,0,size);
                    if(AviIndex.entries(index,entries,movi)) { state=State.INDEXED; start("video/x-msvideo",true,0); return RESULT_CONTINUE; }
                    clear(); return stream(input,holder);
                }
                if(size<0 || named(head,0,"RIFF")) return stream(input,holder);
                return reach(input,holder,input.getPosition()+size+(size&1))?RESULT_CONTINUE:RESULT_SEEK;
            }
            case INDEXED -> { return readIndexed(input,holder); }
            default -> { return next(input,holder); }
        }
    }
    private void clear() { index.count=0; index.durationUs=0; for(SampleIndex.Track track:index.tracks) track.units=0; }
    private int stream(ExtractorInput input,PositionHolder holder) throws IOException {
        state=State.STREAM; end=Long.MAX_VALUE; SampleIndex.Track video=index.video();
        start("video/x-msvideo",false,video.declared*1_000_000L*video.scale/video.ticks);
        return reach(input,holder,movi+4)?RESULT_CONTINUE:RESULT_SEEK;
    }
    private int next(ExtractorInput input,PositionHolder holder) throws IOException {
        // After a restart the reader begins at zero again.
        if(input.getPosition()<movi+4) return reach(input,holder,movi+4)?RESULT_CONTINUE:RESULT_SEEK;
        if(!input.readFully(head,0,8,true)) return RESULT_END_OF_INPUT;
        int size=le(head,4); if(size<0) return RESULT_END_OF_INPUT;
        if(named(head,0,"LIST")) { input.skipFully(4); return RESULT_CONTINUE; }
        if(named(head,0,"idx1")) return RESULT_END_OF_INPUT;
        if(input.getLength()!=-1 && input.getPosition()+size>input.getLength()) return RESULT_END_OF_INPUT;
        int track=AviIndex.track(index,head,0); long after=input.getPosition()+size+(size&1);
        if(track>=0) {
            long time=index.advance(index.tracks.get(track),size);
            if(size>0) deliver(input,track,size,time,!index.tracks.get(track).video || index.tracks.get(track).mime.equals("video/mjpeg"));
        }
        return reach(input,holder,after)?RESULT_CONTINUE:RESULT_SEEK;
    }
    @Override public void seek(long position,long timeUs) {
        if(state==State.INDEXED) restart(position);
        else if(state==State.STREAM) clear();
        else { state=State.HEADER; index=null; }
    }
}
