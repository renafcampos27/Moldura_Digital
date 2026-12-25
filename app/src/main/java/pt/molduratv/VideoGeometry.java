package pt.molduratv;

import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import androidx.media3.common.*;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.extractor.*;
import java.io.*;
import java.nio.channels.FileChannel;
import java.util.*;

/** Header-only Media3 probe. No codec, sample retention, thumbnail or frame decoding. */
@androidx.media3.common.util.UnstableApi
final class VideoGeometry {
    static double ratio(int width,int height,float pixelRatio,int rotation) {
        if(width<=0 || height<=0 || !(pixelRatio>0) || !Float.isFinite(pixelRatio)) return 0;
        double value=(double)width*pixelRatio/height;
        int angle=Math.floorMod(rotation,360);
        return angle==90 || angle==270?1/value:value;
    }
    static double read(ContentResolver resolver,MediaEntry entry) {
        return read(resolver,entry,()->false);
    }
    static double read(ContentResolver resolver,MediaEntry entry,java.util.function.BooleanSupplier cancelled) {
        Uri uri=Uri.parse(entry.uri);
        if(!"file".equals(uri.getScheme()) && !"content".equals(uri.getScheme())) return 0;
        try(AssetFileDescriptor descriptor=resolver.openAssetFileDescriptor(uri,"r")) {
            return descriptor==null?0:read(descriptor,uri,entry.mime,cancelled);
        } catch(IOException | RuntimeException unsupported) { return 0; }
    }
    /** Does not own the supplied descriptor; the duplicate stream has no stale AFD remaining count. */
    static double read(AssetFileDescriptor descriptor,Uri uri,String mime,java.util.function.BooleanSupplier cancelled) {
        HeaderBudget budget=new HeaderBudget(4L*1024*1024,1_000_000_000L,System::nanoTime,cancelled);
        Extractor[] candidates=MediaPlayers.extractors(new DefaultExtractorsFactory().setDisableArtworkMetadata(true))
            .createExtractors(uri,Collections.singletonMap("Content-Type",Collections.singletonList(mime)));
        try {
            try(FileInputStream stream=new ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.dup(descriptor.getFileDescriptor()))) {
                FileChannel channel=stream.getChannel(); long start=descriptor.getStartOffset();
                long length=descriptor.getLength();
                if(length<0) length=Math.max(0,channel.size()-start);
                for(Extractor extractor:candidates) {
                    budget.check(); channel.position(start);
                    ExtractorInput input=input(stream,start,0,length,budget);
                    boolean supported;
                    try { supported=extractor.sniff(input); }
                    catch(EOFException invalid) { supported=false; }
                    if(!supported) continue;
                    channel.position(start); input=input(stream,start,0,length,budget);
                    GeometryOutput output=new GeometryOutput(); extractor.init(output);
                    PositionHolder position=new PositionHolder();
                    for(int steps=0;steps<4096 && output.ratio==0;steps++) {
                        budget.check(); int result=extractor.read(input,position);
                        if(result==Extractor.RESULT_END_OF_INPUT) break;
                        if(result==Extractor.RESULT_SEEK) {
                            if(position.position<0 || position.position>length) break;
                            channel.position(start+position.position); input=input(stream,start,position.position,length,budget);
                        }
                    }
                    return output.ratio;
                }
            }
        } catch(InterruptedIOException stopped) {
            // DefaultExtractorInput consumes the interrupt flag before throwing a bare exception.
            if(stopped.getMessage()==null) Thread.currentThread().interrupt();
        } catch(IOException | RuntimeException unsupported) { /* Unknown; retriever is the fallback. */ }
        finally { for(Extractor extractor:candidates) extractor.release(); }
        return 0;
    }
    private static ExtractorInput input(FileInputStream stream,long start,long position,long length,HeaderBudget budget) {
        DefaultExtractorInput input=new DefaultExtractorInput((bytes,offset,count)-> {
            budget.check(); long relative=stream.getChannel().position()-start;
            if(relative<0 || relative>length) throw new IOException("Outside asset range");
            if(relative==length) return -1;
            int read=stream.read(bytes,offset,budget.allowance((int)Math.min(count,length-relative)));
            budget.consumed(read); return read;
        },position,length);
        return new ForwardingExtractorInput(input) {
            private void peekLimit(int count) throws IOException {
                budget.check(); if(count<0 || count>512*1024 || getPeekPosition()-getPosition()+count>512*1024)
                    throw new IOException("Excessive header peek");
            }
            @Override public int peek(byte[] b,int o,int n)throws IOException { peekLimit(n); return super.peek(b,o,n); }
            @Override public boolean peekFully(byte[] b,int o,int n,boolean end)throws IOException { peekLimit(n); return super.peekFully(b,o,n,end); }
            @Override public void peekFully(byte[] b,int o,int n)throws IOException { peekLimit(n); super.peekFully(b,o,n); }
            @Override public boolean advancePeekPosition(int n,boolean end)throws IOException { peekLimit(n); return super.advancePeekPosition(n,end); }
            @Override public void advancePeekPosition(int n)throws IOException { peekLimit(n); super.advancePeekPosition(n); }
        };
    }
    private static final class GeometryOutput implements ExtractorOutput {
        double ratio;
        private final Map<Integer,TrackOutput> tracks=new HashMap<>();
        @Override public TrackOutput track(int id,int type) {
            return tracks.computeIfAbsent(id,key->new TrackOutput() {
                private final DiscardingTrackOutput sink=new DiscardingTrackOutput();
                @Override public void format(Format format) {
                    if(type==C.TRACK_TYPE_VIDEO) ratio=VideoGeometry.ratio(format.width,format.height,format.pixelWidthHeightRatio,format.rotationDegrees);
                }
                @Override public int sampleData(DataReader input,int length,boolean end,int part)throws IOException { return sink.sampleData(input,Math.min(length,64*1024),end,part); }
                @Override public void sampleData(ParsableByteArray input,int length,int part) { sink.sampleData(input,length,part); }
                @Override public void sampleMetadata(long time,int flags,int size,int offset,CryptoData crypto) { }
            });
        }
        @Override public void endTracks() { }
        @Override public void seekMap(SeekMap map) { }
    }
}
