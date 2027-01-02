package pt.molduratv;

import java.util.*;

public final class CollectionOrder {
    static final int NAME=0,MODIFIED=1,RANDOM=2,CAPTURED=3,MODIFIED_NEWEST=4,CAPTURED_NEWEST=5,FOLDER=6;
    /** Indexed by the saved value. */
    static final String[] LABELS={"Nome","Data de modificação","Aleatória","Data de captura","Data de modificação, recentes primeiro","Data de captura, recentes primeiro","Pasta"};
    /** The menu asks for the criterion and, for dates, which end comes first; NOTES follows SHOWN. */
    static final int[] SHOWN={NAME,FOLDER,CAPTURED,MODIFIED,RANDOM};
    static final String[] NOTES={"De A a Z","Uma pasta de cada vez, com os nomes de A a Z","Quando foi tirada. A primeira vez pode demorar.","Última alteração do ficheiro","Baralha outra vez em cada repetição"};
    static int criterion(int order) { return order==CAPTURED_NEWEST?CAPTURED:order==MODIFIED_NEWEST?MODIFIED:order; }
    static boolean dated(int order) { return criterion(order)==CAPTURED || criterion(order)==MODIFIED; }
    static boolean newest(int order) { return order==CAPTURED_NEWEST || order==MODIFIED_NEWEST; }
    static int of(int criterion,boolean newest) { return !newest?criterion:criterion==CAPTURED?CAPTURED_NEWEST:criterion==MODIFIED?MODIFIED_NEWEST:criterion; }
    private CollectionOrder() {}
    static boolean captured(int order) { return order==CAPTURED || order==CAPTURED_NEWEST; }
    /** A new round of a random session: pairs stay together and the last slide is not shown twice in a row. */
    static <T> List<T> round(List<T> slides, Random random) {
        List<T> result = new ArrayList<>(slides);
        if (result.size() < 2) return result;
        T last = result.get(result.size() - 1);
        Collections.shuffle(result, random);
        if (result.get(0) == last) Collections.swap(result, 0, 1 + random.nextInt(result.size() - 1));
        return result;
    }
    public static List<MediaEntry> arrange(List<MediaEntry> input, int order, Random random) {
        Map<String, MediaEntry> unique = new LinkedHashMap<>();
        for (MediaEntry entry : input) unique.putIfAbsent(entry.uri, entry);
        List<MediaEntry> result = new ArrayList<>(unique.values());
        Comparator<MediaEntry> names = Comparator.comparing(e -> e.name, NameOrder.names());
        Comparator<MediaEntry> dates = Comparator.comparingLong(e -> e.modified);
        result.sort(order == MODIFIED ? dates.thenComparing(names) : order == MODIFIED_NEWEST ? dates.reversed().thenComparing(names) : names);
        if (order == FOLDER) {
            Map<MediaEntry, String> folders = new HashMap<>();
            for (MediaEntry entry : result) folders.put(entry, NameOrder.folder(entry.uri));
            result.sort(Comparator.comparing((MediaEntry e) -> folders.get(e), NameOrder.folders()).thenComparing(names));
        }
        if (order == RANDOM) Collections.shuffle(result, random);
        return result;
    }
}
