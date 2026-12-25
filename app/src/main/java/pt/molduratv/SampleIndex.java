package pt.molduratv;

import java.util.*;

/** Where each picture and sound piece of an old camera file is, in file order. No Android dependency. */
final class SampleIndex {
    static final int LIMIT=2_000_000;
    static final class Track {
        final boolean video; final int stream;
        String mime; int width,height; double fps;
        int channels,rate,blockAlign; LegacyAudio audio;
        long scale=1,ticks=1,declared; // Frame duration is scale/ticks seconds.
        long units; // Frames (video, PCM) or bytes (passthrough) already indexed.
        int bytesPerSecond;
        final int[][] memory=new int[2][];
        Track(boolean video,int stream) { this.video=video; this.stream=stream; }
    }
    final List<Track> tracks=new ArrayList<>();
    long[] offsets=new long[1024],times=new long[1024]; int[] sizes=new int[1024]; byte[] owners=new byte[1024]; boolean[] keys=new boolean[1024];
    int count; long durationUs;
    void add(int track,long offset,int size,long time,boolean key) {
        if(count>=LIMIT) throw new IllegalArgumentException("Too many samples");
        if(count==offsets.length) {
            int next=count*2; offsets=Arrays.copyOf(offsets,next); times=Arrays.copyOf(times,next); sizes=Arrays.copyOf(sizes,next); owners=Arrays.copyOf(owners,next); keys=Arrays.copyOf(keys,next);
        }
        offsets[count]=offset; sizes[count]=size; times[count]=time; owners[count]=(byte)track; keys[count++]=key;
    }
    Track video() { for(Track track:tracks) if(track.video) return track; return null; }
    /** Advances the clock of a track by one chunk and returns the time at which that chunk starts. */
    long advance(Track track,int size) {
        long before,after;
        if(track.video) { before=track.units*1_000_000L*track.scale/track.ticks; track.units++; after=track.units*1_000_000L*track.scale/track.ticks; }
        else if(track.audio!=null) { before=track.units*1_000_000L/track.rate; track.units+=track.audio.frames(size,track.channels,track.blockAlign); after=track.units*1_000_000L/track.rate; }
        else { before=track.units*1_000_000L/track.bytesPerSecond; track.units+=size; after=track.units*1_000_000L/track.bytesPerSecond; }
        durationUs=Math.max(durationUs,after); return before;
    }
    void sortByOffset() {
        Integer[] order=new Integer[count]; for(int i=0;i<count;i++) order[i]=i;
        Arrays.sort(order,Comparator.comparingLong(i->offsets[i]));
        long[] o=new long[count],t=new long[count]; int[] s=new int[count]; byte[] w=new byte[count]; boolean[] k=new boolean[count];
        for(int i=0;i<count;i++) { int from=order[i]; o[i]=offsets[from]; t[i]=times[from]; s[i]=sizes[from]; w[i]=owners[from]; k[i]=keys[from]; }
        if(count>0) { offsets=o; times=t; sizes=s; owners=w; keys=k; }
    }
    int at(long offset) { int low=0,high=count; while(low<high) { int middle=(low+high)>>>1; if(offsets[middle]<offset) low=middle+1; else high=middle; } return low; }
    /** Last key picture not after the requested time. */
    int keyAt(long time) {
        int best=-1; for(int i=0;i<count;i++) if(tracks.get(owners[i]).video && keys[i]) { if(times[i]>time && best>=0) break; best=i; if(times[i]>time) break; }
        return Math.max(0,best);
    }
    /** Reading starts early enough to include the sound that belongs to that picture. */
    int startFor(int key) {
        int start=key;
        for(int track=0;track<tracks.size();track++) if(!tracks.get(track).video) {
            int candidate=-1; for(int i=0;i<count;i++) if(owners[i]==track) { if(times[i]>times[key] && candidate>=0) break; candidate=i; }
            if(candidate>=0) start=Math.min(start,candidate);
        }
        return start;
    }
}
