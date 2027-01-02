package pt.molduratv;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import java.util.*;

/** The menus of the home screen: presentation options, folders and maintenance. */
@androidx.media3.common.util.UnstableApi
final class HomeMenus {
    interface Host {
        boolean presenting(); boolean backupBusy();
        /** Scanning or handling a backup: the folders cannot change now. */
        boolean working();
        void changed(); void scan(); void pickFolder(); void pickSystemFolder(); void previewFilters(); void rebuildIndex();
    }
    private final Activity activity; private final AppSettings settings; private final Host host;
    private final StorageController storage; private final BackupController backups; private final UpdateController updates; private final Diagnostics diagnostics;
    private MenuPanel menu;
    HomeMenus(Activity activity, AppSettings settings, StorageController storage, BackupController backups, UpdateController updates, Diagnostics diagnostics, Host host) {
        this.activity = activity; this.settings = settings; this.storage = storage; this.backups = backups; this.updates = updates; this.diagnostics = diagnostics; this.host = host;
    }
    void close() { if (menu != null) menu.close(); }
    private void message(String value) { new AlertDialog.Builder(activity).setMessage(value).setPositiveButton("OK", null).show(); }

    void folders() {
        if (host.presenting()) return;
        int count = settings.roots.size();
        menu = new MenuPanel(activity, "Pastas", "As subpastas também entram na coleção.")
            .section("Coleção")
            .leave("Adicionar pasta", "Armazenamento interno, USB e discos", host::pickFolder)
            .leave("Adicionar pasta de rede ou outra app", "Usa o seletor do Android", host::pickSystemFolder)
            .row("Pastas na apresentação", this::foldersShown, this::folderChoices)
            .leave("Retirar uma pasta", activity.getResources().getQuantityString(R.plurals.folders, count, count) + " na coleção", this::manageFolders)
            .row("Conteúdos escondidos", () -> settings.selection.hidden.isEmpty() ? "Nenhum. Escondem-se na apresentação, em Informação" : hiddenCount(), this::hiddenChoices)
            .leave("Atualizar coleção", "Procura ficheiros novos ou removidos", this::refreshCollection)
            .section("Acesso")
            .leave("Permissões de ficheiros", "Acesso ao armazenamento e aos discos", () -> storage.showPermissions())
            .leave("Rever acesso às pastas", "Volta a autorizar ou a localizar uma pasta", () -> backups.reviewAccess()).show();
    }
    private String foldersShown() {
        int off = settings.selection.paused.size(), all = settings.roots.size();
        return all == 0 ? "Ainda não adicionaste pastas" : off == 0 ? "Passam todas" : "Passam " + (all - off) + " de " + all;
    }
    String hiddenCount() { int count = settings.selection.hidden.size(); return activity.getResources().getQuantityString(R.plurals.hidden, count, count); }
    /** Last part of a saved folder or of a hidden content, readable from a distance. */
    private static String shortName(String uri) {
        String path = Uri.decode(uri).replaceAll("/+$", ""); int end = Math.max(path.lastIndexOf('/'), path.lastIndexOf(':'));
        return end >= 0 && end < path.length() - 1 ? path.substring(end + 1) : path;
    }
    private void folderChoices() {
        if (settings.roots.isEmpty()) { message("Ainda não adicionaste pastas."); return; }
        MenuPanel panel = menu.child("Pastas na apresentação", "As desligadas continuam na coleção. Vale também para o protetor de ecrã.");
        for (String root : settings.roots) panel.row(shortName(root), () -> (settings.selection.paused.contains(root) ? "Não passa · " : "Passa · ") + FolderSource.display(root),
            () -> { settings.selection = settings.selection.toggleFolder(root); host.changed(); });
        panel.show();
    }
    private void hiddenChoices() {
        List<String> all = new ArrayList<>(settings.selection.hidden);
        if (all.isEmpty()) { message("Não há conteúdos escondidos. Para esconder um, abre Informação durante a apresentação."); return; }
        Collections.reverse(all); List<String> latest = all.subList(0, Math.min(50, all.size()));
        MenuPanel panel = menu.child("Conteúdos escondidos", latest.size() < all.size() ? "Os 50 mais recentes. Os ficheiros não foram apagados." : "Os ficheiros não foram apagados.")
            .leave("Mostrar todos outra vez", null, () -> { settings.selection = settings.selection.showAll(); host.changed(); });
        for (String uri : latest) panel.row(shortName(uri), () -> settings.selection.hidden.contains(uri) ? "Escondido" : "Volta a aparecer",
            () -> { settings.selection = settings.selection.toggleHidden(uri); host.changed(); });
        panel.show();
    }
    private void refreshCollection() {
        if (host.working()) message("Aguarda que a operação atual termine."); else host.scan();
    }
    void maintenance() {
        if (host.presenting()) return;
        menu = new MenuPanel(activity, "Backups e manutenção", null)
            .section("Backups")
            .leave("Guardar backup", "Pastas escolhidas e opções, sem fotografias nem vídeos", () -> backups.saveLocal())
            .leave("Restaurar backup", "Substitui as pastas e as opções atuais", () -> backups.restoreLocal())
            .leave("Guardar na rede ou noutra app", "Usa o seletor do Android", () -> backups.saveElsewhere())
            .leave("Restaurar da rede ou de outra app", "Usa o seletor do Android", () -> backups.restoreElsewhere())
            .section("Aplicação")
            .leave("Procurar atualizações", "Consulta as versões publicadas no GitHub", () -> updates.check())
            .leave("Diagnóstico", "Últimas ocorrências e índice da coleção", () -> diagnostics.show(activity, host::rebuildIndex)).show();
    }

