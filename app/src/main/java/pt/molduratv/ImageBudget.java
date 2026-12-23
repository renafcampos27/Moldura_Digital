package pt.molduratv;

/** Conservative pixel budget; preserves originals and caps each decoder, including wide-colour output. */
public final class ImageBudget {
    public static final int AUTOMATIC=0,ECONOMY=1,NATIVE=2;
    public static final String[] LABELS={"Automático (equilíbrio)","Económico","Qualidade nativa quando possível"};
    private ImageBudget() {}
    public static int maxEdge(int width, int height, long heapBytes, boolean paired, boolean process64Bit) {
        int display = Math.max(1, Math.max(width,height));
        int samplingLimit = (int)Math.min(Integer.MAX_VALUE,2L*display-1);
        long bytes = Math.min(64L*1024*1024, Math.max(2L*1024*1024, heapBytes / (paired ? 8 : 5)));
        int memoryEdge = Math.max(1,(int)Math.sqrt(bytes / 8d));
        int architectureEdge = process64Bit ? 4096 : 2048;
        return Math.max(1,Math.min(samplingLimit,Math.min(memoryEdge,architectureEdge)));
    }
    public static int maxEdge(int width,int height,long heapBytes,boolean paired,boolean process64Bit,int quality) {
        if(quality<0 || quality>2) throw new IllegalArgumentException("Qualidade inválida.");
        if(quality==AUTOMATIC) return maxEdge(width,height,heapBytes,paired,process64Bit);
        if(quality==ECONOMY) return Math.min(1536,maxEdge(width,height,heapBytes,paired,process64Bit));
        // Native quality remains a bounded request, never an unconditional full-resolution decode.
        if(!process64Bit) return maxEdge(width,height,heapBytes,paired,false);
        int display=Math.max(1,Math.max(width,height));
        long bytes=Math.min(192L<<20,Math.max(2L<<20,heapBytes/(paired?8:3)));
        return Math.max(1,(int)Math.min(Math.min(8192,2L*display-1),Math.sqrt(bytes/8d)));
    }
}
