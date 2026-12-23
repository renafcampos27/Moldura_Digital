package pt.molduratv;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Text of the optional on-screen clock and capture date. */
final class OverlayText {
    static final int OFF=0,CLOCK=1,DATE=2,BOTH=3;
    static final String[] LABELS={"Desligada","Relógio","Data de captura","Relógio e data de captura"};
    private static final DateTimeFormatter DAY=DateTimeFormatter.ofPattern("d 'de' MMMM 'de' uuuu",Locale.forLanguageTag("pt-PT"));
    private static final DateTimeFormatter HOUR=DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT);
    private OverlayText() {}
    static boolean clock(int mode) { return mode==CLOCK || mode==BOTH; }
    static boolean date(int mode) { return mode==DATE || mode==BOTH; }
    static String build(int mode,long now,boolean paired,long first,long second,ZoneId zone) {
        String hour=clock(mode)?HOUR.format(Instant.ofEpochMilli(now).atZone(zone)):"";
        String day=date(mode)?dates(paired,first,second,zone):"";
        return hour.isEmpty()?day:day.isEmpty()?hour:hour+"\n"+day;
    }
    private static String dates(boolean paired,long first,long second,ZoneId zone) {
        if(first<=0) return "";
        String left=DAY.format(Instant.ofEpochMilli(first).atZone(zone)); if(!paired) return left;
        // One known date must not be attributed to both sides.
        if(second<=0) return "";
        String right=DAY.format(Instant.ofEpochMilli(second).atZone(zone));
        return left.equals(right)?left:left+"  ·  "+right;
    }
}
