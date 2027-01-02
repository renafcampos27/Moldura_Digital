package pt.molduratv;

import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

/** Versioned configuration only. Android access grants cannot be exported. */
public final class SettingsBackup {
    public static final int MAX_BYTES = 1_048_576, MAX_FOLDERS = 512;
    static final List<Integer> DURATIONS = Collections.unmodifiableList(Arrays.asList(5, 10, 30, 60, 120, 300));
    /** Without using the remote; 0 never stops. */
    static final List<Integer> STOP_HOURS = Collections.unmodifiableList(Arrays.asList(0, 1, 2, 4, 8));
    static String stopLabel(int hours) { return hours == 0 ? "Nunca" : hours == 1 ? "Após 1 hora" : "Após " + hours + " horas"; }
    private static final String FORMAT = "molduratv-settings";

    public static final class Data {
        public final List<String> roots;
        public final int seconds, order, layoutMode, motionMode, liveMode,qualityMode,screenInfo,photoLayout,stopHours;
        public final PlaybackFilter filter;
        public final Selection selection;
        public final boolean crop, muted, loop, smartPhotos, resume, music;
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop) {
            this(roots, seconds, order, crop, muted, loop, true);
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos) {
            this(roots, seconds, order, crop, muted, loop, smartPhotos, smartPhotos ? PhotoSlides.AUTOMATIC : PhotoSlides.INDIVIDUAL);
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode) {
            this(roots,seconds,order,crop,muted,loop,smartPhotos,layoutMode,MotionPhotos.PHOTO);
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode,int motionMode) {
            this(roots,seconds,order,crop,muted,loop,smartPhotos,layoutMode,motionMode,PlaybackFilter.all());
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode,int motionMode,PlaybackFilter filter) {
            this(roots,seconds,order,crop,muted,loop,smartPhotos,layoutMode,motionMode,filter,LivePhotos.BOTH);
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode,int motionMode,PlaybackFilter filter,int liveMode) {
            this(roots,seconds,order,crop,muted,loop,smartPhotos,layoutMode,motionMode,filter,liveMode,ImageBudget.AUTOMATIC);
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode,int motionMode,PlaybackFilter filter,int liveMode,int qualityMode) {
            this(roots,seconds,order,crop,muted,loop,smartPhotos,layoutMode,motionMode,filter,liveMode,qualityMode,false,OverlayText.OFF);
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode,int motionMode,PlaybackFilter filter,int liveMode,int qualityMode,boolean resume,int screenInfo) {
            this(roots,seconds,order,crop,muted,loop,smartPhotos,layoutMode,motionMode,filter,liveMode,qualityMode,resume,screenInfo,PhotoSlides.photoModeFor(layoutMode));
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode,int motionMode,PlaybackFilter filter,int liveMode,int qualityMode,boolean resume,int screenInfo,int photoLayout) {
            this(roots,seconds,order,crop,muted,loop,smartPhotos,layoutMode,motionMode,filter,liveMode,qualityMode,resume,screenInfo,photoLayout,false);
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode,int motionMode,PlaybackFilter filter,int liveMode,int qualityMode,boolean resume,int screenInfo,int photoLayout,boolean music) {
            this(roots,seconds,order,crop,muted,loop,smartPhotos,layoutMode,motionMode,filter,liveMode,qualityMode,resume,screenInfo,photoLayout,music,0,Selection.NONE);
        }
        public Data(List<String> roots, int seconds, int order, boolean crop, boolean muted, boolean loop, boolean smartPhotos, int layoutMode,int motionMode,PlaybackFilter filter,int liveMode,int qualityMode,boolean resume,int screenInfo,int photoLayout,boolean music,int stopHours,Selection selection) {
            if (roots == null || roots.size() > MAX_FOLDERS) throw new IllegalArgumentException("Número de pastas inválido.");
            for (String root : roots) FolderSource.validate(root, true);
            if (!DURATIONS.contains(seconds) || !STOP_HOURS.contains(stopHours) || screenInfo < 0 || screenInfo > 3 || photoLayout < 0 || photoLayout > PhotoSlides.PHOTO_ALWAYS_TWO || order < 0 || order >= CollectionOrder.LABELS.length || liveMode<0 || liveMode>3 || qualityMode<0 || qualityMode>2
                    || layoutMode < 0 || layoutMode > 2 || motionMode < 0 || motionMode > 2 || smartPhotos != (layoutMode != PhotoSlides.INDIVIDUAL))
                throw new IllegalArgumentException("Opções da apresentação inválidas.");
            this.roots = Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(roots)));
            this.seconds = seconds; this.order = order; this.crop = crop; this.muted = muted; this.loop = loop;
            this.smartPhotos = smartPhotos;
            this.layoutMode = layoutMode;
            this.motionMode=motionMode;
            this.filter=Objects.requireNonNull(filter);
            this.liveMode=liveMode;
            this.qualityMode=qualityMode;
            this.resume=resume; this.screenInfo=screenInfo; this.photoLayout=photoLayout; this.music=music; this.stopHours=stopHours; this.selection=selection.keeping(this.roots);
        }
    }
    private SettingsBackup() {}
    public static String encode(Data data) throws JSONException {
        JSONObject options = new JSONObject().put("photoSeconds", data.seconds).put("order", data.order)
            .put("crop", data.crop).put("muted", data.muted).put("loop", data.loop).put("smartPhotos", data.smartPhotos)
            .put("presentationMode", data.layoutMode).put("motionPhotoMode",data.motionMode).put("playbackFilter",data.filter.json()).put("livePhotoMode",data.liveMode).put("photoQuality",data.qualityMode)
            .put("resumePosition",data.resume).put("screenInformation",data.screenInfo).put("photosPerScreen",data.photoLayout).put("backgroundMusic",data.music)
            .put("stopAfterHours",data.stopHours).put("selection",data.selection.json());
        String encoded = new JSONObject().put("format", FORMAT).put("schemaVersion", 13)
            .put("createdAt", Instant.now().toString()).put("folders", new JSONArray(data.roots))
            .put("options", options).toString(2) + "\n";
        if (encoded.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("A configuração excede o tamanho máximo do backup.");
        return encoded;
    }
    /** Local backups are new files; an existing backup is never truncated. */
    public static void writeNew(File target, Data data) throws IOException, JSONException {
        byte[] payload = encode(data).getBytes(StandardCharsets.UTF_8);
        try (OutputStream output = java.nio.file.Files.newOutputStream(target.toPath(),
                java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE)) {
            output.write(payload); output.flush();
        }
    }
    public static Data read(InputStream input) throws IOException, JSONException {
        if (input == null) throw new IOException("Não foi possível abrir o ficheiro.");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192]; int count;
        while ((count = input.read(buffer)) != -1) {
            if (output.size() + count > MAX_BYTES) throw new IOException("O ficheiro de backup é demasiado grande.");
            output.write(buffer, 0, count);
        }
        return decode(new String(output.toByteArray(), StandardCharsets.UTF_8));
    }
    public static Data decode(String text) throws JSONException {
        if (text == null || text.length() > MAX_BYTES) throw new IllegalArgumentException("Backup inválido.");
        checkNesting(text);
        JSONTokener tokens = new JSONTokener(text);
        Object parsed = tokens.nextValue();
        if (!(parsed instanceof JSONObject) || tokens.nextClean() != 0) throw new IllegalArgumentException("Backup inválido.");
        JSONObject document = (JSONObject) parsed;
        int schema = integer(document, "schemaVersion");
        if (!FORMAT.equals(document.get("format")) || (schema < 1 || schema > 13))
            throw new IllegalArgumentException("O ficheiro não é um backup compatível da MolduraTV.");
        JSONArray folders = document.getJSONArray("folders");
        if (folders.length() > MAX_FOLDERS) throw new IllegalArgumentException("O backup tem demasiadas pastas.");
        List<String> roots = new ArrayList<>();
        for (int i = 0; i < folders.length(); i++) {
            if (!(folders.get(i) instanceof String)) throw new IllegalArgumentException("Pasta inválida.");
            String root = (String) folders.get(i);
            FolderSource.validate(root, schema >= 2); roots.add(root);
        }
        JSONObject options = document.getJSONObject("options");
        int order = integer(options, "order");
        if (schema < 11 && order > CollectionOrder.CAPTURED || schema < 13 && order > CollectionOrder.CAPTURED_NEWEST) throw new IllegalArgumentException("Ordem inválida.");
        boolean smart = schema >= 3 ? bool(options, "smartPhotos") : true;
        int layout = schema >= 4 ? integer(options, "presentationMode") : smart ? PhotoSlides.AUTOMATIC : PhotoSlides.INDIVIDUAL;
        return new Data(roots, integer(options, "photoSeconds"), order,
            bool(options, "crop"), bool(options, "muted"), bool(options, "loop"),
            smart, layout,
            schema >= 5 ? integer(options,"motionPhotoMode") : MotionPhotos.PHOTO,
            schema >= 6 ? (schema<7?PlaybackFilter.read(options.getJSONObject("playbackFilter")).upgradeFormats():PlaybackFilter.read(options.getJSONObject("playbackFilter"))) : PlaybackFilter.all(),
            schema >= 7 ? integer(options,"livePhotoMode") : LivePhotos.SEPARATE,
            schema >= 8 ? integer(options,"photoQuality") : ImageBudget.AUTOMATIC,
            schema >= 9 && bool(options,"resumePosition"), schema >= 9 ? integer(options,"screenInformation") : OverlayText.OFF,
            schema >= 10 ? integer(options,"photosPerScreen") : PhotoSlides.photoModeFor(layout),
            schema >= 11 && bool(options,"backgroundMusic"),
            schema >= 12 ? integer(options,"stopAfterHours") : 0, schema >= 12 ? Selection.read(options.getJSONObject("selection")) : Selection.NONE);
    }
    private static void checkNesting(String text) {
        int depth = 0; boolean quoted = false, escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char value = text.charAt(i);
            if (quoted) {
                if (escaped) escaped = false;
                else if (value == '\\') escaped = true;
                else if (value == '"') quoted = false;
            } else if (value == '"') quoted = true;
            else if (value == '\'' || value == '/') throw new IllegalArgumentException("Usa um ficheiro JSON sem comentários.");
            else if (value == '{' || value == '[') {
                if (++depth > 32) throw new IllegalArgumentException("Estrutura de backup demasiado complexa.");
            } else if (value == '}' || value == ']') depth--;
        }
    }
    private static int integer(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof Integer || value instanceof Long)) throw new IllegalArgumentException("Número inválido: " + key);
        long number = ((Number) value).longValue();
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) throw new IllegalArgumentException("Número inválido: " + key);
        return (int) number;
    }
    private static boolean bool(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof Boolean)) throw new IllegalArgumentException("Opção inválida: " + key);
        return (Boolean) value;
    }
}
