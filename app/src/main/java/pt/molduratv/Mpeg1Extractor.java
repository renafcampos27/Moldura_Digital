package pt.molduratv;

import androidx.media3.common.*;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.extractor.*;
import androidx.media3.extractor.ts.*;
import java.io.IOException;
import java.util.Collections;

/** MPEG-1 program streams (older Sony, Sanyo and others), refused by Media3's MPEG-2 reader. */
@androidx.media3.common.util.UnstableApi
final class Mpeg1Extractor implements Extractor {
    private static final int TAIL=192*1024,SEARCH=512*1024;
    private static final long NONE=Long.MIN_VALUE;
    private final byte[] head=new byte[4];
    private ExtractorOutput output; private TrackOutput video; private MpegAudioReader audio;
    private Mpeg1Pictures pictures;
    private long latest=-1; private boolean ended;
    private boolean measured,ready,resync,waitKey; private long first=NONE,last=NONE,durationUs=C.TIME_UNSET,length=C.LENGTH_UNSET;
    @Override public boolean sniff(ExtractorInput input) throws IOException {
        byte[] top=new byte[12]; return input.peekFully(top,0,12,true) && top[0]==0 && top[1]==0 && top[2]==1 && (top[3]&255)==0xBA && (top[4]&0xF1)==0x21 && (top[6]&1)==1 && (top[8]&1)==1;
    }
    @Override public void init(ExtractorOutput output) {
        this.output=output;
        pictures=new Mpeg1Pictures(new Mpeg1Pictures.Output() {
            @Override public void sequence(int width,int height,float pixelRatio,double fps,byte[] header) {
                video.format(new Format.Builder().setId("video").setContainerMimeType(MimeTypes.VIDEO_PS).setSampleMimeType(MimeTypes.VIDEO_MPEG).setWidth(width).setHeight(height)
                    .setPixelWidthHeightRatio(pixelRatio).setFrameRate((float)fps).setInitializationData(Collections.singletonList(header)).build());
            }
            @Override public void picture(byte[] data,int offset,int size,long timeUs,boolean key) {
                if(waitKey && !key) return;
                waitKey=false; latest=Math.max(latest,timeUs); video.sampleData(new ParsableByteArray(java.util.Arrays.copyOfRange(data,offset,offset+size)),size);
                video.sampleMetadata(Math.max(0,timeUs),key?C.BUFFER_FLAG_KEY_FRAME:0,size,0,null);
            }
        });
    }
    private static long stamp(byte[] data,int at) { return (data[at]>>1&7L)<<30|(data[at+1]&255L)<<22|(data[at+2]>>1&127L)<<15|(data[at+3]&255L)<<7|data[at+4]>>1&127L; }
    /** Position of the PTS inside an MPEG-1 packet, or minus the position where data starts when there is none. */
    private static int layout(byte[] data,int at,int end) {
        while(at<end && (data[at]&255)==0xFF) at++;
        if(at<end && (data[at]&0xC0)==0x40) at+=2;
        if(at+5<=end && ((data[at]&0xF0)==0x20 || (data[at]&0xF0)==0x30)) return at;
        return -(at+1);
    }
    private static long micros(long pts) { return pts*100/9; }
    @Override public int read(ExtractorInput input,PositionHolder holder) throws IOException {
        length=input.getLength();
        if(!measured) {
            // The end of the file tells how long the recording is.
            if(length==C.LENGTH_UNSET) { measured=true; return RESULT_CONTINUE; }
            long from=Math.max(0,length-TAIL); if(input.getPosition()<from) { holder.position=from; return RESULT_SEEK; }
            byte[] tail=new byte[(int)(length-input.getPosition())]; input.readFully(tail,0,tail.length);
            for(int i=0;i+20<tail.length;i++) if(tail[i]==0 && tail[i+1]==0 && tail[i+2]==1 && ((tail[i+3]&0xF0)==0xE0 || (tail[i+3]&0xE0)==0xC0)) {
                int at=layout(tail,i+6,Math.min(tail.length,i+28)); if(at>=0 && at+5<=tail.length) last=Math.max(last,micros(stamp(tail,at)));
            }
            measured=true; holder.position=0; return RESULT_SEEK;
        }
        if(!input.readFully(head,0,4,true)) return finish();
        if(resync) {
            // Seeking lands anywhere: go on to the next pack.
            int found=0; while((head[0]!=0 || head[1]!=0 || head[2]!=1 || (head[3]&255)!=0xBA) && found++<65536) {
                head[0]=head[1]; head[1]=head[2]; head[2]=head[3]; if(!input.readFully(head,3,1,true)) return finish();
            }
            if((head[3]&255)!=0xBA) return RESULT_CONTINUE;
            resync=false;
        }
        int code=head[3]&255;
        if(head[0]!=0 || head[1]!=0 || head[2]!=1 || code<0xB9) { resync=true; return RESULT_CONTINUE; }
        if(code==0xB9) return finish();
        if(code==0xBA) { return input.skipFully(8,true)?RESULT_CONTINUE:finish(); }
        byte[] two=new byte[2]; if(!input.readFully(two,0,2,true)) return finish();
        int size=(two[0]&255)<<8|two[1]&255; boolean picture=(code&0xF0)==0xE0,sound=(code&0xE0)==0xC0;
        if(length!=C.LENGTH_UNSET && input.getPosition()+size>length) return finish();
        if(!picture && !sound) { input.skipFully(size); return RESULT_CONTINUE; }
        byte[] packet=new byte[size]; input.readFully(packet,0,size);
        int at=layout(packet,0,size),start; long time=NONE;
        if(at>=0) { start=at+((packet[at]&0xF0)==0x30?10:5); time=micros(stamp(packet,at)); if(first==NONE) first=time; time-=first; }
        else { start=-at-1; if(start<size && packet[start]==0x0F) start++; }
        if(start<size) { if(picture) picture(packet,start,size-start,time); else sound(packet,start,size-start,time); }
        if(!ready && (video!=null && audio!=null || input.getPosition()>SEARCH)) prepare();
        return RESULT_CONTINUE;
    }
    private void picture(byte[] data,int at,int size,long time) {
        if(video==null) { if(ready) return; video=output.track(1,C.TRACK_TYPE_VIDEO); }
        pictures.add(data,at,size,time);
    }
    private void sound(byte[] data,int at,int size,long time) {
        if(audio==null) { if(ready) return; audio=new MpegAudioReader(MimeTypes.VIDEO_PS); audio.createTracks(output,new TsPayloadReader.TrackIdGenerator(2,1)); }
        if(time!=NONE) audio.packetStarted(Math.max(0,time),TsPayloadReader.FLAG_DATA_ALIGNMENT_INDICATOR);
        audio.consume(new ParsableByteArray(java.util.Arrays.copyOfRange(data,at,at+size)));
    }
    private void prepare() {
        ready=true; output.endTracks(); if(last!=NONE && first!=NONE && last>first) durationUs=last-first;
        long bytes=length; output.seekMap(durationUs==C.TIME_UNSET || bytes==C.LENGTH_UNSET?new SeekMap.Unseekable(durationUs):new SeekMap() {
            @Override public boolean isSeekable() { return true; }
            @Override public long getDurationUs() { return durationUs; }
            /** One second early: the picture at the exact place needs the full one before it. */
            @Override public SeekPoints getSeekPoints(long timeUs) { return new SeekPoints(new SeekPoint(timeUs,(long)(bytes*(double)Math.max(0,timeUs-1_000_000)/durationUs))); }
        });
    }
    private int finish() {
        if(!ready) prepare();
        pictures.end();
        // The end mark releases the last picture, which the decoder holds back until it knows what follows.
        if(video!=null && latest>=0 && !ended) { ended=true; video.sampleData(new ParsableByteArray(new byte[]{0,0,1,(byte)0xB7}),4); video.sampleMetadata(latest+1000,0,4,0,null); }
        return RESULT_END_OF_INPUT;
    }
    @Override public void seek(long position,long timeUs) { if(pictures!=null) pictures.reset(); if(audio!=null) audio.seek(); latest=-1; ended=false; resync=waitKey=position>0; }
    @Override public void release() { }
}
