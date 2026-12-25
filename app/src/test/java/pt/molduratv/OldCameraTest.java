package pt.molduratv;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real containers written by FFmpeg; the expected sound is FFmpeg's own decoding of the same file. */
public class OldCameraTest {
    private static byte[] file(String name) throws IOException { try(InputStream in=OldCameraTest.class.getResourceAsStream("/old/"+name)) { assertNotNull(name,in); return in.readAllBytes(); } }
    private static int find(byte[] data,String name,int from) { byte[] want=name.getBytes(StandardCharsets.ISO_8859_1); for(int i=from;i<data.length-3;i++) if(data[i]==want[0] && data[i+1]==want[1] && data[i+2]==want[2] && data[i+3]==want[3]) return i; return -1; }
    private static int le(byte[] d,int at) { return d[at]&255|(d[at+1]&255)<<8|(d[at+2]&255)<<16|(d[at+3]&255)<<24; }
    private static byte[] header(byte[] avi) { return Arrays.copyOfRange(avi,24,20+le(avi,16)); }
    private static SampleIndex avi(byte[] data) {
        SampleIndex index=AviIndex.header(header(data)); if(index==null) return null;
        int movi=find(data,"movi",0),old=find(data,"idx1",movi); assertTrue(AviIndex.entries(index,Arrays.copyOfRange(data,old+8,old+8+le(data,old+4)),movi)); return index;
    }
    private static SampleIndex mov(byte[] data) {
        int at=find(data,"moov",0),size=(data[at-4]&255)<<24|(data[at-3]&255)<<16|(data[at-2]&255)<<8|data[at-1]&255; return QuickTimeIndex.parse(Arrays.copyOfRange(data,at+4,at-4+size));
    }
    private static void check(String name,LegacyAudio codec) throws IOException {
        byte[] data=file(name); SampleIndex index=name.endsWith("avi")?avi(data):mov(data); assertNotNull(name,index);
        SampleIndex.Track video=index.video(),audio=null; for(SampleIndex.Track track:index.tracks) if(!track.video) audio=track;
        assertEquals("video/mjpeg",video.mime); assertEquals(64,video.width); assertEquals(48,video.height); assertEquals(10,video.fps,.01); assertEquals(codec,audio.audio); assertEquals(8000,audio.rate);
        ByteArrayOutputStream sound=new ByteArrayOutputStream(); int pictures=0;
        for(int i=0;i<index.count;i++) {
            byte[] sample=Arrays.copyOfRange(data,(int)index.offsets[i],(int)index.offsets[i]+index.sizes[i]);
            if(index.tracks.get(index.owners[i]).video) { assertEquals(name+" picture "+pictures,0xFFD8,(sample[0]&255)<<8|sample[1]&255); assertEquals(pictures++*100_000L,index.times[i]); assertTrue(index.keys[i]); }
            else sound.write(audio.audio.decode(sample,sample.length,audio.channels,audio.blockAlign,audio.memory));
        }
        assertEquals(5,pictures); byte[] mine=sound.toByteArray(),want=file(name+".pcm");
        assertTrue(name+" "+mine.length+"/"+want.length,mine.length>=want.length); assertArrayEquals(name,want,Arrays.copyOf(mine,want.length));
    }
    @Test public void aviPictureAndSoundMatchTheReference() throws IOException { check("u8.avi",LegacyAudio.PCM_U8); check("ima.avi",LegacyAudio.IMA_WAV); check("ms.avi",LegacyAudio.MS_ADPCM); check("alaw.avi",LegacyAudio.ALAW); }
    @Test public void quickTimePictureAndSoundMatchTheReference() throws IOException { check("raw.mov",LegacyAudio.PCM_U8); check("ulaw.mov",LegacyAudio.MULAW); check("ima4.mov",LegacyAudio.IMA_QT); }
    @Test public void filesThatAlreadyPlayedStayWithMedia3() throws IOException { assertNull(mov(file("modern.mov"))); assertNull(AviIndex.header(header(file("xvid.avi")))); }
    @Test public void damagedHeadersAreRefusedWithoutFailing() throws IOException {
        byte[] movie=file("raw.mov"),video=header(file("ima.avi")); Random random=new Random(7); int at=find(movie,"moov",0);
        for(int round=0;round<3000;round++) {
            byte[] a=Arrays.copyOfRange(movie,at+4,movie.length),b=video.clone();
            for(int i=0;i<4;i++) { a[random.nextInt(a.length)]=(byte)random.nextInt(); b[random.nextInt(b.length)]=(byte)random.nextInt(); }
            QuickTimeIndex.parse(a); AviIndex.header(b); QuickTimeIndex.parse(Arrays.copyOf(a,random.nextInt(a.length))); AviIndex.header(Arrays.copyOf(b,random.nextInt(b.length)));
        }
    }
    @Test public void emptyAviEntryRepeatsThePreviousPicture() throws IOException {
        byte[] data=file("u8.avi"); SampleIndex index=AviIndex.header(header(data)); byte[] entries=new byte[48];
        for(int i=0;i<3;i++) { entries[16*i]='0'; entries[16*i+1]='0'; entries[16*i+2]='d'; entries[16*i+3]='c'; entries[16*i+8]=(byte)(4+i*8); entries[16*i+12]=(byte)(i==1?0:8); }
        assertTrue(AviIndex.entries(index,entries,5000)); assertEquals(2,index.count); assertEquals(200_000,index.times[1]); assertEquals(5012,index.offsets[0]);
    }
    @Test public void seekingStartsAtAPictureWithItsSound() throws IOException {
        SampleIndex index=avi(file("u8.avi")); int key=index.keyAt(250_000); assertEquals(200_000,index.times[key]); assertTrue(index.startFor(key)<=key);
        assertEquals(0,index.times[index.keyAt(0)]); assertEquals(400_000,index.times[index.keyAt(9_000_000)]); assertEquals(key,index.at(index.offsets[key]));
    }
    @Test public void missingHuffmanTablesAreRestoredOnce() throws IOException {
        byte[] data=file("u8.avi"); SampleIndex index=avi(data); int first=-1; for(int i=0;i<index.count && first<0;i++) if(index.tracks.get(index.owners[i]).video) first=i;
        byte[] jpeg=Arrays.copyOfRange(data,(int)index.offsets[first],(int)index.offsets[first]+index.sizes[first]); ByteArrayOutputStream bare=new ByteArrayOutputStream(); bare.write(jpeg,0,2); int at=2,removed=0;
        while((jpeg[at+1]&255)!=0xDA) { int size=2+((jpeg[at+2]&255)<<8|jpeg[at+3]&255); if((jpeg[at+1]&255)==0xC4) removed+=size; else bare.write(jpeg,at,size); at+=size; }
        bare.write(jpeg,at,jpeg.length-at); assertTrue(removed>400);
        byte[] fixed=JpegFrames.complete(bare.toByteArray(),0,bare.size()); assertEquals(bare.size()+420,fixed.length);
        assertArrayEquals(fixed,JpegFrames.complete(fixed,0,fixed.length)); assertArrayEquals(jpeg,JpegFrames.complete(jpeg,0,jpeg.length)); assertNull(JpegFrames.complete(new byte[200],0,200));
    }
    @Test public void mpeg1IsSplitWithoutLossWhateverThePacketSize() throws IOException {
        byte[] data=file("video.m1v");
        for(int packet:new int[]{1,37,2028,data.length}) {
            ByteArrayOutputStream all=new ByteArrayOutputStream(); List<Long> times=new ArrayList<>(); int[] keys={0},size={0,0};
            Mpeg1Pictures pictures=new Mpeg1Pictures(new Mpeg1Pictures.Output() {
                @Override public void sequence(int width,int height,float ratio,double fps,byte[] header) { size[0]=width; size[1]=height; assertEquals(1,ratio,0); assertEquals(25,fps,0); assertEquals(12,header.length); }
                @Override public void picture(byte[] bytes,int offset,int length,long time,boolean key) { all.write(bytes,offset,length); times.add(time); if(key) keys[0]++; }
            });
            for(int at=0;at<data.length;at+=packet) pictures.add(data,at,Math.min(packet,data.length-at),at==0?500_000:Long.MIN_VALUE);
            pictures.end(); assertArrayEquals(data,all.toByteArray()); assertArrayEquals(new int[]{64,48},size); assertTrue(keys[0]>=3);
            Collections.sort(times); assertEquals(25,times.size()); for(int i=0;i<25;i++) assertEquals(500_000+i*40_000L,times.get(i),2);
        }
    }
    @Test public void mpeg1PicturesMatchTheReferenceInDisplayOrder() throws IOException {
        byte[] data=file("small.m1v"),want=file("small.yuv"); Mpeg1Video video=new Mpeg1Video(); List<Long> times=new ArrayList<>(); int size=80*48*3/2;
        Mpeg1Pictures pictures=new Mpeg1Pictures(new Mpeg1Pictures.Output() {
            @Override public void sequence(int width,int height,float ratio,double fps,byte[] header) { }
            @Override public void picture(byte[] bytes,int offset,int length,long time,boolean key) { compare(video.decode(Arrays.copyOfRange(bytes,offset,offset+length),length,time)); }
            void compare(Mpeg1Video.Picture shown) {
                if(shown==null) return;
                int at=times.size()*size; times.add(shown.timeUs); double error=0;
                for(int y=0;y<48;y++) for(int x=0;x<80;x++) { int d=(want[at+y*80+x]&255)-(shown.y[y*video.stride+x]&255); error+=d*d; }
                for(int y=0;y<24;y++) for(int x=0;x<40;x++) { int b=(want[at+3840+y*40+x]&255)-(shown.cb[y*video.stride/2+x]&255),r=(want[at+4800+y*40+x]&255)-(shown.cr[y*video.stride/2+x]&255); error+=b*b+r*r; }
                assertTrue("picture "+times.size()+" error "+error/size,error/size<1.5);
            }
        });
        pictures.add(data,0,data.length,0); pictures.end();
        assertEquals(11,times.size()); byte[] end={0,0,1,(byte)0xB7}; Mpeg1Video.Picture last=video.decode(end,4,0); assertNotNull(last); times.add(last.timeUs);
        for(int i=0;i<12;i++) assertEquals(i*40_000L,times.get(i),2);
    }
    @Test public void layerTwoSoundMatchesTheReferenceWhateverTheSlices() throws IOException {
        for(String name:new String[]{"stereo.mp2","low.mp2"}) for(int slice:new int[]{100_000,417,61}) {
            byte[] data=file(name),want=file(name+".pcm"); Mp2Audio audio=new Mp2Audio(); ByteArrayOutputStream all=new ByteArrayOutputStream();
            for(int at=0;at<data.length;at+=slice) all.write(audio.decode(data,at,Math.min(slice,data.length-at)));
            byte[] mine=all.toByteArray(); assertEquals(name.startsWith("s")?2:1,audio.channels); assertEquals(name.startsWith("s")?44100:22050,audio.rate); assertEquals(name,want.length,mine.length);
            for(int i=0;i<mine.length;i+=2) assertEquals(name+" "+i,(short)(want[i]&255|want[i+1]<<8),(short)(mine[i]&255|mine[i+1]<<8),2);
        }
    }
    @Test public void oldSoundOfAModernPictureIsFoundOnItsOwn() throws IOException {
        byte[] data=file("kodak.mov"); int at=find(data,"moov",0); byte[] movie=Arrays.copyOfRange(data,at+4,data.length); assertNull(QuickTimeIndex.parse(movie));
        SampleIndex index=QuickTimeIndex.sound(movie); assertEquals(LegacyAudio.MULAW,index.tracks.get(0).audio); ByteArrayOutputStream all=new ByteArrayOutputStream();
        for(int i=0;i<index.count;i++) all.write(LegacyAudio.MULAW.decode(Arrays.copyOfRange(data,(int)index.offsets[i],(int)index.offsets[i]+index.sizes[i]),index.sizes[i],1,0));
        assertArrayEquals(file("kodak.mov.pcm"),all.toByteArray());
        byte[] modern=file("modern.mov"); at=find(modern,"moov",0); assertNull("16-bit PCM stays with Media3",QuickTimeIndex.sound(Arrays.copyOfRange(modern,at+4,modern.length)));
    }
    @Test(timeout=60_000) public void damagedPicturesAndSoundNeverFailOrHang() throws IOException {
        byte[] picture=file("small.m1v"),sound=file("stereo.mp2"); Random random=new Random(11);
        for(int round=0;round<1500;round++) {
            byte[] a=picture.clone(),b=sound.clone(); int hits=1+random.nextInt(30);
            for(int i=0;i<hits;i++) { a[random.nextInt(a.length)]=(byte)random.nextInt(); b[random.nextInt(b.length)]=(byte)random.nextInt(); }
            Mpeg1Video video=new Mpeg1Video();
            Mpeg1Pictures pictures=new Mpeg1Pictures(new Mpeg1Pictures.Output() {
                @Override public void sequence(int width,int height,float ratio,double fps,byte[] header) { }
                @Override public void picture(byte[] bytes,int offset,int length,long time,boolean key) { video.decode(Arrays.copyOfRange(bytes,offset,offset+length),length,time); }
            });
            pictures.add(a,0,a.length,0); pictures.end(); new Mp2Audio().decode(b,0,b.length);
        }
    }
}
