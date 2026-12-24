package pt.molduratv;

import android.app.AlertDialog;
import android.content.Context;
import java.util.*;

/** D-pad accessible, independent rules for photographs and videos. Changes commit only with Guardar. */
final class FilterDialog {
    private final Context context; private final AppSettings settings;
    private final Runnable preview;
    FilterDialog(Context context,AppSettings settings) { this(context,settings,null); }
    FilterDialog(Context context,AppSettings settings,Runnable preview) { this.context=context; this.settings=settings; this.preview=preview; }
    void show() { show(null); }
    void show(MenuPanel parent) {
        String title="Filtros de reprodução",hint="Os ficheiros não são alterados.";
        MenuPanel panel=parent==null?new MenuPanel(context,title,hint):parent.child(title,hint);
        panel.section("Conteúdos")
            .row("Fotografias",()->state(settings.filter.photos,true),()->edit(panel,true))
            .row("Vídeos",()->state(settings.filter.videos,false),()->edit(panel,false));
        panel.section("Verificar");
        if(preview!=null) panel.row("Prévia dos conteúdos selecionados","Conta o que vai ser apresentado",preview);
        panel.row("Ver seleção atual","Lista todas as regras ativas",this::details)
            .row("Repor todos os conteúdos","Retira todos os filtros",()->new AlertDialog.Builder(context).setMessage("Reproduzir todos os tipos, orientações, proporções e formatos?")
                .setPositiveButton("Repor",(dialog,button)-> { settings.filter=PlaybackFilter.all(); settings.save(); }).setNegativeButton("Cancelar",null).show());
        panel.show();
    }
    static String state(PlaybackFilter.Rule rule,boolean photo) {
        if(!rule.enabled) return "Não incluir";
        if(PlaybackFilter.contradictory(rule)) return "Nenhum conteúdo corresponde";
        boolean all=rule.orientations.size()==PlaybackFilter.ORIENTATIONS.length && rule.ratios.size()==PlaybackFilter.RATIOS.length
            && rule.formats.size()==(photo?PlaybackFilter.PHOTO_FORMATS:PlaybackFilter.VIDEO_FORMATS).length;
        return all?"Incluir tudo":"Incluir com filtros";
    }
    private static String count(Set<String> selected,int total) { return selected.size()==total?"Todas as opções":selected.isEmpty()?"Nenhuma opção":selected.size()+" de "+total+" opções"; }
    private PlaybackFilter.Rule rule(boolean photo) { return photo?settings.filter.photos:settings.filter.videos; }
    private void edit(MenuPanel parent,boolean photo) {
        parent.child(photo?"Filtros das fotografias":"Filtros dos vídeos",null)
            .toggle("Incluir na apresentação",()->rule(photo).enabled,"Sim","Não",()-> {
                PlaybackFilter.Rule rule=rule(photo);
                settings.filter=settings.filter.with(photo,new PlaybackFilter.Rule(!rule.enabled,rule.orientations,rule.ratios,rule.formats,photo)); settings.save();
            })
            .row("Orientações",()->count(rule(photo).orientations,PlaybackFilter.ORIENTATIONS.length),()->choose(photo,1))
            .row("Proporções",()->count(rule(photo).ratios,PlaybackFilter.RATIOS.length),()->choose(photo,2))
            .row("Formatos de ficheiro",()->count(rule(photo).formats,(photo?PlaybackFilter.PHOTO_FORMATS:PlaybackFilter.VIDEO_FORMATS).length),()->choose(photo,3)).show();
    }
    private void choose(boolean photo,int dimension) {
        PlaybackFilter.Rule rule=photo?settings.filter.photos:settings.filter.videos;
        String[] keys=dimension==1?PlaybackFilter.ORIENTATIONS:dimension==2?PlaybackFilter.RATIOS:photo?PlaybackFilter.PHOTO_FORMATS:PlaybackFilter.VIDEO_FORMATS;
        String[] labels=dimension==1?PlaybackFilter.ORIENTATION_LABELS:dimension==2?PlaybackFilter.RATIO_LABELS:photo?PlaybackFilter.PHOTO_LABELS:PlaybackFilter.VIDEO_LABELS;
        Set<String> selected=new LinkedHashSet<>(dimension==1?rule.orientations:dimension==2?rule.ratios:rule.formats);
        boolean[] checks=new boolean[keys.length]; for(int i=0;i<keys.length;i++) checks[i]=selected.contains(keys[i]);
        AlertDialog dialog=new AlertDialog.Builder(context).setTitle(dimension==1?"Orientações permitidas":dimension==2?"Proporções permitidas":"Formatos permitidos")
            .setMultiChoiceItems(labels,checks,(d,which,checked)-> { if(checked) selected.add(keys[which]); else selected.remove(keys[which]); })
            .setPositiveButton("Guardar",(d,w)-> {
                settings.filter=settings.filter.with(photo,new PlaybackFilter.Rule(rule.enabled,dimension==1?selected:rule.orientations,dimension==2?selected:rule.ratios,dimension==3?selected:rule.formats,photo));
                settings.save();
                if(PlaybackFilter.contradictory(photo?settings.filter.photos:settings.filter.videos)) new AlertDialog.Builder(context).setMessage("Estas orientações e proporções não permitem conteúdos em comum. Revê a seleção ou usa a prévia dos filtros.").setPositiveButton("Rever",null).show();
            }).setNegativeButton("Cancelar",null).setNeutralButton("Todos / Nenhum",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v-> {
            boolean all=selected.size()!=keys.length;
            selected.clear(); if(all) selected.addAll(Arrays.asList(keys)); for(int i=0;i<keys.length;i++) dialog.getListView().setItemChecked(i,all);
        })); dialog.show();
    }
    private void details() {
        String text="Dentro de cada lista, basta corresponder a uma seleção. Entre listas, o conteúdo tem de cumprir todas as condições.\nUma seleção vazia não permite conteúdos desse tipo.\nAs proporções consideram a orientação e admitem uma pequena tolerância.\n";
        text+=describe("Fotografias",settings.filter.photos,true)+describe("Vídeos",settings.filter.videos,false);
        new AlertDialog.Builder(context).setTitle("Seleção atual").setMessage(text).setPositiveButton("Voltar",null).show();
    }
    private String describe(String title,PlaybackFilter.Rule rule,boolean photo) {
        return "\n"+title+": "+(rule.enabled?"incluídos":"excluídos")+"\nOrientações: "+labels(rule.orientations,PlaybackFilter.ORIENTATIONS,PlaybackFilter.ORIENTATION_LABELS)
            +"\nProporções: "+labels(rule.ratios,PlaybackFilter.RATIOS,PlaybackFilter.RATIO_LABELS)+"\nFormatos: "+labels(rule.formats,photo?PlaybackFilter.PHOTO_FORMATS:PlaybackFilter.VIDEO_FORMATS,photo?PlaybackFilter.PHOTO_LABELS:PlaybackFilter.VIDEO_LABELS)+"\n";
    }
    private String labels(Set<String> selected,String[] keys,String[] labels) { List<String> result=new ArrayList<>(); for(int i=0;i<keys.length;i++) if(selected.contains(keys[i])) result.add(labels[i]); return result.isEmpty()?"Nenhum":String.join(", ",result); }
}
