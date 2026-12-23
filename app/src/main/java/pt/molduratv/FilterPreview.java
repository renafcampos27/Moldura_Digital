package pt.molduratv;

import java.util.*;

/** Counts logical parts after Live/Motion expansion, not duplicated source files. */
public final class FilterPreview {
    public final int found;
    public int candidates,photos,videos,excludedType,excludedFormat,excludedGeometry,unknownGeometry;
    public final List<String> sample=new ArrayList<>();
    public FilterPreview(int found) { this.found=found; }
    public boolean accept(MediaEntry entry,PlaybackFilter filter,double ratio) {
        candidates++;
        PlaybackFilter.Rule rule=entry.isPhoto()?filter.photos:filter.videos;
        if(!rule.enabled) { excludedType++; return false; }
        if(!filter.mayAccept(entry)) { excludedFormat++; return false; }
        if(filter.needsRatio(entry) && !(ratio>0)) unknownGeometry++;
        if(!filter.accepts(entry,ratio)) { excludedGeometry++; return false; }
        if(entry.isPhoto()) photos++; else videos++;
        if(sample.size()<8) sample.add(entry.name);
        return true;
    }
    public String describe() {
        String text="Ficheiros encontrados: "+found+"\nPartes candidatas após Live/Motion Photos: "+candidates
            +"\nSelecionadas: "+photos+" fotografias e "+videos+" vídeos"
            +"\nExcluídas por tipo: "+excludedType+"\nExcluídas por formato: "+excludedFormat
            +"\nExcluídas por orientação/proporção: "+excludedGeometry
            +"\nDimensões desconhecidas quando necessárias: "+unknownGeometry;
        if(!sample.isEmpty()) text+="\n\nExemplos selecionados:\n"+String.join("\n",sample);
        return text+"\n\nUma Motion Photo pode contribuir com fotografia e vídeo. A seleção não confirma que o codec seja reproduzível na box.";
    }
}
