package pt.molduratv;

/** Conservative pixel budget; preserves originals and caps each decoder, including wide-colour output. */
public final class ImageBudget {
    public static final int AUTOMATIC=0,ECONOMY=1,NATIVE=2;
    public static final String[] LABELS={"Automático (equilíbrio)","Económico","Qualidade nativa quando possível"};
    private ImageBudget() {}
    /** Memory for one decoded photograph. */
    static long bytes(long heapBytes,boolean paired,boolean process64Bit,int quality) {
        boolean more=quality==NATIVE && process64Bit;
        return Math.min((more?192L:process64Bit?64L:32L)<<20,Math.max(2L<<20,heapBytes/(paired?8:more?3:5)));
    }
    /**
     * How many times to halve a photograph, as 1, 2, 4…: as little as the memory allows, but no less than what the screen
     * can show. turned: stored on its side. pixel: bytes for each point. cover: it fills the screen and is cut.
     */
    static int sample(int width,int height,boolean turned,int pixel,int screenWidth,int screenHeight,boolean cover,long budget,int quality) {
        double across=(double)screenWidth/(turned?height:width),down=(double)screenHeight/(turned?width:height),shown=cover?Math.max(across,down):Math.min(across,down);
        int sample=1,larger=Math.max(width,height);
        if(quality==NATIVE) while(larger/sample>2L*Math.max(screenWidth,screenHeight)-1) sample*=2;
        else while(shown*sample*2<=1.02) sample*=2;
        while(larger/sample>(quality==ECONOMY?1536:4096) || (long)(width/sample)*(height/sample)*pixel>budget) sample*=2;
        return sample;
    }
}