    private static final int[] DURATIONS = {5, 10, 30, 60, 120, 300};
    private static final String[] DURATION_LABELS = {"5 segundos", "10 segundos", "30 segundos", "1 minuto", "2 minutos", "5 minutos"};
    private static final String[] ORDERS = Arrays.stream(CollectionOrder.SHOWN).mapToObj(order -> CollectionOrder.LABELS[order]).toArray(String[]::new);
    private int shownOrder() { for (int i = 0; i < CollectionOrder.SHOWN.length; i++) if (CollectionOrder.SHOWN[i] == CollectionOrder.criterion(settings.order)) return i; return 0; }
    private int duration() { for (int i = 0; i < DURATIONS.length; i++) if (DURATIONS[i] == settings.seconds) return i; return 3; }
    String durationLabel() { return DURATION_LABELS[duration()]; }

    void options() {
        if (host.presenting()) return;
        if (host.backupBusy()) { message("Aguarda que o backup termine."); return; }
        MenuPanel panel = new MenuPanel(activity, "Opções da apresentação", null); menu = panel;
        panel.row("Fotografias", () -> DURATION_LABELS[duration()] + " · " + PhotoSlides.PHOTO_LABELS[settings.photoLayout], () -> photoOptions(panel))
            .row("Vídeos", () -> (settings.muted ? "Sem som" : "Com som") + " · Verticais: " + PhotoSlides.VIDEO_LABELS[settings.layoutMode].toLowerCase(Locale.ROOT), () -> videoOptions(panel))
            .row("Ordem e repetição", () -> CollectionOrder.LABELS[settings.order] + (settings.loop ? " · Repete" : " · Não repete"), () -> orderOptions(panel))
            .row("Filtros de reprodução", () -> "Fotografias: " + FilterDialog.state(settings.filter.photos, true).toLowerCase(Locale.ROOT)
                + " · Vídeos: " + FilterDialog.state(settings.filter.videos, false).toLowerCase(Locale.ROOT), () -> new FilterDialog(activity, settings, host::previewFilters).show(panel))
            .choice("Enquadramento", "Vale para os vídeos e, com \"Sempre uma\", para as fotografias. O protetor de ecrã mostra sempre a imagem inteira.",
                new String[]{"Mostrar inteiro", "Preencher o ecrã"}, new String[]{"Pode deixar faixas pretas", "Corta as margens que não cabem"},
                () -> settings.crop ? 1 : 0, value -> { settings.crop = value == 1; host.changed(); })
            .choice("Informação no ecrã", "Aparece no canto da imagem, também no protetor de ecrã.", OverlayText.LABELS, null,
                () -> settings.screenInfo, value -> { settings.screenInfo = value; host.changed(); })
            .choice("Música de fundo", "Para ouvir a música de outra app, como o Spotify, enquanto passam as fotografias.", new String[]{"Desligada", "Ligada"},
                new String[]{"A música de outra app pára no primeiro vídeo com som", "Pausa nos vídeos com som e volta nas fotografias. Junta o botão Música aos controlos."},
                () -> settings.music ? 1 : 0, value -> { settings.music = value == 1; host.changed(); }).show();
    }
    private void photoOptions(MenuPanel parent) {
        parent.child("Fotografias", null)
            .choice("Tempo por fotografia", null, DURATION_LABELS, null, this::duration, value -> { settings.seconds = DURATIONS[value]; host.changed(); })
            .choice("Fotografias por ecrã", "Vale para a apresentação e para o protetor de ecrã.", PhotoSlides.PHOTO_LABELS, PhotoSlides.PHOTO_NOTES,
                () -> settings.photoLayout, value -> { settings.photoLayout = value; host.changed(); })
            .choice("Qualidade das fotografias", null, ImageBudget.LABELS, new String[]{"Adapta-se ao ecrã e à memória da box", "Para boxes lentas ou com pouca memória", "Usa mais memória"},
                () -> settings.qualityMode, value -> { settings.qualityMode = value; host.changed(); })
            .section("Fotografias com movimento")
            .choice("Motion Photos", "Fotografias com um vídeo incorporado no mesmo ficheiro.", MotionPhotos.LABELS, null,
                () -> settings.motionMode, value -> { settings.motionMode = value; host.changed(); })
            .choice("Live Photos", "Fotografia e vídeo MOV com o mesmo nome, na mesma pasta.", LivePhotos.LABELS, null,
                () -> settings.liveMode, value -> { settings.liveMode = value; host.changed(); }).show();
    }
    private void videoOptions(MenuPanel parent) {
        parent.child("Vídeos", null)
            .toggle("Som dos vídeos", () -> !settings.muted, "Ligado", "Desligado", () -> { settings.muted = !settings.muted; host.changed(); })
            .choice("Vídeos verticais", null, PhotoSlides.VIDEO_LABELS, PhotoSlides.VIDEO_NOTES,
                () -> settings.layoutMode, value -> { settings.layoutMode = value; host.changed(); })
            .row("4K, HDR e Dolby Vision", "Ver o que esta box indica suportar", () -> message(VideoSupport.describe(activity))).show();
    }
    private void orderOptions(MenuPanel parent) {
        parent.child("Ordem e repetição", null)
            .choice("Ordem da coleção", null, ORDERS, CollectionOrder.NOTES, this::shownOrder,
                value -> { settings.order = CollectionOrder.of(CollectionOrder.SHOWN[value], CollectionOrder.newest(settings.order)); host.changed(); })
            .row("Começar por", () -> !CollectionOrder.dated(settings.order) ? "Só se aplica às ordens por data" : CollectionOrder.newest(settings.order) ? "Mais recentes" : "Mais antigas",
                () -> { settings.order = CollectionOrder.of(CollectionOrder.criterion(settings.order), !CollectionOrder.newest(settings.order)); host.changed(); })
            .toggle("Repetir coleção", () -> settings.loop, "Sim", "Não", () -> { settings.loop = !settings.loop; host.changed(); })
            .choice("Parar sozinha", "Termina quando ninguém usa o comando durante este tempo. Depois a TV pode descansar, conforme as suas definições.",
                SettingsBackup.STOP_HOURS.stream().map(SettingsBackup::stopLabel).toArray(String[]::new), null,
                () -> SettingsBackup.STOP_HOURS.indexOf(settings.stopHours), value -> { settings.stopHours = SettingsBackup.STOP_HOURS.get(value); host.changed(); })
            .row("Continuar onde parou", () -> settings.order == CollectionOrder.RANDOM ? "Não se aplica à ordem aleatória" : settings.resume ? "Sim" : "Não, começa sempre do início",
                () -> { settings.resume = !settings.resume; host.changed(); }).show();
    }

    private void manageFolders() {
        if (host.presenting()) return;
        if (host.working()) { message("Aguarda que a operação atual termine."); return; }
        if (settings.roots.isEmpty()) { message("Ainda não adicionaste pastas."); return; }
        String[] labels = settings.roots.stream().map(FolderSource::display).toArray(String[]::new);
        new AlertDialog.Builder(activity).setTitle("Escolhe uma pasta para retirar da coleção")
            .setItems(labels, (d, which) -> new AlertDialog.Builder(activity)
                .setMessage("Retirar esta pasta da coleção? Os ficheiros são preservados.")
                .setPositiveButton("Retirar", (confirm, ok) -> {
                    String root = settings.roots.remove(which); settings.save();
                    try { if (!FolderSource.isLocal(root)) activity.getContentResolver().releasePersistableUriPermission(Uri.parse(root), Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                    catch (SecurityException ignored) { }
                    host.scan();
                }).setNegativeButton("Cancelar", null).show())
            .setNegativeButton("Fechar", null).show();
    }
}
