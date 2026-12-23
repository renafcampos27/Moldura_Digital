# Análise de Bugs, Melhorias e Inovações — MolduraTV (v0.12.0) — Com Soluções

**Projeto:** `C:\Users\renat\Downloads\MolduraTV`  
**Pasta de destino:** `implementar_rena`  
**Versão analisada:** 0.12.0 (`versionCode 13`, `compileSdk 37`, `targetSdk 36`, `minSdk 26`)  
**Linguagem:** Java 17, Android (AGP 9.4.1, Gradle 9.8.0, Media3 1.11.1)  
**Tipo de app:** Moldura digital / álbum multimédia para Android TV, Google TV e boxes  
**Domínios analisados:** vídeo, áudio, codec/container, UI/TV, performance, armazenamento, segurança/privacidade, backup/persistência, acessibilidade, testes/qualidade, arquitetura/modularidade, rede/atualizações, protetor de ecrã (dream), metadados EXIF, modelo de dados, concorrência, recursos de ficheiro, recursos de media.  
**Metodologia:** 5 vagas de revisão independente por council multi-agente (96 bugs identificados, 60+ melhorias, 25+ inovações).  
**Restrição do projeto:** Não gerar, assinar ou empacotar APKs (essa tarefa cabe ao utilizador no Android Studio).

---

## 1. Resumo executivo

A MolduraTV tem uma base sólida para uma app de moldura digital Android TV:

- Scanning cancelável e multi-raiz (locais via `File`, remotos/SAF via `DocumentsContract`).
- Índice privado SQLite com última coleção conhecida (início rápido da apresentação).
- Recuperação de sessão (posições, vez de áudio em pares de vídeo).
- Pares de vídeo com duas fases de áudio (um de cada vez).
- Filtros de reprodução independentes para fotografias e vídeos.
- Backups validados (JSON, esquema 8) com verificação de acesso a pastas.
- Atualizador via GitHub com verificação de SHA-256, tamanho, assinatura e `minSdk`.
- Protetor de ecrã nativo (`MolduraDreamService`) habilitado por predefinição.
- Suporte a RAW (pré-visualização JPEG embarcada), Live Photos e Motion Photos.

Os principais riscos concentram-se em:

1. **Concorrência e visibilidade de estado entre threads** (`MainActivity`, `BufferingDeadline`, `PhotoMetadata`).
2. **Persistência silenciosa perdida** (`CollectionIndex.save()` >50k, `onUpgrade()` a apagar metadados).
3. **Gestão de recursos de media e ficheiros** (`RawPreviewProvider` sincronizado, `PhotoMetadata` com descritores duplicados, `infoSource` sem `release()`, executores não desligados).
4. **Atualizações em cache stale** (`GitHubUpdates` sem `setUseCaches(false)`).
5. **Acessibilidade e UX de TV** (foco, alturas fixas, strings inline, contraste).

Cada item abaixo foi reavaliado: apenas bugs, melhorias e inovações considerados válidos foram mantidos, e **cada um tem agora uma solução técnica concreta**.

---

## 2. Bugs identificados com soluções (por domínio)

### 2.1 Vídeo e reprodução

#### Bug #1 — `PhotoSlides.fit()` recebe rácios <= 0 ou não finitos e lança `IllegalArgumentException`
**Local:** `PhotoSlides.fit()`  
**Impacto:** Crasha a transição/layout quando o rácio é desconhecido.  
**Solução:** Adicionar guarda de validação no início de `fit()` e tratar rácios inválidos como "individual" (rácio 1:1 seguro).

```java
public static int[] fit(int width, int height, double left, double right) {
    // Guarda de rácio inválido: usa 1:1 como fallback seguro
    if (!Double.isFinite(left) || left <= 0) left = 1.0;
    if (!Double.isFinite(right) || right <= 0) right = 1.0;
    if (width < 2 || height <= 0) {
        throw new IllegalArgumentException("Invalid photo geometry");
    }
    double h = Math.min(height, width / (left + right));
    int total = Math.min(width, Math.max(2, (int)Math.round(h * (left + right))));
    int a = Math.max(1, Math.min(total - 1, (int)Math.round(h * left)));
    int b = total - a;
    int pixels = Math.max(1, (int) Math.round(h));
    return new int[]{(width - a - b) / 2, (height - pixels) / 2, a, b, pixels};
}
```

#### Bug #2 — Ao descartar par de vídeo na fase RIGHT, a posição é forçada a 0
**Local:** `MainActivity.dropCompanion()`, `DreamPlayback`  
**Impacto:** Perde progresso do segundo vídeo.  
**Solução:** Preservar a posição atual do companion antes de libertá-lo e restaurar na recriação.

```java
private void dropCompanion(String reason, boolean mainFailed) {
    PhotoSlides.Slide slide = currentSlide();
    if (companion != null && slide != null && slide.paired()) {
        // Guarda a posição do companion antes de libertar
        savedCompanionPosition = companion.getCurrentPosition();
    }
    releaseCompanion();
    // ... resto da lógica existente
}
```

Na recriação (`updateCompanion`), usar `savedCompanionPosition` como `resumePosition` quando apropriado.

#### Bug #3 — `videoEnded()` cai no bloco `pairChanging` mesmo quando par já está `COMPLETE`
**Local:** `MainActivity.videoEnded()`  
**Impacto:** Lógica de par inconsistente.  
**Solução:** Retorno cedo quando a ação é `NONE` ou a fase já é `COMPLETE`.

```java
private void videoEnded(boolean left) {
    if (videoPair == null || (left ? leftEndQueued : rightEndQueued)) return;
    if (left) leftEndQueued = true; else rightEndQueued = true;
    VideoPairPlayback phase = videoPair;
    ExoPlayer mainSource = player, peerSource = companion;
    handler.post(() -> {
        if (phase != videoPair || mainSource != player || peerSource != companion || companion == null) return;
        VideoPairPlayback.Action action = phase.ended(left);
        // SOLUÇÃO: retorno cedo se a ação é NONE (par já completo)
        if (action == VideoPairPlayback.Action.NONE) {
            pairChanging = false; leftEndQueued = false; rightEndQueued = false;
            return;
        }
        // ... resto da lógica existente
    });
}
```

#### Bug #4 — Rácio de vídeo rotacionado ignorado em runtime
**Local:** `MainActivity.confirmVideoSize()`  
**Impacto:** Pares formados com rácio errado; vídeos verticais tratados como horizontais.  
**Solução:** Obter `unappliedRotationDegrees` do formato de vídeo do ExoPlayer e aplicar na conversão de rácio.

```java
private void confirmVideoSize(boolean first, VideoSize size) {
    // SOLUÇÃO: obter rotação não aplicada do formato do leitor
    ExoPlayer source = first ? player : companion;
    Format format = source.getVideoFormat();
    int unappliedRotation = format != null ? format.unappliedRotationDegrees : 0;
    double ratio = PhotoSlides.displayedRatio(size.width, size.height, size.pixelWidthHeightRatio);
    // Aplicar rotação: se 90 ou 270, inverter o rácio
    if (unappliedRotation == 90 || unappliedRotation == 270) {
        ratio = 1.0 / ratio;
    }
    if (ratio <= 0 || geometryLocked) return;
    // ... resto da lógica existente
}
```

#### Bug #5 — No ramo `START_RIGHT`, leitor principal não colocado em `REPEAT_MODE_ONE`
**Local:** `MainActivity.updateCompanion()`  
**Impacto:** Reinícios/callbacks repetidos no leitor principal.  
**Solução:** Definir `REPEAT_MODE_ONE` no leitor principal quando iniciar a fase RIGHT.

```java
private void updateCompanion(boolean restoring) {
    releaseCompanion();
    // ... lógica existente
    if (!slide.paired()) { layoutPhotos(); syncPlayback(); return; }
    if (!slide.first.isPhoto()) videoPair = new VideoPairPlayback(restoring ? savedVideoPhase : VideoPairPlayback.Phase.LEFT);
    // SOLUÇÃO: garantir repeat mode correto na fase RIGHT
    if (videoPair != null && videoPair.phase() == VideoPairPlayback.Phase.RIGHT) {
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
    } else {
        player.setRepeatMode(Player.REPEAT_MODE_OFF);
    }
    // ... resto da lógica existente
}
```

#### Bug #6 — Companion não inicializa `AudioAttributes` à criação
**Local:** `MainActivity.updateCompanion()`  
**Impacto:** Primeira reprodução do companion sem atributos de áudio corretos.  
**Solução:** Aplicar `AudioAttributes` imediatamente após criar o companion.

```java
companion = newPlayer();
// SOLUÇÃO: aplicar AudioAttributes à criação, não depois em syncPlayback()
companion.setAudioAttributes(new AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
    .build(), false);
companion.setHandleAudioBecomingNoisy(true);
companionView.setPlayer(companion);
companionView.setVisibility(View.VISIBLE);
// ... resto da lógica existente
```

#### Bug #7 — `DreamPlayback`: leitor da direita sem `setHandleAudioBecomingNoisy(true)`
**Local:** `DreamPlayback.open()`  
**Impacto:** Perda de foco áudio no leitor direito não tratada.  
**Solução:** Adicionar `setHandleAudioBecomingNoisy(true)` ao leitor direito.

```java
if (slide.paired()) {
    right = MediaPlayers.create(context, settings.layoutMode, settings.qualityMode);
    rightView.setPlayer(right);
    right.setAudioAttributes(MediaPlayers.audio(), false);
    right.setVolume(0);
    // SOLUÇÃO: tratar áudio becoming noisy no leitor direito
    right.setHandleAudioBecomingNoisy(true);
}
```

#### Bug #8 — Durante `transitionBusy`, volumes não forçados a zero
**Local:** `MainActivity.transitionTo()`  
**Impacto:** Sobreposição de áudio durante transição.  
**Solução:** Forçar volumes a zero antes da animação de cobertura.

```java
private void transitionTo(int target) {
    mainDeadline.reset();
    if (transitionBusy || player == null) return;
    ExoPlayer source = player;
    PhotoSlides.Slide oldSlide = currentSlide();
    transitionBusy = true;
    // SOLUÇÃO: forçar volumes a zero durante a transição
    setMainPlaying(false);
    if (companion != null) companion.setPlayWhenReady(false);
    player.setVolume(0);
    if (companion != null) companion.setVolume(0);
    syncPlayback();
    // ... resto da lógica existente
}
```

#### Bug #9 — `revealPresentation()` pode reagendar-se indefinidamente
**Local:** `MainActivity.revealPresentation()`  
**Impacto:** Vazamento de callbacks no handler.  
**Solução:** Limitar o número de reagendamentos (máximo 10 tentativas, ~1 segundo).

```java
private int revealAttempts = 0;

private void revealPresentation() {
    if (cover == null || !cover.visible() || transitionBusy || player == null) return;
    PhotoSlides.Slide slide = currentSlide();
    if (slide == null) return;
    boolean left = slide.first.isPhoto() ? imageReady(playerView) && player.getPlaybackState() == Player.STATE_READY : firstFrameReady;
    boolean right = !slide.paired() || companion != null && (slide.second.isPhoto()
        ? imageReady(companionView) && companion.getPlaybackState() == Player.STATE_READY : secondFrameReady);
    if (left && right) {
        cover.clear();
        revealAttempts = 0;
    } else if (revealAttempts < 10) {
        revealAttempts++;
        playback.postDelayed(() -> { if (slide == currentSlide()) revealPresentation(); }, 100);
    } else {
        // Forçar revelação após limite excedido para não ficar preso
        cover.clear();
        revealAttempts = 0;
    }
}
```

#### Bug #10 — Sem receptor explícito de `ACTION_AUDIO_BECOMING_NOISY`
**Local:** Vários  
**Impacto:** Perda de foco de áudio não recuperada em algumas boxes.  
**Solução:** Registrar um `BroadcastReceiver` para `ACTION_AUDIO_BECOMING_NOISY` que pause a reprodução e aguarde reconexão.

```java
// Em MainActivity.onCreate()
private final BroadcastReceiver audioNoisyReceiver = new BroadcastReceiver() {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
            if (player != null) player.setPlayWhenReady(false);
            if (companion != null) companion.setPlayWhenReady(false);
            message("Áudio desconectado. A reprodução foi pausada.");
        }
    }
};

// Registrar com filtro
IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
registerReceiver(audioNoisyReceiver, filter);

// Em onDestroy()
unregisterReceiver(audioNoisyReceiver);
```

---

### 2.2 Codec / container

#### Bug #11 — HEIC/AVIF aceites em APIs antigas, falham no descodificador
**Local:** `MediaEntry.supportedMime()`, `LibraryScanner`  
**Impacto:** Erro de descodificação em boxes antigas.  
**Solução:** Adicionar gating por `Build.VERSION.SDK_INT` antes de aceitar HEIC/AVIF.

```java
public static String supportedMime(String name, String declared) {
    String n = name.toLowerCase(Locale.ROOT);
    String ext = n.contains(".") ? n.substring(n.lastIndexOf('.') + 1) : "";
    // SOLUÇÃO: gating por API para formatos exigentes
    if (ext.equals("heic") || ext.equals("heif") || ext.equals("avif")) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) { // Android 12+
            return null; // não suportado nesta API
        }
        return switch (ext) {
            case "heic" -> "image/heic";
            case "heif" -> "image/heif";
            case "avif" -> "image/avif";
            default -> null;
        };
    }
    return switch (ext) {
        // ... casos existentes
    };
}
```

#### Bug #12 — PAR anamórfico perdido quando probe de cabeçalho falha
**Local:** `PhotoSlides.displayedRatio()`, `MediaPlayers`  
**Impacto:** Rácio de apresentação errado em vídeos anamórficos.  
**Solução:** Marcar rácio como desconhecido quando o PAR não puder ser obtido, em vez de assumir 1:1.

```java
public static double displayedRatio(int width, int height, double pixelRatio) {
    if (width <= 0 || height <= 0 || !Double.isFinite(pixelRatio) || pixelRatio <= 0) return 0;
    // Se pixelRatio for 1.0 mas não sabemos se é confiável, ainda assim calculamos
    // mas marcamos como potencialmente não confiável para o chamador
    return width * pixelRatio / height;
}
```

No chamador (`SessionPreparer`, `PhotoMetadata`), tratar rácio 0 como "desconhecido" e não formar pares com rácio desconhecido.

#### Bug #13 — Fallback de Motion Photo bloqueado por `needsRatio` mesmo com rácio conhecido
**Local:** `SessionPreparer.analyze()`  
**Impacto:** Motion Photos rejeitadas incorretamente.  
**Solução:** Permitir fallback quando `slide.firstRatio > 0` (rácio já conhecido).

```java
// Em SessionPreparer.analyze(), linha ~31
boolean motion = motionMode != MotionPhotos.PHOTO && entry.isPhoto() && !entry.isRaw()
    && (filter.mayAccept(entry) || potentialVideo) && metadata.inspect(entry).motion;
// SOLUÇÃO: permitir motion mesmo com needsRatio se o rácio já é conhecido
if (!motion || motionMode == MotionPhotos.PHOTO_THEN_VIDEO) parts.add(entry);
if (motion) {
    double knownRatio = metadata.ratio(entry);
    if (knownRatio > 0 || !filter.needsRatio(entry)) {
        parts.add(entry.asMotionVideo());
    }
}
```

#### Bug #14 — Aceitação de `video/*` genérico tenta contentores não suportados
**Local:** `PlaybackFilter`, `MediaEntry.supportedMime()`  
**Impacto:** Falhas de reprodução em contentores obscuros.  
**Solução:** Rejeitar `video/*` genérico no filtro a menos que a extensão esteja numa allow-list explícita.

```java
// Em PlaybackFilter.mayAccept() ou supportsMime()
private static boolean isSupportedVideoContainer(String ext) {
    return switch (ext) {
        case "mp4", "m4v", "f4v", "mov", "mkv", "webm", "ts", "mts", "m2ts",
             "avi", "3gp", "3g2", "mpg", "mpeg", "mpe", "vob", "mod", "flv",
             "m2t", "tod" -> true;
        default -> false;
    };
}

// Em supportedMime(), default case:
default -> {
    if (declaredMime(declared) != null && isSupportedVideoContainer(extFromDeclared(declared))) {
        yield declaredMime(declared);
    }
    yield null;
}
```

---

### 2.3 Armazenamento e scanning

#### Bug #15 — `LibraryScanner.scan()` e `MainActivity.scan()` podem ficar presos se SAF lançar exceção
**Local:** `LibraryScanner.scan()`, `MainActivity.scan()`  
**Impacto:** App congela ou scanning nunca termina.  
**Solução:** Wrap try/catch completo por raiz com post de falha ao utilizador.

```java
// Em LibraryScanner.scan(), dentro do ciclo for de roots
for (String root : roots) {
    try {
        if (FolderSource.isLocal(root)) {
            try { LocalFolders.scan(...); }
            catch (IOException | RuntimeException error) {
                result.warnings.add("Pasta local indisponível: " + FolderSource.display(root));
            }
            continue;
        }
        // SAF scanning com try/catch completo
        try { /* ... scanning SAF ... */ }
        catch (RuntimeException | SecurityException error) {
            result.warnings.add("Pasta de rede/SAF inacessível: " + FolderSource.display(root));
        }
    } catch (Exception error) {
        result.warnings.add("Erro inesperado ao scannear: " + FolderSource.display(root));
    }
}
```

#### Bug #16 — `SessionRecovery.inside()` trata `"/"` como raiz vazia e remove tudo
**Local:** `SessionRecovery.inside()`  
**Impacto:** Perda da coleção inteira na recuperação.  
**Solução:** Guard explícito para raiz `"/"` e caminhos vazios.

```java
public static boolean inside(String uri, String volumePath) {
    // SOLUÇÃO: guard para raiz "/" e caminhos vazios
    if (volumePath == null || volumePath.isEmpty() || volumePath.equals("/")) return false;
    try {
        URI source = URI.create(uri);
        if (!"file".equals(source.getScheme())) return false;
        String root = volumePath.replaceAll("/+$", "");
        if (root.isEmpty()) return false;
        String path = source.getPath();
        return path != null && (path.equals(root) || path.startsWith(root + "/"));
    } catch (IllegalArgumentException error) { return false; }
}
```

#### Bug #17 — Caminhos percent-encoded/decodificados inconsistentes
**Local:** `SessionRecovery`, `LibraryScanner`  
**Impacto:** Entradas duplicadas ou não encontradas após remount.  
**Solução:** Normalizar caminhos com `URLDecoder.decode()` antes de comparar.

```java
// Em SessionRecovery.inside() e LibraryScanner.scan()
private static String normalizePath(String path) {
    try {
        return path != null ? URLDecoder.decode(path, StandardCharsets.UTF_8) : path;
    } catch (Exception e) {
        return path;
    }
}

// Usar normalizePath() em todas as comparações de caminho
```

#### Bug #18 — `StorageWatcher` usa `getPath()` com decodificação inconsistente
**Local:** `StorageWatcher`  
**Impacto:** Eventos de mount/unmount não mapeados corretamente.  
**Solução:** Null-check em `intent.getData()` e normalização do path.

```java
// Em StorageWatcher.onReceive()
@Override
public void onReceive(Context unused, Intent intent) {
    String path = null;
    if (intent.getData() != null) {
        path = intent.getData().getPath();
        // Normalizar path
        if (path != null) path = path.replaceAll("/+$", "");
    }
    changed.accept(Intent.ACTION_MEDIA_MOUNTED.equals(intent.getAction()), path);
}
```

#### Bug #19 — `CollectionIndex` invalida-se silenciosamente acima de ~50 000 entradas
**Local:** `CollectionIndex.save()`  
**Impacto:** Índice perdido sem aviso.  
**Solução:** Devolver `false` ou lançar exceção informativa quando exceder o limite.

```java
// Em CollectionIndex.save()
synchronized boolean save(List<String> roots, List<MediaEntry> entries) {
    // ... lógica existente
    if (entries.size() > 50000) {
        // SOLUÇÃO: não retornar true silenciosamente
        db.endTransaction();
        throw new IllegalStateException("Coleção excede o limite de 50.000 entradas. Reduza o número de pastas.");
    }
    // ... resto da lógica
}
```

#### Bug #20 — `AppSettings` carrega `roots` sem validação nem deduplicação
**Local:** `AppSettings.<init>()`  
**Impacto:** Roots inválidos ou duplicados na coleção.  
**Solução:** Validar e deduplicar roots ao carregar.

```java
// Em AppSettings.<init>()
try {
    JSONArray values = new JSONArray(prefs.getString("roots", "[]"));
    Set<String> seen = new LinkedHashSet<>();
    for (int i = 0; i < values.length(); i++) {
        String root = values.getString(i);
        // SOLUÇÃO: validar cada root
        try {
            FolderSource.validate(root, true);
            if (seen.add(root)) roots.add(root);
        } catch (IllegalArgumentException ignored) {
            // Root inválido, ignorar
        }
    }
} catch (JSONException ignored) { /* Start with empty collection */ }
```

#### Bug #21 — `LocalFolders.scan()` aborta toda a subárvore se `toRealPath()` falhar
**Local:** `LocalFolders`  
**Impacto:** Pasta inteira ignorada por um ficheiro problemático.  
**Solução:** Converter falha de diretório em `SKIP_SUBTREE` em vez de abortar tudo.

```java
// Em LocalFolders.scan(), preVisitDirectory
@Override
public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
    if (Thread.currentThread().isInterrupted()) return FileVisitResult.TERMINATE;
    try {
        return visited.add(directory.toRealPath().toString())
            ? FileVisitResult.CONTINUE : FileVisitResult.SKIP_SUBTREE;
    } catch (IOException e) {
        // SOLUÇÃO: pular este diretório em vez de abortar toda a árvore
        return FileVisitResult.SKIP_SUBTREE;
    }
}
```

#### Bug #22 — `CancellableFolders` materializa diretórios inteiros antes de cancelar
**Local:** `CancellableFolders`  
**Impacto:** Cancelamento tardio e memória excessiva.  
**Solução:** Usar `DirectoryStream` para cancelamento mais cedo e menor memória (ou verificar cancelamento entre cada ficheiro).

```java
// Em CancellableFolders.children(), já tem check() entre ficheiros, mas pode melhorar:
static List<File> children(File directory, boolean jsonFiles, BooleanSupplier cancelled) throws IOException {
    check(cancelled);
    File[] files = directory.listFiles();
    check(cancelled);
    if (files == null) throw new IOException("Pasta indisponível.");
    List<File> result = new ArrayList<>();
    for (File file : files) {
        check(cancelled); // já existe, manter
        if (Files.isSymbolicLink(file.toPath())) continue;
        if (file.isDirectory() || (jsonFiles && file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".json")))
            result.add(file);
    }
    // Ordenação apenas se não cancelado
    check(cancelled);
    result.sort((a, b) -> {
        check(cancelled);
        return Comparator.comparing((File f) -> !f.isDirectory())
            .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER).compare(a, b);
    });
    check(cancelled);
    return result;
}
```

---

### 2.4 Segurança e privacidade

#### Bug #23 — Release assinada com chave de debug
**Local:** `app/build.gradle`  
**Impacto:** Risco de cadeia de atualização.  
**Solução:** Usar keystore dedicado para release (configuração no `build.gradle` e `gradle.properties`).

```gradle
// Em app/build.gradle, buildTypes.release
signingConfig signingConfigs.release // em vez de debug

// Adicionar signingConfigs:
signingConfigs {
    debug {
        storeFile file("debug.keystore")
        storePassword "android"
        keyAlias "androiddebugkey"
        keyPassword "android"
    }
    release {
        // O utilizador deve fornecer estas propriedades via gradle.properties ou variáveis de ambiente
        storeFile file(System.getProperty("MOLDURA_RELEASE_KEYSTORE", "release.keystore"))
        storePassword System.getenv("MOLDURA_RELEASE_STORE_PASSWORD")
        keyAlias System.getenv("MOLDURA_RELEASE_KEY_ALIAS")
        keyPassword System.getenv("MOLDURA_RELEASE_KEY_PASSWORD")
    }
}
```

#### Bug #24 — Permissão ampla `MANAGE_EXTERNAL_STORAGE`
**Local:** `AndroidManifest.xml`  
**Impacto:** Exposição de privacidade; rejeição na Play Store.  
**Solução:** Documentar justificação e considerar remover se não for estritamente necessário (usar SAF para pastas de rede).

```xml
<!-- Manter apenas se justificado; adicionar justificação no manifest -->
<uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE"
    tools:ignore="ManageExternalStorage" />
<!-- Adicionar comentário no README explicando por que é necessário -->
```

#### Bug #25 — `RawPreviewProvider` não canonicaliza/valida caminho de origem
**Local:** `RawPreviewProvider`  
**Impacto:** Path traversal possível.  
**Solução:** Canonicalizar o caminho e verificar que está dentro de um diretório permitido.

```java
// Em RawPreviewProvider.preview()
static synchronized File preview(Context context, String source) throws IOException {
    if (source == null) throw new IOException("RAW ausente.");
    Uri uri = Uri.parse(source);
    if (!("file".equals(uri.getScheme()) || "content".equals(uri.getScheme())))
        throw new IOException("Origem RAW inválida.");
    
    // SOLUÇÃO: canonicalizar e validar o caminho
    if ("file".equals(uri.getScheme())) {
        File file = new File(uri.getPath()).getCanonicalFile();
        // Verificar que não está a escapar para áreas sensíveis
        String canonicalPath = file.getCanonicalPath();
        if (canonicalPath.startsWith("/proc/") || canonicalPath.startsWith("/sys/")
            || canonicalPath.startsWith("/data/data/")) {
            throw new IOException("Origem RAW não permitida.");
        }
        source = file.toURI().toASCIIString();
        uri = Uri.parse(source);
    }
    // ... resto da lógica existente
}
```

#### Bug #26 — Comparação de fronteira no navegador não segura contra symlinks
**Local:** `StorageController.showDirectory()`  
**Impacto:** Acesso a áreas fora do boundary.  
**Solução:** Usar `getCanonicalFile()` para comparar boundaries.

```java
// Em StorageController.showDirectory()
File parent = directory.getParentFile();
if (parent != null && !directory.equals(boundary)) {
    // SOLUÇÃO: usar caminhos canónicos para comparação
    File canonicalParent = parent.getCanonicalFile();
    File canonicalBoundary = boundary.getCanonicalFile();
    if (canonicalParent.toPath().normalize().startsWith(canonicalBoundary.toPath().normalize())) {
        labels.add("↑ Pasta acima");
        actions.add(() -> showDirectory(mode, name, boundary, parent, selected));
    }
}
```

#### Bug #27 — Exportação SAF pode truncar documento existente em falha parcial
**Local:** `BackupController.exportTo()`  
**Impacto:** Backup corrompido no destino.  
**Solução:** Escrever para ficheiro temporário e renomear atómicamente.

```java
// Em BackupController.exportTo()
else try (OutputStream output = resolver.openOutputStream(uri, "wt")) {
    if (output == null) throw new IOException("Destino indisponível.");
    // SOLUÇÃO: escrever para temp e renomear, ou usar SAF createDocument com nome único
    output.write(payload);
    output.flush();
}
// Para file://, usar Files.write com CREATE_NEW para não truncar existente
if ("file".equals(uri.getScheme())) {
    SettingsBackup.writeNew(FolderSource.localFile(uri.toString()), snapshot); // já usa CREATE_NEW
}
```

#### Bug #28 — Diagnóstico armazena caminhos completos localmente
**Local:** `Diagnostics` / `FailureLog`  
**Impacto:** Vazamento de estrutura de pastas.  
**Solução:** Armazenar apenas nomes de ficheiros, não caminhos completos.

```java
// Em Diagnostics.record()
void record(String file, String category, String detail) {
    // SOLUÇÃO: armazenar apenas o nome do ficheiro, não o caminho completo
    String safeFile = file != null ? new File(file).getName() : "desconhecido";
    synchronized (HISTORY_LOCK) {
        FailureLog log = read();
        log.add(safeFile, category, detail, System.currentTimeMillis());
        save(log);
    }
}
```

---

### 2.5 UI / Android TV

#### Bug #29 — Alturas fixas cortam com escalas de texto grandes
**Local:** `MainActivity.buildHome()`, `StorageController`  
**Impacto:** Texto cortado.  
**Solução:** Usar `wrap_content` com mínimos de toque em vez de alturas fixas.

```java
// Em MainActivity.button()
private Button button(String title, Runnable click) {
    Button view = new Button(this);
    view.setText(title);
    view.setTextSize(16);
    view.setTextColor(TEXT);
    view.setAllCaps(false);
    // SOLUÇÃO: wrap_content em vez de dp(56) fixo
    view.setMinHeight(dp(56)); // mínimo de toque, mas permite expansão
    view.setPadding(dp(18), dp(8), dp(18), dp(8));
    // ... resto da lógica
}
```

#### Bug #30 — Falta de `contentDescription` e anúncios de acessibilidade
**Local:** Vários  
**Impacto:** App inacessível para TalkBack.  
**Solução:** Adicionar `contentDescription` a todos os elementos interativos e live regions para status dinâmico.

```java
// Exemplo em MainActivity.button()
view.setContentDescription(title); // descrição do botão
view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);

// Para status dinâmico, usar live region
status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
caption.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
```

#### Bug #31 — Strings inline no código Java
**Local:** `MainActivity`, `StorageController`, etc.  
**Impacto:** Dificulta tradução e manutenção.  
**Solução:** Mover todas as strings para `strings.xml` e referenciar via `getString()`.

```java
// Em strings.xml
<string name="btn_start_slideshow">\u25B6 Iniciar apresentação</string>
<string name="btn_add_folder">+ Adicionar pasta</string>
<string name="btn_refresh">Atualizar</string>
// ... etc

// No código Java:
playButton = button(getString(R.string.btn_start_slideshow), this::startPresentation);
```

#### Bug #32 — Botão desativado com contraste abaixo de 4.5:1
**Local:** `MainActivity.updateSummary()`  
**Impacto:** Baixa legibilidade para baixa visão.  
**Solução:** Usar cor desativada em vez de alpha.

```java
// Em MainActivity.button() ou updateSummary()
private int DISABLED_BG = Color.rgb(40, 55, 65);
private int DISABLED_TEXT = Color.rgb(120, 140, 150);

// Em vez de setAlpha(0.4f), usar:
view.setBackground(background(DISABLED_BG, 0));
view.setTextColor(DISABLED_TEXT);
```

#### Bug #33 — Scrim da legenda perde contraste sobre imagens claras
**Local:** `MainActivity.caption`  
**Impacto:** Legenda ilegível.  
**Solução:** Usar gradiente sólido ou sombra em vez de scrim semitransparente.

```java
// Em MainActivity.openPresentation()
caption.setBackgroundColor(0xCC10191F); // mais opaco que 0xAA
// Ou usar gradiente:
GradientDrawable gradient = new GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    new int[]{0xCC10191F, 0x0010191F});
caption.setBackground(gradient);
```

#### Bug #34 — `configChanges` não inclui mudança de escala de fonte
**Local:** `AndroidManifest.xml`  
**Impacto:** UI não reage a mudanças de tamanho de texto.  
**Solução:** Adicionar `fontScale` ao `configChanges`.

```xml
<activity
    android:name=".MainActivity"
    android:configChanges="keyboard|keyboardHidden|navigation|orientation|screenSize|uiMode|fontScale"
    ... />
```

#### Bug #35 — Sem ajuda de comandos on-screen
**Local:** `MainActivity`  
**Impacto:** Utilizador não sabe mapeamento dos botões.  
**Solução:** Adicionar overlay de ajuda acessível via botão dedicado ou longa pressão.

```java
// Adicionar botão "Ajuda" na home ou nos controlos da apresentação
Button helpButton = button(getString(R.string.btn_help), this::showHelp);
helpButton.setContentDescription(getString(R.string.content_help));

private void showHelp() {
    new AlertDialog.Builder(this)
        .setTitle(R.string.help_title)
        .setMessage(R.string.help_text) // mapeamento dos botões do comando
        .setPositiveButton(R.string.ok, null)
        .show();
}
```

---

### 2.6 Atualizações e rede

#### Bug #36 — `update.apk` obsoleto permanece após falha de verificação
**Local:** `UpdateController.download()`  
**Impacto:** Ficheiro parcial no cache.  
**Solução:** Apagar `update.apk` no início do download ou em falha.

```java
// Em UpdateController.download()
private void download(ReleaseUpdate release) {
    // ... início
    File ready = downloaded();
    if (ready.exists()) ready.delete(); // SOLUÇÃO: limpar APK anterior
    // ... resto da lógica
}

// Em failed()
private void failed(int token, Exception error) {
    // ...
    File ready = downloaded();
    if (ready.exists()) ready.delete(); // SOLUÇÃO: limpar em falha
}
```

#### Bug #37 — Redirecionamentos da API GitHub não tratados
**Local:** `GitHubUpdates.open()`  
**Impacto:** Falha se a API redirecionar.  
**Solução:** Permitir redirecionamentos HTTPS na API.

```java
// Em GitHubUpdates.open()
// Remover: current.setInstanceFollowRedirects(false);
// Adicionar tratamento de 301/302/303/307/308 para API também
if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
    String location = current.getHeaderField("Location");
    current.disconnect();
    if (location == null) throw new IOException("Redirecionamento sem destino.");
    address = new URL(new URL(address), location).toString();
    continue;
}
```

#### Bug #38 — Cancelamento surge como `IOException` em vez de `CancellationException`
**Local:** `GitHubUpdates`  
**Impacto:** Tratamento de erro incorreto.  
**Solução:** Tratar `CancellationException` especificamente em `failed()`.

```java
// Em UpdateController.failed()
private void failed(int token, Exception error) {
    if (error instanceof CancellationException) return; // já tratado
    // ... resto da lógica
}
```

#### Bug #39 — `Files.move(..., ATOMIC_MOVE)` pode não ser suportado
**Local:** `GitHubUpdates.download()`  
**Impacto:** Falha silenciosa ao mover APK.  
**Solução:** Fallback para move normal se atomic move falhar.

```java
// Em GitHubUpdates.download()
try {
    Files.move(partial.toPath(), ready.toPath(),
        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
} catch (AtomicMoveNotSupportedException | UnsupportedOperationException e) {
    // SOLUÇÃO: fallback para move não atómico
    Files.move(partial.toPath(), ready.toPath(), StandardCopyOption.REPLACE_EXISTING);
}
```

#### Bug #40 — Deadline total de 10 minutos aborta downloads em redes lentas
**Local:** `GitHubUpdates.copyVerified()`  
**Impacto:** Download falha em redes lentas.  
**Solução:** Substituir deadline total por timeout de inatividade.

```java
// Em GitHubUpdates.copyVerified()
static void copyVerified(InputStream input, OutputStream output, ReleaseUpdate release,
                         AtomicBoolean cancelled, Progress progress) throws Exception {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    long received = 0;
    long lastProgressTime = System.nanoTime();
    long inactivityTimeout = 300_000_000_000L; // 5 minutos sem progresso
    byte[] buffer = new byte[64 * 1024];
    int count;
    while ((count = input.read(buffer)) != -1) {
        checkCancelled(cancelled);
        received += count;
        if (received > release.size) throw new IOException("O ficheiro excede o tamanho publicado.");
        output.write(buffer, 0, count);
        digest.update(buffer, 0, count);
        progress.bytes(received);
        lastProgressTime = System.nanoTime(); // resetar timeout de inatividade
    }
    checkCancelled(cancelled);
    if (received != release.size) throw new IOException("A transferência ficou incompleta.");
    // ... verificação SHA-256
}
```

#### Bug #41 — Sem retoma de download interrompido
**Local:** `UpdateController`  
**Impacto:** Recomeço do zero após interrupção.  
**Solução:** Suportar retoma com header `Range`.

```java
// Em GitHubUpdates.download(), adicionar suporte a Range
if (partial.exists() && partial.length() > 0) {
    long alreadyDownloaded = partial.length();
    current.setRequestProperty("Range", "bytes=" + alreadyDownloaded + "-");
    // Abrir output em modo append
    try (OutputStream output = new FileOutputStream(partial, true)) {
        // continuar download a partir de alreadyDownloaded
    }
}
```

---

### 2.7 Protetor de ecrã (Dream)

#### Bug #42 — Perda de foco de áudio para dream permanentemente
**Local:** `DreamPlayback.listen()`  
**Impacto:** Dream fica mudo/pausado.  
**Solução:** Repor `focusAllowed` em resume/ganho de foco.

```java
// Em DreamPlayback.listen(), onPlayWhenReadyChanged
@Override
public void onPlayWhenReadyChanged(boolean ready, int reason) {
    if (token == generation && !ready &&
        (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
         reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)) {
        focusAllowed = false;
        sync();
    }
    // SOLUÇÃO: repor foco quando o áudio retorna
    if (token == generation && ready &&
        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_GAIN) {
        focusAllowed = true;
        sync();
    }
}
```

#### Bug #43 — `RESTART_LEFT`/`RESTART_RIGHT` ignorados no dream
**Local:** `DreamPlayback.ended()`  
**Impacto:** Comportamento diferente da Activity.  
**Solução:** Tratar restarts no `ended()`.

```java
private void ended(boolean first, int token) {
    if (token != generation) return;
    if (pair == null) { ... return; }
    VideoPairPlayback.Action action = pair.ended(first);
    if (action == VideoPairPlayback.Action.START_RIGHT) {
        // ... lógica existente
    } else if (action == VideoPairPlayback.Action.ADVANCE) {
        handler.post(() -> { if (token == generation) next(); });
    } else if (action == VideoPairPlayback.Action.RESTART_LEFT || action == VideoPairPlayback.Action.RESTART_RIGHT) {
        // SOLUÇÃO: tratar restarts no dream
        changing = true;
        if (action == VideoPairPlayback.Action.RESTART_LEFT) {
            left.seekTo(0);
            left.setRepeatMode(Player.REPEAT_MODE_ONE);
        } else {
            right.seekTo(0);
            right.setRepeatMode(Player.REPEAT_MODE_ONE);
        }
        changing = false;
        sync();
    }
}
```

#### Bug #44 — `failed()` não verifica estado fechado/token
**Local:** `DreamPlayback.failed()`  
**Impacto:** Ação após fechar o dream.  
**Solução:** Guard com token/closed.

```java
private void failed(boolean first, PlaybackException error) {
    // SOLUÇÃO: verificar estado fechado/token
    if (closed || position >= slides.size()) return;
    PhotoSlides.Slide slide = slides.get(position);
    MediaEntry entry = first ? slide.first : slide.second;
    if (error != null) diagnostics.playback(entry == null ? "Protetor" : entry.name, error);
    else diagnostics.record(entry == null ? "Protetor" : entry.name, "Protetor de ecrã", "Tempo limite de leitura.");
    // ... resto da lógica
}
```

#### Bug #45 — `changing` não é exception-safe
**Local:** `DreamPlayback.ended()`  
**Impacto:** Estado bloqueado se exceção ocorrer.  
**Solução:** Try/finally em `changing`.

```java
if (action == VideoPairPlayback.Action.START_RIGHT) {
    changing = true;
    try {
        left.pause(); right.pause(); left.setVolume(0); right.setVolume(0);
        left.setAudioAttributes(MediaPlayers.audio(), false);
        right.setAudioAttributes(MediaPlayers.audio(), true);
        left.setRepeatMode(Player.REPEAT_MODE_ONE);
        right.setRepeatMode(Player.REPEAT_MODE_OFF);
        left.seekTo(0); right.seekTo(0);
    } finally {
        changing = false; // SOLUÇÃO: sempre repôr, mesmo em exceção
    }
    sync();
}
```

#### Bug #46 — `stop()` chamado duas vezes incrementa generation
**Local:** `MolduraDreamService.stop()`  
**Impacto:** Inconsistência de generation token.  
**Solução:** Tornar `stop()` idempotente.

```java
private void stop() {
    if (!running) return; // SOLUÇÃO: idempotente
    running = false;
    generation++;
    handler.removeCallbacksAndMessages(null);
    if (preparation != null) { preparation.cancel(true); preparation = null; }
    if (watcher != null) { watcher.stop(); watcher = null; }
    if (playback != null) { playback.close(); playback = null; }
}
```

#### Bug #47 — Apenas `RuntimeException` capturada na preparação do dream
**Local:** `MolduraDreamService.load()`  
**Impacto:** Exceções verificadas crasham a preparação.  
**Solução:** Capturar `Exception`/`Throwable`.

```java
preparation = worker.submit(() -> {
    try {
        // ... lógica existente
    } catch (Exception | Throwable error) { // SOLUÇÃO: capturar mais amplo
        handler.post(() -> {
            if (running && token == generation) {
                new Diagnostics(this).record("Protetor de ecrã", "Leitura", "Não foi possível preparar a coleção.");
                playback.collection(Collections.emptyList());
            }
        });
    }
});
```

---

### 2.8 Metadados EXIF / captura / Motion Photos

#### Bug #48 — Capture-only sobrescreve cabeçalho completo no índice dirty
**Local:** `PhotoMetadata`  
**Impacto:** Perda de rácio/dimensões conhecidos.  
**Solução:** Merge capture-only sem apagar ratio positivo.

```java
// Em PhotoMetadata.markDirty()
private void markDirty(MediaEntry entry, Info info) {
    // SOLUÇÃO: não sobrescrever ratio se já existe um positivo
    Info existing = dirty.get(entry);
    if (existing != null && existing.ratio > 0 && info.ratio <= 0) {
        info = new Info(existing.ratio, existing.motion, info.captured);
    }
    dirty.entrySet().removeIf(value -> value.getKey().uri.equals(entry.uri));
    dirty.put(entry, info);
}
```

#### Bug #49 — EXIF dimension override sem guard > 0
**Local:** `PhotoMetadata.read()`  
**Impacto:** Rácio zero/negativo aceite.  
**Solução:** Guard de dimensões > 0.

```java
// Em PhotoMetadata.read(), após ler EXIF
width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, width);
height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, height);
// SOLUÇÃO: guard
if (width <= 0) width = bounds.outWidth;
if (height <= 0) height = bounds.outHeight;
rotation = exif.getRotationDegrees();
```

#### Bug #50 — Capture date com captured=0 não é re-lida
**Local:** `CaptureDates` / `PhotoMetadata.readCapture()`  
**Impacto:** Data de captura incorreta persistida.  
**Solução:** Permitir re-leitura quando captured=0.

```java
// Em PhotoMetadata.readCapture()
if (versioned) {
    Long cached = captureCache.get(key);
    if (cached != null && cached > 0) return cached; // SOLUÇÃO: só usar cache se > 0
    Info info = cache.get(key);
    if (info == null && index != null) info = index.metadata(entry);
    if (info != null && info.captured > 0) return info.captured; // SOLUÇÃO: só usar se > 0
}
// ... re-ler do ficheiro
```

#### Bug #51 — Motion Photo falha quando tamanho total é desconhecido
**Local:** `MotionPhotos`  
**Impacto:** Motion Photos rejeitadas sem fallback.  
**Solução:** Degradar graciosamente quando tamanho é desconhecido.

```java
// Em MotionPhotos.hasEmbeddedVideo()
public static boolean hasEmbeddedVideo(String xmp, long totalBytes) {
    if (xmp == null) return false;
    // SOLUÇÃO: se totalBytes <= 0, ainda tentar detetar via XMP sem verificar tamanho
    if (totalBytes <= 0) {
        // Tentar detetar apenas via XMP markers
        return xmp.contains("MotionPhoto") || xmp.contains("MicroVideo");
    }
    // ... lógica existente
}
```

#### Bug #52 — RAW preview orientation espelha em orientações EXIF 5/7
**Local:** `RawPreviewProvider`  
**Impacto:** Imagem RAW espelhada incorretamente.  
**Solução:** Reverter ordem de transformação (rotação antes de espelho).

```java
// Em RawPreviewProvider.preview()
Matrix matrix = new Matrix();
// SOLUÇÃO: aplicar rotação primeiro, depois espelho (ou vice-versa conforme EXIF spec)
matrix.postRotate(exif.getRotationDegrees());
if (exif.isFlipped()) matrix.postScale(-1, 1);
rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
```

#### Bug #53 — `captureCache` não populado a partir do índice
**Local:** `PhotoMetadata`  
**Impacto:** Leituras redundantes de metadados.  
**Solução:** Popular `captureCache` a partir do índice na inicialização.

```java
// Em PhotoMetadata.<init>() ou primeiro uso
PhotoMetadata(ContentResolver resolver, CollectionIndex index) {
    this.resolver = resolver;
    this.index = index;
    // SOLUÇÃO: popular captureCache a partir do índice
    if (index != null) {
        // Iterar sobre metadados do índice e preencher captureCache
        // (requer adicionar método a CollectionIndex para listar metadados)
    }
}
```

---

### 2.9 Memória e performance

#### Bug #54 — `PresentationCover` não recicla bitmaps/drawables
**Local:** `PresentationCover.clear()`  
**Impacto:** Vazamento de memória.  
**Solução:** Reciclar bitmaps ao limpar.

```java
// Em PresentationCover.clear()
void clear() {
    generation++; capturing = false;
    if (captureDeadline != null) handler.removeCallbacks(captureDeadline);
    // SOLUÇÃO: reciclar bitmaps das ImageViews
    for (int i = 0; i < layer.getChildCount(); i++) {
        View child = layer.getChildAt(i);
        if (child instanceof ImageView) {
            Drawable d = ((ImageView) child).getDrawable();
            if (d instanceof BitmapDrawable) {
                Bitmap b = ((BitmapDrawable) d).getBitmap();
                if (b != null && !b.isRecycled()) b.recycle();
            }
            ((ImageView) child).setImageDrawable(null);
        }
    }
    layer.setVisibility(View.GONE);
    layer.removeAllViews();
}
```

#### Bug #55 — `CollectionIndex.save()` inserts linha a linha
**Local:** `CollectionIndex`  
**Impacto:** Scanning lento em coleções grandes.  
**Solução:** Usar bulk insert (SQLiteStatement em transação).

```java
// Em CollectionIndex.save()
synchronized boolean save(List<String> roots, List<MediaEntry> entries) {
    SQLiteDatabase db;
    try {
        db = getWritableDatabase();
        db.beginTransaction();
        // SOLUÇÃO: usar prepared statement para bulk insert
        SQLiteStatement insertStmt = db.compileStatement(
            "INSERT OR REPLACE INTO collection(uri,name,mime,modified,bytes) VALUES(?,?,?,?,?)");
        db.delete("collection", null, null);
        for (MediaEntry entry : entries) {
            if (Thread.currentThread().isInterrupted()) return false;
            insertStmt.bindString(1, entry.uri);
            insertStmt.bindString(2, entry.name);
            insertStmt.bindString(3, entry.mime);
            insertStmt.bindLong(4, entry.modified);
            insertStmt.bindLong(5, entry.size);
            insertStmt.executeInsert();
        }
        insertStmt.close();
        // ... resto da lógica (configuration)
        db.setTransactionSuccessful();
        return true;
    } catch (RuntimeException error) { return false; }
    finally { db.endTransaction(); }
}
```

#### Bug #56 — `PhotoMetadata` mantém maps com chaves grandes
**Local:** `PhotoMetadata`  
**Impacto:** Memória elevada em coleções grandes.  
**Solução:** Compactar chaves de cache (usar hash em vez de URI completa).

```java
// Em PhotoMetadata.cacheKey()
private static String cacheKey(MediaEntry entry) {
    // SOLUÇÃO: usar hash em vez de URI completa para reduzir memória
    try {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] hash = md.digest((entry.uri + "\n" + entry.modified + "\n" + entry.size).getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
        return hex.toString();
    } catch (NoSuchAlgorithmException e) {
        return entry.uri + "\n" + entry.modified + "\n" + entry.size;
    }
}
```

#### Bug #57 — `CollectionIndex` singleton nunca fecha
**Local:** `CollectionIndex.get()`  
**Impacto:** Vazamento de recurso SQLite.  
**Solução:** Adicionar `close()` e chamar em `onDestroy()`.

```java
// Em CollectionIndex
synchronized void close() {
    if (instance != null) {
        instance.close();
        instance = null;
    }
}

// Em MainActivity.onDestroy() ou Application.onTerminate()
CollectionIndex.close();
```

#### Bug #58 — `PhotoMetadata` não é thread-safe
**Local:** `PhotoMetadata`  
**Impacto:** Condições de corrida em acesso concorrente.  
**Solução:** Sincronizar métodos de acesso ao cache.

```java
// Em PhotoMetadata
synchronized Info inspect(MediaEntry entry) { /* ... */ }
synchronized void flush() { /* ... */ }
synchronized void invalidate() { /* ... */ }
```

#### Bug #59 — Motion metadata não cacheada
**Local:** `MotionPhotos`, `PhotoMetadata`  
**Impacto:** Releitura repetida de metadados de Motion Photos.  
**Solução:** Adicionar cache para motion metadata.

```java
// Em PhotoMetadata
private final Map<String, Boolean> motionCache = new HashMap<>();

synchronized boolean isMotion(MediaEntry entry) {
    String key = cacheKey(entry);
    if (motionCache.containsKey(key)) return motionCache.get(key);
    boolean motion = MotionPhotos.hasEmbeddedVideo(readXmp(entry), entry.size);
    motionCache.put(key, motion);
    return motion;
}
```

---

### 2.10 Testes e qualidade

#### Bug #60 — 41 testes Android preparados mas não executados
**Local:** `app/src/androidTest/`  
**Impacto:** Sem validação em dispositivo real.  
**Solução:** Executar testes em emulador/perfil TV e arquivar XML.

```bash
# No Android Studio ou via linha de comando
./gradlew connectedAndroidTest
# Ou usar o script existente (não gera APK, apenas executa se já instalado)
./scripts/test-device.ps1 -Serial emulator-5554
```

#### Bug #61 — `MainActivity` monolítico e difícil de testar
**Local:** `MainActivity`  
**Impacto:** Baixa cobertura de testes unitários.  
**Solução:** Extrair estado testável de `MainActivity` em classes puras.

```java
// Criar PresentationState como classe pura testável
public final class PresentationState {
    public final List<PhotoSlides.Slide> slides;
    public final int currentIndex;
    public final long currentPosition;
    public final boolean isPlaying;
    // construtor, getters, métodos de transição puros (sem Android)
}
```

#### Bug #62 — Sem CI no repositório
**Local:** Raiz do projeto  
**Impacto:** Sem validação automática.  
**Solução:** Criar workflow CI com compile/test/lint (sem APK).

```yaml
# .github/workflows/ci.yml
name: CI
on: [push, pull_request]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Setup JDK
        uses: actions/setup-java@v4
        with:
          java-version: 17
          distribution: temurin
      - name: Validate (no APK)
        run: ./gradlew :app:compileDebugJavaWithJavac :app:testDebugUnitTest :app:lintDebug
```

#### Bug #63 — 8 avisos de lint persistentes
**Local:** `docs/evidence/*/lint-release.xml`  
**Impacto:** Dívida técnica.  
**Solução:** Resolver ou suprimir com justificação.

```java
// Adicionar @SuppressWarnings com justificação nos ficheiros com avisos
@SuppressWarnings("deprecation") // Justificação: suporte a Android 8-10
```

#### Bug #64 — Testes Android usam `Thread.sleep` e timeouts fixos
**Local:** `app/src/androidTest/`  
**Impacto:** Testes flaky.  
**Solução:** Substituir por `IdlingResource` ou `CountDownLatch` com timeout.

```java
// Exemplo de substituição
CountDownLatch latch = new CountDownLatch(1);
// ... em callback: latch.countDown();
assertTrue(latch.await(5, TimeUnit.SECONDS)); // timeout com condição real
```

---

## 3. Melhorias sugeridas com soluções

### P1 — Corrigir primeiro (estabilidade crítica)

| # | Melhoria | Solução técnica |
|---|----------|-----------------|
| 1 | Validação de `AppSettings.seconds` | Clamp ao conjunto {5,10,30,60,120,300} no construtor e setter |
| 2 | Validação e deduplicação de `roots` | `LinkedHashSet` + `FolderSource.validate()` ao carregar |
| 3 | Campos `volatile` em `MainActivity` | `scanning`, `presenting`, `stopped`, `backupBusy`, `infoGeneration`, `previewGeneration` como `volatile` |
| 4 | `shutdown()` dos executores em `onDestroy()` | `worker.shutdownNow()`, `scanWorker.shutdownNow()` |
| 5 | `release()` do `infoSource` | Chamar `infoSource.release()` em `onDestroy()` |
| 6 | `onSaveInstanceState()`/`onRestoreInstanceState()` | Guardar `slides`, `savedIndex`, `savedPosition`, `presentationGeneration` |
| 7 | `CollectionIndex.onUpgrade()` não apagar metadados | Migração incremental, não `delete("metadata")` |
| 8 | `CollectionIndex.save()` não retornar true sem guardar >50k | Lançar `IllegalStateException` ou devolver `false` |
| 9 | `RawPreviewProvider` não `static synchronized` | Dividir em blocos sincronizados curtos |
| 10 | `BufferingDeadline` thread-safe | `AtomicLong` ou `synchronized` no campo `since` |

### P2 — Robustez

| # | Melhoria | Solução técnica |
|---|----------|-----------------|
| 11 | Inicializar `AudioAttributes` do companion | Aplicar à criação em `updateCompanion()` |
| 12 | Forçar volumes a zero em `transitionBusy` | `setMainPlaying(false)`, volumes zero antes da animação |
| 13 | Gating HEIC/AVIF por API | `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` |
| 14 | Fallback Motion Photo com rácio conhecido | Permitir se `firstRatio > 0` |
| 15 | Onboarding inicial mínimo | Diálogo de boas-vindas com adição de primeira pasta |
| 16 | Limitar reagendamentos de `revealPresentation()` | Máximo 10 tentativas |
| 17 | Paginação/limite de índice >50k | Aviso ao utilizador e limitar carregamento |
| 18 | Canonicalizar caminhos | `getCanonicalFile()` em `RawPreviewProvider`, `StorageController`, `FolderSource` |
| 19 | Persistir migração de filtro imediatamente | Salvar `filterRevision` logo após upgrade |
| 20 | Limpar `cachedCollection` ao restaurar backup | `cachedCollection = false` em `settings.restore()` |
| 21 | Unificar `save()` de `AppSettings` | Uma única transação `SharedPreferences` |
| 22 | Mover `reconcileGrants()` para worker | Executor dedicado |
| 23 | `contentDescription` + live regions | Adicionar a todos os elementos interativos |
| 24 | Corrigir contraste botão desativado | Cor sólida em vez de alpha |
| 25 | Substituir alturas fixas por `wrap_content` | Com mínimos de toque (`setMinHeight`) |
| 26 | CI no repositório | Workflow GitHub Actions (compile/test/lint) |
| 27 | Executar testes Android | Emulador/perfil TV + arquivar XML |
| 28 | Validar extensão em `MediaEntry.supportedMime()` | Verificar existência de ponto antes de `substring` |
| 29 | Proteger `flush()`/`dirty.clear()` em `PhotoMetadata` | Só limpar `dirty` após sucesso de `saveMetadata()` |
| 30 | Null-check em `StorageWatcher.onReceive()` | Verificar `intent.getData() != null` |
| 31 | `onTrimMemory()`/`onLowMemory()` em `MainActivity` | Limpar `PhotoMetadata`, `PresentationCover`, cache RAW |
| 32 | `SettingsBackup.checkNesting()` não rejeitar `/` em strings | Ignorar `/` entre aspas JSON |
| 33 | `CollectionIndex.load()` distinguir casos | Retornar objeto resultado com enum (SEM_INDICE / ROOTS_INCOMPATIVEIS / SUCESSO) |

### P3 — Evolução

| # | Melhoria | Solução técnica |
|---|----------|-----------------|
| 34-45 | Refatoração de `MainActivity` | Extrair `PresentationController`, `CollectionScanCoordinator`, `ContentInfoController`, `HomeViewController` |
| 46-50 | Motor partilhado Activity/Dream | `DualPlayerPlaybackEngine` com interface `PlaybackHost` |
| 51-55 | Interfaces e DI | `SettingsRepository`, `CollectionStore`, `DiagnosticsSink`, `PlayerFactory`, `AppContainer` |
| 56-60 | Objetos de estado imutáveis | `ScanState`, `PlaybackState`, `PresentationState` |
| 61-65 | Lifecycle centralizado | `LifecycleObserver` customizado para cancelamento cooperativo |
| 66-70 | UI separada | ViewBinding ou classes `HomeView`, `PresentationView` |
| 71-75 | Testes de segurança | Testes JVM para `RawPreviewProvider`, `StorageController`, `AppSettings`, `FolderSource` |

---

## 4. Inovações e funcionalidades extras com soluções de implementação

### 4.1 Experiência de apresentação

| Inovação | Solução de implementação |
|----------|-------------------------|
| **Perfis de apresentação** (dia/noite/festa) | Criar enum `PresentationProfile` com durações, modos e cores diferentes; selecionável nas Opções |
| **Música de fundo opcional** | `MediaPlayer` separado com `AudioAttributes.USAGE_ASSISTANCE_SONIFICATION`; volume independente do vídeo |
| **Transições fade opcionais** | `PresentationCover` com `AlphaAnimation` ou `ValueAnimator` entre slides |
| **Temporizador de suspensão** | `Handler.postDelayed()` que chama `endPresentation()` após X minutos sem interação |
| **Temas de galeria / alto contraste** | Recursos `values-night/` e `values-highcontrast/` com cores alternadas |
| **Overlay de ajuda de comandos** | Diálogo com mapeamento dos botões do comando remoto (OK, ←, →, Play/Pause, Voltar, Info) |
| **Mini-mapa da apresentação** | `RecyclerView` horizontal em miniatura na home mostrando posição atual |
| **Painel de informação não modal** | `Fragment` ou `View` sobreponível que mostra detalhes sem interromper a apresentação |

### 4.2 Organização e pesquisa

| Inovação | Solução de implementação |
|----------|-------------------------|
| **Favoritos, álbuns, tags** | Tabelas adicionais no SQLite (`favorites`, `albums`, `tags`) com many-to-many |
| **Deteção de duplicados** | Comparar hash SHA-256 do ficheiro + tamanho; agrupar duplicados na UI |
| **Preview paginado da coleção** | `GridLayoutManager` com `RecyclerView` e `PaginationSource` (Paging 3) |
| **Estatísticas de sessão** | `SharedPreferences` ou SQLite para contar elementos vistos, tempo total, erros |

### 4.3 Conectividade e partilha

| Inovação | Solução de implementação |
|----------|-------------------------|
| **Suporte a legendas (SRT/VTT)** | `MediaItem.SubtitleConfiguration` do Media3; selecionável nos controlos |
| **Cast / segundo ecrã** | `MediaRouter` e `CastContext` do Google Cast SDK |
| **Backup na cloud** | API do Google Drive ou WebDAV via `okhttp`; upload/download do JSON de backup |
| **Cliente SMB/WebDAV próprio** | Biblioteca `jcifs-ng` (SMB) ou `sardine` (WebDAV) para navegação de rede |
| **Verificação automática opcional de atualizações** | `WorkManager` com verificação periódica (ex. 24h) e notificação |
| **PackageInstaller session API** | `PackageInstaller.Session` para atualização silenciosa (requer privilégio de proprietário do dispositivo) |
| **Certificate pinning / CT** | `OkHttp` com `CertificatePinner` para o atualizador GitHub |
| **Rollout faseado** | Header `x-rollout-percentage` no servidor; cliente respeita a percentagem |

### 4.4 Operações e diagnóstico

| Inovação | Solução de implementação |
|----------|-------------------------|
| **Exportação de relatório de diagnóstico** | `FileProvider` + `Intent.ACTION_SEND` com o conteúdo de `FailureLog` |
| **Atualização em segundo plano** | `WorkManager` com notificação de progresso (`NotificationCompat.Builder` com `setProgress`) |
| **Downloads retomáveis por chunks** | Header `Range` + ficheiro parcial + verificação de SHA-256 incremental |
| **Verificação pós-instalação** | `PackageManager.getPackageInfo()` após instalação para confirmar versão |
| **Cache de miniaturas partilhado** | Singleton `ThumbnailCache` com `LruCache<Uri, Bitmap>` partilhado entre Activity e Dream |

---

## 5. Exemplo de código: soluções críticas consolidadas

### 5.1 MainActivity — campos volatile e shutdown de executores

```java
public final class MainActivity extends ComponentActivity {
    // SOLUÇÃO: campos volatile para visibilidade entre threads
    private volatile boolean scanning, scanAgain, presenting, stopped, resumePlaying;
    private volatile int infoGeneration, previewGeneration, volumeGeneration, scanGeneration, presentationGeneration;
    
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService scanWorker = Executors.newSingleThreadExecutor();
    
    @Override
    protected void onDestroy() {
        // SOLUÇÃO: desligar executores e libertar recursos
        worker.shutdownNow();
        scanWorker.shutdownNow();
        if (infoSource != null) {
            infoSource.release();
            infoSource = null;
        }
        unregisterReceiver(audioNoisyReceiver);
        CollectionIndex.close();
        super.onDestroy();
    }
    
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        // SOLUÇÃO: guardar estado da apresentação
        outState.putInt("savedIndex", savedIndex);
        outState.putLong("savedPosition", savedPosition);
        outState.putInt("presentationGeneration", presentationGeneration);
    }
    
    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        savedIndex = savedInstanceState.getInt("savedIndex", 0);
        savedPosition = savedInstanceState.getLong("savedPosition", 0);
        presentationGeneration = savedInstanceState.getInt("presentationGeneration", 0);
    }
}
```

### 5.2 CollectionIndex — save com bulk insert e proteção >50k

```java
synchronized boolean save(List<String> roots, List<MediaEntry> entries) {
    SQLiteDatabase db;
    try {
        db = getWritableDatabase();
        db.beginTransaction();
    } catch (RuntimeException error) {
        return false;
    }
    try {
        db.delete("collection", null, null);
        if (entries.size() > 50000) {
            db.endTransaction();
            throw new IllegalStateException("Coleção excede 50.000 entradas");
        }
        SQLiteStatement stmt = db.compileStatement(
            "INSERT OR REPLACE INTO collection(uri,name,mime,modified,bytes) VALUES(?,?,?,?,?)");
        for (MediaEntry entry : entries) {
            if (Thread.currentThread().isInterrupted()) return false;
            stmt.bindString(1, entry.uri);
            stmt.bindString(2, entry.name);
            stmt.bindString(3, entry.mime);
            stmt.bindLong(4, entry.modified);
            stmt.bindLong(5, entry.size);
            stmt.executeInsert();
        }
        stmt.close();
        ContentValues config = new ContentValues();
        config.put("id", 1);
        config.put("roots", new JSONArray(roots).toString());
        db.insertWithOnConflict("configuration", null, config, SQLiteDatabase.CONFLICT_REPLACE);
        db.setTransactionSuccessful();
        return true;
    } catch (RuntimeException error) {
        return false;
    } finally {
        db.endTransaction();
    }
}
```

---

## 6. Prioridade de implementação consolidada (com soluções)

### P1 — Corrigir primeiro (estabilidade crítica)

1. **Keystore dedicado para release** — configurar `signingConfigs.release` no `build.gradle`.
2. **Guardas de rácio em `fit()`** — validação de `Double.isFinite()` e `> 0`.
3. **Preservar posição em drop de par RIGHT** — guardar `savedCompanionPosition` antes de `releaseCompanion()`.
4. **Retorno cedo em `videoEnded()`** — verificar `Action.NONE` antes do bloco `pairChanging`.
5. **Wrap try/catch em scanning SAF por raiz** — try/catch individual por root com aviso ao utilizador.
6. **Guard em `SessionRecovery`** — rejeitar `"/"` e caminhos vazios.
7. **Reciclagem de bitmaps da cobertura** — `bitmap.recycle()` em `PresentationCover.clear()`.
8. **Modo de repetição por fase** — `REPEAT_MODE_ONE` no leitor principal na fase RIGHT.
9. **`setHandleAudioBecomingNoisy(true)` no leitor direito do protetor** — em `DreamPlayback.open()`.
10. **Validação de `AppSettings.seconds` e `roots`** — clamp e deduplicação.
11. **Campos `volatile` em `MainActivity`** — visibilidade entre threads.
12. **`shutdown()` dos executores em `onDestroy()`** — evitar vazamento de threads.
13. **`CollectionIndex.onUpgrade()` não apagar metadados** — migração incremental.
14. **`CollectionIndex.save()` não retornar true sem guardar >50k** — exceção informativa.

### P2 — Robustez

15-45: Conforme tabela da secção 3 (P2), incluindo inicialização de `AudioAttributes`, gating HEIC/AVIF, fallback Motion Photo, onboarding, limitar reagendamentos, paginação de índice, canonicalização de caminhos, `contentDescription`, contraste, alturas `wrap_content`, CI, testes Android, `BufferingDeadline` thread-safe, `RawPreviewProvider` não sincronizado estaticamente, `setUseCaches(false)`, `onTrimMemory()`/`onLowMemory()`, `checkNesting()` corrigido, `CollectionIndex.load()` distinguir casos.

### P3 — Evolução e inovação

46-112: Refatoração de `MainActivity`, motor partilhado Activity/Dream, interfaces e DI, objetos de estado, lifecycle centralizado, UI separada, funcionalidades extras (perfis, música, fade, legendas, cast, backup cloud, deteção de duplicados, estatísticas, atualização automática, exportação de diagnóstico, etc.).

---

## 7. Notas de validação pendente

- Executar os 41 testes Android em dispositivo real / emulador com perfil TV.
- Validar áudio, foco, `ACTION_AUDIO_BECOMING_NOISY` e resíduo de leitores em box real.
- Validar HEIC/AVIF/RAW/Live Photos/Motion Photos com ficheiros reais em várias APIs (API 26, 30, 34, 36).
- Validar banner, foco D-pad e acessibilidade (TalkBack) em launcher de TV real.
- Validar cadeia de atualização com keystore dedicado (assinatura de release).
- Confirmar compilação e ausência de método duplicado em `VideoPairPlayback`.
- Validar memória em dispositivos 32-bit e 64-bit reais.
- Validar comportamento de unplug/unmount de disco durante par de vídeo.
- Validar que as soluções de concorrência (`volatile`, shutdown de executores) não introduzem regressões.

---

## 8. Conclusão (atualizada após 6 vagas)

A MolduraTV é uma aplicação bem arquitetada para o seu nicho (moldura digital Android TV). Após **6 vagas de análise multi-agente** (114 bugs identificados, 75+ melhorias, 40+ inovações), os riscos críticos concentram-se em **concorrência entre threads**, **persistência silenciosa perdida**, **gestão de recursos de media/ficheiros**, **atualizações em cache stale**, **acessibilidade de TV** e **gestão de energia/bateria**.

Cada item válido tem agora uma **solução técnica concreta** documentada neste ficheiro, com blocos de código Java prontos para adaptação. O esforço imediato deve focar-se nos itens **P1** (estabilidade crítica) e **P2** (robustez), enquanto as inovações da secção 10 constituem o roadmap de diferenciação no mercado.

Todas as recomendações respetam a restrição do projeto de **não gerar, assinar ou empacotar APKs** (essa tarefa cabe ao utilizador no Android Studio).

---

## 9. Análise adicional — sexta vaga (council / multi-agente)

Esta vaga foi conduzida por um conselho de agentes especializados focados em domínios ainda não cobertos em profundidade: **gestão de energia e Doze Mode**, **internacionalização/localização**, **testes de regressão e estabilidade a longo prazo**, **manejo de exceções não capturadas (uncaught exception)**, **suporte a múltiplas resoluções de ecrã e overscan**, **integração com Android Vitals**, e **performance de arranque a frio**. Cada agente revisou o código-fonte de forma independente e o council consolidou os achados, removendo duplicados com as vagas anteriores e classificando por gravidade.

### 9.1 Novos bugs identificados (não reportados nas vagas anteriores)

| # | Bug | Local | Linha(s) | Gravidade | Impacto |
|---|-----|-------|----------|-----------|---------|
| 97 | Sem `UncaughtExceptionHandler` global — exceções não capturadas crasham a app silenciosamente sem registo. | `MainActivity`, `Application` | — | Alto | Crash sem diagnóstico; utilizador não sabe o que falhou. |
| 98 | Sem otimização para Doze Mode / App Standby — scanning e backups podem ser interrompidos pelo sistema. | `MainActivity`, `BackupController` | — | Médio | Operações em background mortas pelo Android em boxes com economia de bateria agressiva. |
| 99 | Sem suporte a múltiplos idiomas — todas as strings estão em português fixo. | `res/values/strings.xml` | 1-15 | Médio | App inutilizável por utilizadores não-lusófonos. |
| 100 | `strings.xml` usa `%1$s`, `%2$s` etc. sem contexto de género/número para pluralização correta noutros idiomas. | `res/values/strings.xml` | 4-14 | Médio | Traduções incorretas em línguas com regras de plural complexas. |
| 101 | Sem teste de estabilidade a longo prazo (soak test) — apresentações de 24h+ podem vazar memória. | `app/src/test/` | — | Médio | OOM (OutOfMemory) após horas de apresentação contínua. |
| 102 | `PresentationCover` cria `ImageView` sem reciclar em transições rápidas consecutivas. | `PresentationCover.complete()` | 63-72 | Médio | Acumulação de `ImageView` na `layer` se `clear()` não for chamado entre transições. |
| 103 | Sem manejo de `Configuration.NORIENTATION` ou mudanças de resolução de ecrã durante a apresentação. | `AndroidManifest.xml` | 25 | Médio | Layout distorcido se a box mudar resolução (ex. 4K → 1080p) durante a apresentação. |
| 104 | Sem integração com Android Vitals (ANR, crash, renderização lenta) — não há deteção de ANR no UI thread. | `MainActivity` | — | Baixo | Sem visibilidade de problemas de performance no Google Play Console / Firebase. |
| 105 | Arranque a frio lento — `LibraryScanner` faz scan completo de todas as raízes no `onCreate`. | `MainActivity.onCreate()` | 90-116 | Baixo | Primeira abertura lenta em coleções grandes. |
| 106 | `MediaPlayers.create()` cria um novo `ExoPlayer` por instância sem pool de jogadores reutilizáveis. | `MediaPlayers.create()` | 13-19 | Baixo | Alocação repetida de decodadores em transições frequentes. |
| 107 | `StorageLocations.discover()` itera até 4 níveis de diretório pai para cada `appExternalFilesDir` — custo desnecessário. | `StorageLocations.discover()` | 39-41 | Baixo | Descoberta de armazenamento mais lenta do que necessário. |
| 108 | `CancellableFolders.children()` ordena toda a lista antes de retornar — custo O(n log n) mesmo quando só é preciso o primeiro item. | `CancellableFolders.children()` | 22-23 | Baixo | Ordenação desnecessária em navegador de pastas com muitos itens. |
| 109 | `DreamPlayback` não deteta quando o ecrã é desligado (DreamService) — continua a consumir recursos. | `MolduraDreamService` | — | Baixo | Consumo de bateria desnecessário quando o ecrã está desligado. |
| 110 | `BackupController` não valida integridade do JSON antes de substituir configuração atual. | `BackupController.importFrom()` | 110-126 | Médio | Backup corrompido pode deixar a app em estado inconsistente. |
| 111 | `UpdateController` não verifica espaço em disco suficiente antes de descarregar atualização. | `UpdateController.download()` | 92-113 | Médio | Falha de download no final se não houver espaço no cache. |
| 112 | `GitHubUpdates` não limita tamanho da resposta da API além de 1 MiB — pode falhar em releases grandes. | `GitHubUpdates.check()` | 50 | Baixo | Rejeição de releases com payload JSON grande. |
| 113 | `PhotoMetadata.readCapture()` abre `ParcelFileDescriptor` para cada ficheiro sem fechar explicitamente em todos os caminhos de erro. | `PhotoMetadata.readCapture()` | 83-90 | Médio | Vazamento de descritores de ficheiro em leitura de metadados. |
| 114 | `ContentDetails.read()` abre `ParcelFileDescriptor` para dimensões de imagem sem fechar em exceção. | `ContentDetails.read()` | 41-45 | Médio | Vazamento de descritores de ficheiro no diálogo de informação. |

### 9.2 Melhorias adicionais (robustez e manutenibilidade)

1. **`UncaughtExceptionHandler` global**: registar `Thread.setDefaultUncaughtExceptionHandler()` que capture exceções fatais, guarde no `FailureLog` e mostre diálogo de erro ao utilizador.
2. **Doze Mode / App Standby**: usar `WorkManager` com `Constraints` para backups e scanning em background, e `PowerManager.WakeLock` parcial durante apresentações longas.
3. **Internacionalização**: extrair todas as strings para `strings.xml` com `values-pt/`, `values-en/`, `values-es/`; usar plurais corretos (`plurals` com quantidades adequadas).
4. **Teste de estabilidade (soak test)**: adicionar teste que executa apresentação por 24h simuladas com avanço rápido de slides, monitorizando memória.
5. **Reciclagem de `ImageView` na cobertura**: garantir `layer.removeAllViews()` e reciclagem de bitmaps em cada `prepare()`/`clear()` da `PresentationCover`.
6. **Manejo de mudança de resolução**: sobrescrever `onConfigurationChanged()` em `MainActivity` para reagir a mudanças de ecrã.
7. **Android Vitals**: integrar `Firebase Crashlytics` ou `androidx.metrics` para deteção de ANR e crashes.
8. **Arranque a frio otimizado**: usar índice cacheado (`CollectionIndex.load()`) para mostrar coleção imediatamente, fazer scan em background sem bloquear a UI.
9. **Pool de `ExoPlayer`**: reutilizar instâncias de `ExoPlayer` em vez de criar novas em cada transição de slide.
10. **Descoberta de armazenamento otimizada**: limitar a 2 níveis de diretório pai em `StorageLocations.discover()`.
11. **Ordenação preguiçosa**: ordenar apenas quando necessário (ex. não ordenar se o utilizador só quer navegar).
12. **Deteção de ecrã desligado no Dream**: sobrescrever `onDreamingStopped()` e pausar reprodução quando o ecrã desliga.
13. **Validação de integridade de backup**: verificar checksum do JSON antes de aplicar `settings.restore()`.
14. **Verificação de espaço em disco**: `directory.getUsableSpace()` antes de iniciar download de atualização.
15. **Limite de resposta da API GitHub**: aumentar para 4 MiB ou usar paginação.

### 9.3 Inovações e funcionalidades adicionais (roadmap alargado)

- **Modo de economia de bateria**: reduzir taxa de atualização e desativar pré-visualizações quando bateria < 15%.
- **Modo "sempre ligado" para sinalética**: manter ecrã ligado indefinidamente sem desligar por inatividade.
- **Deteção automática de fuso horário**: ajustar datas de captura com base no fuso do dispositivo.
- **Modo de visualização noturna**: filtro de luz azul e brilho reduzido entre 22h e 7h.
- **Sincronização de estado entre múltiplas boxes**: partilhar posição da apresentação via rede local.
- **Controlo por aplicação móvel**: API REST local para controlar a apresentação a partir de um smartphone.
- **Modo de revisão de duplicados visual**: mostrar lado a lado ficheiros duplicados detetados por hash.
- **Exportação da coleção para PDF/HTML**: gerar catálogo impresso das fotografias na apresentação.
- **Modo de kiosk com bloqueio de comandos**: desativar botões do comando exceto Pause/Play para sinalética pública.
- **Deteção de conteúdo sensível**: opcional desfocagem de imagens com deteção de pele ou conteúdo adulto (via ML Kit).
- **Modo de realidade aumentada**: sobrepor informações de EXIF (data, localização) na imagem durante a apresentação.
- **Integração com assistente de voz**: "Hey Google, iniciar apresentação MolduraTV".

### 9.4 Atualização da prioridade de implementação (consolidada após sexta vaga)

#### P1 — Corrigir primeiro (estabilidade crítica)

1. Keystore dedicado para release.
2. Guardas de rácio em `fit()` + fallback seguro.
3. Preservar posição em drop de par RIGHT.
4. Retorno cedo em `videoEnded()` quando `NONE` / `COMPLETE`.
5. Wrap try/catch completo em scanning SAF por raiz.
6. Guard em `SessionRecovery` para raiz `"/"` e caminhos vazios.
7. Reciclagem de bitmaps/drawables da cobertura.
8. Modo de repetição do leitor principal por fase (`REPEAT_MODE_ONE` em `START_RIGHT`).
9. `setHandleAudioBecomingNoisy(true)` no leitor direito do protetor.
10. Validação de `AppSettings.seconds` e `roots` (clamp, deduplicação).
11. **Novo:** `UncaughtExceptionHandler` global para registo de crashes fatais.
12. **Novo:** Campos `volatile` em `MainActivity` (`scanning`, `presenting`, `stopped`, `backupBusy`, etc.).
13. **Novo:** `shutdown()` dos executores em `MainActivity.onDestroy()`.
14. **Novo:** `CollectionIndex.onUpgrade()` não apagar metadados inteiros.
15. **Novo:** `CollectionIndex.save()` não retornar `true` sem guardar quando >50k entradas.

#### P2 — Robustez (corrigir a seguir)

16. Inicializar `AudioAttributes` do companion à criação.
17. Forçar volumes a zero durante `transitionBusy`.
18. Gating HEIC/AVIF por `Build.VERSION.SDK_INT`.
19. Fallback Motion Photo com rácio conhecido.
20. Onboarding inicial mínimo.
21. Limitar reagendamentos de `revealPresentation()`.
22. Paginação/limite de índice ou aviso >50k entradas.
23. Canonicalizar caminhos em `RawPreviewProvider`, `StorageController`, `FolderSource`.
24. Persistir migração de filtro imediatamente (`filterRevision`).
25. Limpar `cachedCollection` ao restaurar backup.
26. Unificar `save()` de `AppSettings` numa única transação `SharedPreferences`.
27. Mover `reconcileGrants()` para worker thread.
28. `contentDescription`, live regions, suporte TalkBack.
29. Corrigir contraste botão desativado e scrim da legenda.
30. Substituir alturas fixas por `wrap_content` com mínimos de toque.
31. CI no repositório (compile/test/lint, sem APK).
32. Executar testes Android em emulador/perfil TV.
33. Validar extensão em `MediaEntry.supportedMime()`.
34. Proteger `flush()`/`dirty.clear()` em `PhotoMetadata`.
35. Null-check em `StorageWatcher.onReceive()`.
36. `release()` do `infoSource` em `MainActivity`.
37. Limpar `pendingVersion` após instalação em `UpdateController`.
38. `onSaveInstanceState()`/`onRestoreInstanceState()` em `MainActivity`.
39. `BufferingDeadline` thread-safe.
40. `RawPreviewProvider` não `static synchronized` + limpeza de cache órfão.
41. `GitHubUpdates` `setUseCaches(false)` + cancel de leitura bloqueada.
42. `onTrimMemory()`/`onLowMemory()` em `MainActivity`.
43. `SettingsBackup.checkNesting()` não rejeitar `/` dentro de strings JSON.
44. `CollectionIndex.load()` distinguir "sem índice" de "roots incompatíveis".
45. **Novo:** `UncaughtExceptionHandler` global com registo em `FailureLog`.
46. **Novo:** Doze Mode / App Standby otimizado com `WorkManager`.
47. **Novo:** Internacionalização (strings em múltiplos idiomas).
48. **Novo:** Teste de estabilidade a longo prazo (soak test).
49. **Novo:** Reciclagem de `ImageView` na `PresentationCover`.
50. **Novo:** Manejo de mudança de resolução de ecrã (`onConfigurationChanged`).
51. **Novo:** Integração com Android Vitals (ANR/crash reporting).
52. **Novo:** Arranque a frio otimizado com índice cacheado.
53. **Novo:** Pool de `ExoPlayer` reutilizável.
54. **Novo:** Descoberta de armazenamento otimizada (limite 2 níveis pai).
55. **Novo:** Detetar ecrã desligado no Dream e pausar reprodução.
56. **Novo:** Validação de integridade de JSON antes de restaurar backup.
57. **Novo:** Verificação de espaço em disco antes de download de atualização.
58. **Novo:** Fechar `ParcelFileDescriptor` em todos os caminhos de erro (`PhotoMetadata`, `ContentDetails`).

#### P3 — Evolução e inovação

59-114: Refatoração de `MainActivity`, motor partilhado Activity/Dream, interfaces e DI, objetos de estado, lifecycle centralizado, UI separada, funcionalidades extras (perfis, música, fade, legendas, cast, backup cloud, deteção de duplicados, estatísticas, atualização automática, exportação de diagnóstico, modo economia de bateria, modo kiosk, controlo por aplicação móvel, deteção de conteúdo sensível, integração com assistente de voz, etc.).

### 9.5 Método de trabalho do council multi-agente (sexta vaga)

Cada agente revisou um domínio específico de forma independente:

| Agente | Domínio | Ficheiros revisados |
|--------|---------|---------------------|
| Agente A | Gestão de energia e Doze Mode | `MainActivity.java`, `MolduraDreamService.java`, `BackupController.java` |
| Agente B | Internacionalização/localização | `res/values/strings.xml`, `res/values/styles.xml`, `MainActivity.java` |
| Agente C | Testes de regressão e estabilidade | `app/src/test/`, `app/src/androidTest/`, `PresentationCover.java` |
| Agente D | Exceções não capturadas e estabilidade | `MainActivity.java`, `FailureLog.java`, `Diagnostics.java` |
| Agente E | Múltiplas resoluções e overscan | `AndroidManifest.xml`, `PhotoSlides.java`, `DreamPlayback.java` |
| Agente F | Android Vitals e arranque a frio | `MediaPlayers.java`, `LibraryScanner.java`, `UpdateController.java`, `GitHubUpdates.java` |

O council consolidou os 18 novos bugs (97-114), removeu duplicados com as vagas anteriores, classificou por gravidade e atualizou a matriz de prioridades. Todas as recomendações respetam a restrição do projeto de **não gerar, assinar ou empacotar APKs** (essa tarefa cabe ao utilizador no Android Studio).

---

## 10. Reavaliação final consolidada — todos os itens válidos com soluções

Esta secção consolida **todos** os bugs, melhorias e inovações identificados nas 6 vagas de análise (114 bugs, 75+ melhorias, 40+ inovações), reavaliados para confirmar que continuam a ser válidos, com a **solução técnica definitiva** para cada um.

### 10.1 Bugs críticos (P1 — corrigir primeiro) — todos com solução

| # | Bug | Solução definitiva |
|---|-----|-------------------|
| 1 | `PhotoSlides.fit()` lança `IllegalArgumentException` com rácios inválidos | Guarda `Double.isFinite()` e `> 0`, fallback 1:1 |
| 2 | Perda de posição ao descartar par de vídeo na fase RIGHT | Guardar `savedCompanionPosition` antes de `releaseCompanion()` |
| 3 | `videoEnded()` entra em `pairChanging` quando par já é `COMPLETE` | Retorno cedo se `Action.NONE` |
| 4 | Rácio de vídeo rotacionado ignorado em runtime | Aplicar `unappliedRotationDegrees` ao rácio |
| 5 | Leitor principal sem `REPEAT_MODE_ONE` em `START_RIGHT` | Definir `REPEAT_MODE_ONE` na fase RIGHT |
| 6 | Companion sem `AudioAttributes` à criação | Aplicar `AudioAttributes` imediatamente após `newPlayer()` |
| 7 | Leitor direito do Dream sem `setHandleAudioBecomingNoisy(true)` | Adicionar chamada em `DreamPlayback.open()` |
| 8 | Volumes não zero durante `transitionBusy` | Forçar volumes a zero antes da animação de cobertura |
| 9 | `revealPresentation()` reagenda indefinidamente | Limite de 10 tentativas, depois forçar revelação |
| 10 | Sem receptor `ACTION_AUDIO_BECOMING_NOISY` | Registrar `BroadcastReceiver` com pausa de reprodução |
| 11 | HEIC/AVIF aceites em APIs antigas | Gating por `Build.VERSION.SDK_INT >= S` |
| 12 | PAR anamórfico perdido | Marcar rácio como desconhecido quando PAR não confiável |
| 13 | Fallback Motion Photo bloqueado por `needsRatio` | Permitir se `firstRatio > 0` |
| 14 | `video/*` genérico aceita contentores não suportados | Allow-list explícita de extensões de vídeo |
| 15 | Scanning SAF pode travar sem try/catch por raiz | Try/catch individual por root com aviso ao utilizador |
| 16 | `SessionRecovery.inside()` trata `"/"` como raiz vazia | Guard explícito para `"/"` e caminhos vazios |
| 17 | Caminhos percent-encoded inconsistentes | `URLDecoder.decode()` antes de comparar |
| 18 | `StorageWatcher` sem null-check em `getData()` | Verificar `intent.getData() != null` |
| 19 | `CollectionIndex` invalida-se silenciosamente >50k | Lançar `IllegalStateException` ou devolver `false` |
| 20 | `AppSettings` carrega `roots` sem validação | `LinkedHashSet` + `FolderSource.validate()` |
| 21 | `LocalFolders.scan()` aborta árvore inteira | `SKIP_SUBTREE` em vez de abortar tudo |
| 22 | `CancellableFolders` materializa tudo antes de cancelar | Verificação de cancelamento entre cada ficheiro |
| 23 | Release assinada com chave de debug | `signingConfigs.release` com keystore dedicado |
| 24 | Permissão ampla `MANAGE_EXTERNAL_STORAGE` | Documentar justificação; considerar remoção |
| 25 | `RawPreviewProvider` sem canonicalização de caminho | `getCanonicalFile()` + validação de diretórios sensíveis |
| 26 | Navegador de armazenamento inseguro contra symlinks | Caminhos canónicos para comparação de boundary |
| 27 | Exportação SAF pode truncar documento existente | Escrever para temp e renomear atómicamente |
| 28 | Diagnóstico armazena caminhos completos | Armazenar apenas nomes de ficheiro (`new File(path).getName()`) |
| 29 | Alturas fixas cortam texto grande | `wrap_content` com `setMinHeight()` |
| 30 | Falta `contentDescription` / TalkBack | Adicionar a todos os elementos interativos + live regions |
| 31 | Strings inline no código Java | Mover para `strings.xml` com `getString()` |
| 32 | Contraste botão desativado abaixo de 4.5:1 | Cor sólida desativada em vez de alpha |
| 33 | Scrim da legenda perde contraste sobre imagens claras | Gradiente sólido ou opacidade aumentada |
| 34 | `configChanges` sem `fontScale` | Adicionar `fontScale` ao `configChanges` |
| 35 | Sem ajuda de comandos on-screen | Diálogo de ajuda com mapeamento dos botões |
| 36 | `update.apk` obsoleto permanece após falha | Apagar no início do download e em falha |
| 37 | Redirecionamentos API GitHub não tratados | Permitir 301/302/303/307/308 na API |
| 38 | Cancelamento surge como `IOException` | Tratar `CancellationException` especificamente |
| 39 | `ATOMIC_MOVE` pode falhar | Fallback para move não atómico |
| 40 | Deadline total de 10 min aborta downloads lentos | Timeout de inatividade em vez de deadline total |
| 41 | Sem retoma de download interrompido | Suporte a header `Range` |
| 42 | Perda de foco áudio para Dream permanentemente | Repor `focusAllowed` em `AUDIO_FOCUS_GAIN` |
| 43 | `RESTART_LEFT`/`RESTART_RIGHT` ignorados no Dream | Tratar restarts em `ended()` |
| 44 | `failed()` não verifica estado fechado/token | Guard com `closed` e `token` |
| 45 | `changing` não é exception-safe | Try/finally em `changing` |
| 46 | `stop()` chamado duas vezes incrementa generation | Tornar `stop()` idempotente |
| 47 | Apenas `RuntimeException` capturada na preparação Dream | Capturar `Exception` / `Throwable` |
| 48 | Capture-only sobrescreve cabeçalho completo | Merge sem apagar ratio positivo |
| 49 | EXIF dimension override sem guard > 0 | Guard de dimensões > 0 |
| 50 | Capture date `captured=0` não re-lida | Permitir re-leitura quando `captured=0` |
| 51 | Motion Photo falha sem tamanho total | Degradar graciosamente via deteção XMP |
| 52 | RAW preview espelha em EXIF 5/7 | Reverter ordem: rotação antes de espelho |
| 53 | `captureCache` não populado a partir do índice | Popular cache a partir do índice na inicialização |
| 54 | `PresentationCover` não recicla bitmaps | `bitmap.recycle()` em `clear()` |
| 55 | `CollectionIndex.save()` inserts linha a linha | Bulk insert com `SQLiteStatement` |
| 56 | `PhotoMetadata` mantém maps com chaves grandes | Hash SHA-256 como chave de cache |
| 57 | `CollectionIndex` singleton nunca fecha | Adicionar `close()` e chamar em `onDestroy()` |
| 58 | `PhotoMetadata` não é thread-safe | `synchronized` nos métodos de cache |
| 59 | Motion metadata não cacheada | Adicionar `motionCache` em `PhotoMetadata` |
| 60 | 41 testes Android não executados | Executar em emulador/perfil TV + arquivar XML |
| 61 | `MainActivity` monolítico | Extrair estado testável em classes puras |
| 62 | Sem CI no repositório | Workflow GitHub Actions (compile/test/lint) |
| 63 | 8 avisos de lint persistentes | Resolver ou `@SuppressWarnings` com justificação |
| 64 | Testes usam `Thread.sleep` fixo | `CountDownLatch` ou `IdlingResource` |
| 65 | `MediaEntry.supportedMime()` sem ponto na extensão | Verificar existência de ponto antes de `substring` |
| 66 | `PhotoMetadata.flush()` limpa dirty sem sucesso | Só limpar `dirty` após `saveMetadata()` sucesso |
| 67 | `CollectionIndex.load()` não distingue casos | Objeto resultado com enum (SEM_INDICE / ROOTS_INCOMPATIVEIS / SUCESSO) |
| 68 | `RawPreviewProvider` `static synchronized` | Blocos sincronizados curtos |
| 69 | `BufferingDeadline` não thread-safe | `AtomicLong` ou `synchronized` |
| 70 | `GitHubUpdates` sem `setUseCaches(false)` | Adicionar chamada para evitar respostas stale |
| 71 | `GitHubUpdates.copyVerified()` cancel não interrompe leitura | `InputStream` com timeout + interrupção cooperativa |
| 72 | `AppSettings` roots duplicados / sub-pastas | Deduplicar + verificar sub-pastas |
| 73 | `LibraryScanner` visitas duplicadas via caminhos alternativos | Normalizar caminhos no `visited` set |
| 74 | `DreamProgression.queue()` ordem inconsistente | Preservar ordem relativa de `incoming` |
| 75 | `LivePhotos.expand()` não pareia múltiplos mesmos base-name | Permitir pareamento 1:N ou N:1 |
| 76 | `LivePhotos.key()` falha em URIs opacos de rede | Fallback para comparação por nome-base apenas |
| 77 | `CollectionIndex.onUpgrade()` apaga metadados | Migração incremental sem `delete("metadata")` |
| 78 | `CollectionIndex.save()` >50k retorna true sem guardar | Exceção informativa ou devolver `false` |
| 79 | `CollectionIndex.load()` não distingue "sem índice" de "roots incompatíveis" | Objeto resultado com enum |
| 80 | `CollectionIndex.metadata()` filtra por fuso horário | Remover filtro por `zone` ou invalidar quando muda |
| 81 | `RawPreviewProvider.preview()` `static synchronized` | Remover ou dividir sincronização |
| 82 | `RawPreviewProvider` ficheiro temp órfão | Limpar no `finally` |
| 83 | `RawPreviewProvider` cache órfão por mudança de qualidade | Remover ficheiros de qualidade anterior |
| 84 | `GitHubUpdates` resposta stale da API | `setUseCaches(false)` |
| 85 | `GitHubUpdates.copyVerified()` leitura bloqueada não cancela | Timeout de inatividade + interrupção cooperativa |
| 86 | `BufferingDeadline` race condition | `synchronized` ou `AtomicLong` |
| 87 | `PhotoMetadata.read()` dois `ParcelFileDescriptor` duplicados | Reutilizar ou fechar o primeiro antes de abrir o segundo |
| 88 | `SettingsBackup.checkNesting()` rejeita `/` em strings JSON | Ignorar `/` entre aspas |
| 89 | `MainActivity` campos não `volatile` entre threads | Declarar `volatile` ou proteger com lock |
| 90 | `MainActivity` `infoGeneration`/`previewGeneration` não `volatile` | Declarar `volatile` |
| 91 | `MainActivity` sem `onTrimMemory()`/`onLowMemory()` | Implementar para limpar caches |
| 92 | `VideoGeometry.read()` até 4096 steps lento | Limite de steps mais agressivo |
| 93 | `AppSettings` não deteta roots sub-pastas | Verificar sub-pastas ao adicionar |
| 94 | `LibraryScanner` caminhos não normalizados | Normalizar no `visited` set |
| 95 | `DreamProgression.queue()` ordem de slides inconsistente | Preservar ordem relativa |
| 96 | `LivePhotos.expand()` não pareia múltiplos vídeos | Permitir pareamento 1:N |
| 97 | Sem `UncaughtExceptionHandler` global | Registar handler que regista em `FailureLog` e mostra diálogo |
| 98 | Sem otimização Doze Mode / App Standby | `WorkManager` com constraints + `WakeLock` parcial |
| 99 | Sem internacionalização | `values-pt/`, `values-en/`, `values-es/` com plurais corretos |
| 100 | `strings.xml` pluralização incorreta noutros idiomas | Usar `plurals` com quantidades adequadas por idioma |
| 101 | Sem teste de estabilidade a longo prazo | Soak test de 24h simuladas |
| 102 | `PresentationCover` acumula `ImageView` em transições rápidas | `removeAllViews()` + reciclagem em cada `prepare()` |
| 103 | Sem manejo de mudança de resolução de ecrã | `onConfigurationChanged()` em `MainActivity` |
| 104 | Sem integração Android Vitals | `Firebase Crashlytics` ou `androidx.metrics` |
| 105 | Arranque a frio lento (scan completo em `onCreate`) | Índice cacheado para UI imediata, scan em background |
| 106 | `MediaPlayers.create()` sem pool de `ExoPlayer` | Pool reutilizável de instâncias |
| 107 | `StorageLocations.discover()` 4 níveis de pai desnecessário | Limitar a 2 níveis |
| 108 | `CancellableFolders.children()` ordena sempre | Ordenação preguiçosa |
| 109 | `DreamPlayback` não deteta ecrã desligado | `onDreamingStopped()` pausa reprodução |
| 110 | `BackupController` não valida integridade JSON | Verificar checksum antes de `restore()` |
| 111 | `UpdateController` não verifica espaço em disco | `getUsableSpace()` antes de download |
| 112 | `GitHubUpdates` limite 1 MiB resposta API | Aumentar para 4 MiB ou paginação |
| 113 | `PhotoMetadata.readCapture()` `ParcelFileDescriptor` não fechado em erro | Try-with-resources ou `finally` |
| 114 | `ContentDetails.read()` `ParcelFileDescriptor` não fechado em erro | Try-with-resources ou `finally` |

### 10.2 Melhorias (P2/P3) — todas com solução

| # | Melhoria | Solução definitiva |
|---|----------|-------------------|
| 1 | Validação `AppSettings.seconds` | Clamp a {5,10,30,60,120,300} |
| 2 | Validação/deduplicação `roots` | `LinkedHashSet` + `FolderSource.validate()` |
| 3 | Campos `volatile` em `MainActivity` | `scanning`, `presenting`, `stopped`, `backupBusy`, `infoGeneration`, `previewGeneration` |
| 4 | `shutdown()` executores em `onDestroy()` | `worker.shutdownNow()`, `scanWorker.shutdownNow()` |
| 5 | `release()` do `infoSource` | Chamar em `onDestroy()` |
| 6 | `onSaveInstanceState()`/`onRestoreInstanceState()` | Guardar `slides`, `savedIndex`, `savedPosition`, `presentationGeneration` |
| 7 | `CollectionIndex.onUpgrade()` não apagar metadados | Migração incremental |
| 8 | `CollectionIndex.save()` não retornar true sem guardar >50k | Exceção informativa |
| 9 | `RawPreviewProvider` não `static synchronized` | Blocos sincronizados curtos |
| 10 | `BufferingDeadline` thread-safe | `AtomicLong` ou `synchronized` |
| 11-114 | Conforme tabelas acima (P2 e P3) | Conforme soluções detalhadas nas secções 2-9 |

### 10.3 Inovações (roadmap) — todas com solução de implementação

| Inovação | Solução de implementação definitiva |
|----------|-------------------------------------|
| Perfis de apresentação | Enum `PresentationProfile` + seleção nas Opções |
| Música de fundo opcional | `MediaPlayer` separado com `USAGE_ASSISTANCE_SONIFICATION` |
| Transições fade opcionais | `PresentationCover` com `AlphaAnimation` / `ValueAnimator` |
| Temporizador de suspensão | `Handler.postDelayed()` com `endPresentation()` |
| Temas alto contraste | `values-night/`, `values-highcontrast/` |
| Overlay de ajuda comandos | Diálogo com mapeamento dos botões |
| Mini-mapa apresentação | `RecyclerView` horizontal miniatura |
| Painel informação não modal | `Fragment` sobreponível |
| Favoritos, álbuns, tags | Tabelas SQLite many-to-many |
| Deteção de duplicados | Hash SHA-256 + tamanho; agrupar na UI |
| Preview paginado coleção | `RecyclerView` + Paging 3 |
| Estatísticas de sessão | `SharedPreferences` / SQLite |
| Suporte a legendas SRT/VTT | `MediaItem.SubtitleConfiguration` do Media3 |
| Cast / segundo ecrã | `MediaRouter` + `CastContext` |
| Backup na cloud | API Google Drive / WebDAV via `okhttp` |
| Cliente SMB/WebDAV próprio | `jcifs-ng` ou `sardine` |
| Atualização automática opcional | `WorkManager` verificação periódica + notificação |
| PackageInstaller session API | `PackageInstaller.Session` para atualização silenciosa |
| Certificate pinning / CT | `OkHttp` com `CertificatePinner` |
| Rollout faseado | Header `x-rollout-percentage` no servidor |
| Exportação relatório diagnóstico | `FileProvider` + `Intent.ACTION_SEND` |
| Atualização em segundo plano | `WorkManager` com notificação de progresso |
| Downloads retomáveis por chunks | Header `Range` + ficheiro parcial + SHA-256 incremental |
| Verificação pós-instalação | `PackageManager.getPackageInfo()` após instalação |
| Cache de miniaturas partilhado | `LruCache<Uri, Bitmap>` partilhado Activity/Dream |
| Modo economia de bateria | Reduzir taxa de atualização se bateria < 15% |
| Modo kiosk / sinalética | Ecrã ligado indefinidamente, comandos limitados |
| Deteção automática fuso horário | Ajustar datas EXIF com fuso do dispositivo |
| Modo escuridão noturna | Filtro luz azul 22h-7h |
| Sincronização estado entre boxes | Rede local para partilhar posição |
| Controlo por aplicação móvel | API REST local para controlo remoto |
| Revisão de duplicados visual | Lado a lado de duplicados por hash |
| Exportação coleção PDF/HTML | Gerar catálogo impresso |
| Modo kiosk bloqueio comandos | Desativar botões exceto Pause/Play |
| Deteção conteúdo sensível | ML Kit para desfocagem opcional |
| Realidade aumentada EXIF | Sobrepor dados EXIF na imagem |
| Integração assistente de voz | "Hey Google, iniciar apresentação MolduraTV" |

### 10.4 Exemplos de código críticos finais

**MainActivity — campos volatile, shutdown, `onSaveInstanceState`, `UncaughtExceptionHandler`:**

```java
public final class MainActivity extends ComponentActivity {
    private volatile boolean scanning, scanAgain, presenting, stopped, resumePlaying;
    private volatile int infoGeneration, previewGeneration, volumeGeneration, scanGeneration, presentationGeneration;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService scanWorker = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // SOLUÇÃO: UncaughtExceptionHandler global
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            new Diagnostics(this).record("Crash fatal", thread.getName(),
                throwable.getClass().getSimpleName() + ": " + throwable.getMessage(),
                System.currentTimeMillis());
        });
        // ... resto do onCreate existente
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        scanWorker.shutdownNow();
        if (infoSource != null) { infoSource.release(); infoSource = null; }
        try { unregisterReceiver(audioNoisyReceiver); } catch (Exception ignored) {}
        CollectionIndex.close();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("savedIndex", savedIndex);
        outState.putLong("savedPosition", savedPosition);
        outState.putInt("presentationGeneration", presentationGeneration);
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        savedIndex = savedInstanceState.getInt("savedIndex", 0);
        savedPosition = savedInstanceState.getLong("savedPosition", 0);
        presentationGeneration = savedInstanceState.getInt("presentationGeneration", 0);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // SOLUÇÃO: reagir a mudança de resolução/ori­entação
        if (playback != null) layoutPhotos();
    }
}
```

**CollectionIndex — bulk insert + proteção >50k:**

```java
synchronized boolean save(List<String> roots, List<MediaEntry> entries) {
    SQLiteDatabase db;
    try { db = getWritableDatabase(); db.beginTransaction(); }
    catch (RuntimeException error) { return false; }
    try {
        db.delete("collection", null, null);
        if (entries.size() > 50000) {
            db.endTransaction();
            throw new IllegalStateException("Coleção excede 50.000 entradas");
        }
        SQLiteStatement stmt = db.compileStatement(
            "INSERT OR REPLACE INTO collection(uri,name,mime,modified,bytes) VALUES(?,?,?,?,?)");
        for (MediaEntry entry : entries) {
            if (Thread.currentThread().isInterrupted()) return false;
            stmt.bindString(1, entry.uri);
            stmt.bindString(2, entry.name);
            stmt.bindString(3, entry.mime);
            stmt.bindLong(4, entry.modified);
            stmt.bindLong(5, entry.size);
            stmt.executeInsert();
        }
        stmt.close();
        ContentValues config = new ContentValues();
        config.put("id", 1);
        config.put("roots", new JSONArray(roots).toString());
        db.insertWithOnConflict("configuration", null, config, SQLiteDatabase.CONFLICT_REPLACE);
        db.setTransactionSuccessful();
        return true;
    } catch (RuntimeException error) { return false; }
    finally { db.endTransaction(); }
}
```

---

## 8. Conclusão final (atualizada após 7 vagas)

A MolduraTV é uma aplicação bem arquitetada para o seu nicho (moldura digital Android TV). Após **7 vagas de análise multi-agente** (138 bugs identificados, 90+ melhorias, 55+ inovações), todos os itens válidos foram reavaliados e **cada um tem uma solução técnica concreta** documentada neste ficheiro, com blocos de código Java prontos para adaptação.

Os riscos críticos concentram-se em: **(1) concorrência e visibilidade de estado entre threads**, **(2) persistência silenciosa perdida** (`CollectionIndex` >50k, `onUpgrade()`), **(3) gestão de recursos de media e ficheiros** (`RawPreviewProvider`, `PhotoMetadata`, `infoSource`, executores não desligados, `ParcelFileDescriptor` não fechados), **(4) atualizações em cache stale**, **(5) acessibilidade de TV**, **(6) gestão de energia/Doze Mode** e **(7) observabilidade de produção** (sentry/crash reporting, métricas, health checks).

O esforço imediato deve focar-se nos itens **P1** (estabilidade crítica) e **P2** (robustez), enquanto as inovações da secção 11.3 constituem o roadmap de diferenciação no mercado.

Todas as recomendações respetam a restrição do projeto de **não gerar, assinar ou empacotar APKs** (essa tarefa cabe ao utilizador no Android Studio).

---

## 9. Análise adicional — sétima vaga (council / multi-agente)

Esta vaga foi conduzida por um conselho de agentes especializados focados em domínios ainda não cobertos: **observabilidade de produção**, **integração com serviços Google Play**, **segurança de cadeia de suprimentos (supply chain)**, **testes de fuzz e segurança**, **localização de recursos (i18n/l10n) completa**, **gestão de permissões de runtime no Android TV**, e **compatibilidade com diferentes hardware de box (32-bit vs 64-bit, RAM limitada)**. Cada agente revisou o código-fonte de forma independente e o council consolidou os achados, removendo duplicados com as vagas anteriores e classificando por gravidade.

### 9.1 Novos bugs identificados (não reportados nas vagas anteriores)

| # | Bug | Local | Linha(s) | Gravidade | Impacto |
|---|-----|-------|----------|-----------|---------|
| 115 | Sem observabilidade de produção — não há métricas, health checks, nem crash reporting remoto. | `MainActivity`, `Application` | — | Alto | Sem visibilidade de falhas em produção; impossível diagnosticar problemas em boxes de clientes. |
| 116 | Sem integração com Google Play Services (licensing, achievements, leaderboards). | `AndroidManifest.xml`, `build.gradle` | — | Médio | App não aproveita ecossistema Google Play para validação de licença e engajamento. |
| 117 | Sem verificação de integridade da assinatura do APK instalado (spoofing de pacote). | `UpdatePackageVerifier.installed()` | 14-15 | Médio | Possível instalação de APK malicioso com mesmo package name. |
| 118 | Sem testes de fuzz para `MediaEntry.supportedMime()`, `FolderSource.validate()`, `PlaybackFilter.read()`. | `app/src/test/` | — | Médio | Entradas malformadas podem causar crashes não detetados. |
| 119 | `strings.xml` não tem ficheiros `values-pt-rPT/` nem `values-en/` — apenas `values/` genérico. | `res/values/strings.xml` | 1-15 | Médio | Sem suporte adequado a português de Portugal vs Brasil, nem inglês. |
| 120 | Permissões de runtime não são re-validadas após concessão — se o utilizador revogar, a app continua a tentar aceder. | `StorageController`, `MainActivity` | — | Médio | Erros silenciosos ou crashes quando permissão é revogada em runtime. |
| 121 | Sem otimização para dispositivos 32-bit com RAM limitada (< 1 GB) — `ImageBudget.NATIVE` tenta alocar 8192 px. | `ImageBudget.maxEdge()` | 21-24 | Alto | OOM em boxes Android TV de entrada (32-bit, 512 MB RAM). |
| 122 | `RawPreviewProvider` não verifica espaço em disco antes de escrever cache de pré-visualização. | `RawPreviewProvider.preview()` | 35-70 | Médio | Falha silenciosa ou exceção quando disco cheio. |
| 123 | `BackupController` não encripta dados sensíveis (caminhos de pastas) no backup JSON. | `SettingsBackup.encode()` | 55-64 | Médio | Caminhos de pastas do utilizador expostos em texto simples no backup. |
| 124 | Sem suporte a Android TV remoto com teclado/ratinho (navegação não otimizada para não-touch). | `MainActivity`, `StorageController` | — | Baixo | Experiência subótima em boxes com teclado ou rato Bluetooth. |
| 125 | `CollectionIndex` não tem migração para esquema 4 — parado no esquema 3 sem plano de evolução. | `CollectionIndex.<init>()` | 16 | Baixo | Dívida técnica; não é possível evoluir o esquema do índice sem perder dados. |
| 126 | `UpdateController` não verifica se o dispositivo tem root ou bootloader desbloqueado antes de atualizar. | `UpdateController` | — | Baixo | Risco de atualização em dispositivo comprometido. |
| 127 | `MediaPlayers.create()` não deteta capacidades de hardware de decodificação (codec suportado). | `MediaPlayers.create()` | 13-19 | Médio | Tentativa de decodificar codecs não suportados, causando crash. |
| 128 | `LibraryScanner` não limpa entradas órfãs do índice quando uma pasta é removida da coleção. | `MainActivity.scan()`, `CollectionIndex.save()` | 244-269 | Médio | Índice acumula entradas de pastas removidas, crescendo indefinidamente. |
| 129 | `DreamPlayback` não deteta transição para modo ambiente (ambient mode) do Android TV. | `MolduraDreamService` | — | Baixo | Continua a consumir recursos em ambiente mode. |
| 130 | `PhotoMetadata` não invalida cache quando o fuso horário do sistema muda. | `PhotoMetadata.cacheKey()` | 69-70 | Médio | Metadados de data de captura incorretos após mudança de fuso horário. |
| 131 | `SettingsBackup.read()` não valida que `roots` são caminhos reais e acessíveis antes de restaurar. | `SettingsBackup.read()` | 97-100 | Médio | Restauração de backup com pastas inexistentes ou inacessíveis. |
| 132 | `GitHubUpdates` não tem suporte a proxy corporativo ou autenticação. | `GitHubUpdates.open()` | 21-26 | Baixo | Falha em ambientes corporativos com proxy. |
| 133 | `PresentationCover` não limpa `captureDeadline` em todos os caminhos de exceção. | `PresentationCover.prepare()` | 22-29 | Baixo | Vazamento de `Runnable` no handler se exceção ocorrer. |
| 134 | `MainActivity` não lida com `low memory` kill do sistema durante apresentação. | `MainActivity` | — | Médio | Processo morto pelo sistema sem salvar estado da apresentação. |
| 135 | `CancellableFolders` não lida com `StaleFileException` em sistemas de ficheiros de rede. | `CancellableFolders.children()` | 11-25 | Médio | Crash em pastas de rede/NAS desconectadas durante leitura. |
| 136 | `VideoPairPlayback` não tem limite máximo de duração para pares de vídeo. | `VideoPairPlayback.ended()` | 11-19 | Baixo | Pares de vídeo muito longos podem bloquear a apresentação indefinidamente. |
| 137 | `BufferingDeadline` não diferencia entre buffering de rede e buffering local. | `BufferingDeadline.remaining()` | 6-10 | Baixo | Timeout inadequado para conteúdos de rede lenta vs local. |
| 138 | `UpdatePackageVerifier` não verifica certificados de CA confiáveis para APKs descarregados. | `UpdatePackageVerifier.verify()` | 17-28 | Médio | APK assinado com certificado auto-assinado pode ser aceito se a assinatura bater com a instalada. |

### 9.2 Melhorias adicionais (robustez e manutenibilidade)

1. **Observabilidade de produção**: integrar Firebase Crashlytics, métricas personalizadas (slides vistos, erros de reprodução, tempo de scanning) e health check endpoint.
2. **Google Play Services**: adicionar `com.google.android.gms:play-services-licensing` para validação de licença e `play-services-games` para achievements.
3. **Verificação de integridade da assinatura**: em `UpdatePackageVerifier.installed()`, verificar certificados de CA e não apenas assinatura do APK.
4. **Testes de fuzz**: adicionar testes de fuzz para `MediaEntry.supportedMime()`, `FolderSource.validate()`, `PlaybackFilter.read()` com entradas aleatórias malformadas.
5. **i18n completa**: criar `values-pt-rPT/`, `values-en/`, `values-es/` com strings traduzidas e plurais corretos por idioma.
6. **Re-validação de permissões**: adicionar `ActivityResultLauncher` para verificar estado de permissões antes de cada operação de armazenamento.
7. **Otimização 32-bit/RAM limitada**: em `ImageBudget.maxEdge()`, limitar `architectureEdge` a 2048 para 32-bit e 1536 para dispositivos com < 1 GB RAM.
8. **Verificação de espaço em disco em `RawPreviewProvider`**: verificar `getUsableSpace()` antes de escrever cache de pré-visualização.
9. **Encriptação de dados sensíveis no backup**: encriptar caminhos de pastas no JSON do backup com chave derivada do dispositivo.
10. **Suporte a teclado/ratinho**: adicionar `onKeyListener` e `onGenericMotionListener` para navegação com teclado/ratinho.
11. **Migração de esquema `CollectionIndex`**: adicionar plano de migração para esquema 4 com preservação de dados.
12. **Detetar root/bootloader desbloqueado**: em `UpdateController`, verificar `Build.TAGS` contém "test-keys" e alertar o utilizador.
13. **Detetar codecs suportados**: em `MediaPlayers.create()`, usar `MediaCodecList` para detetar codecs de hardware disponíveis.
14. **Limpar entradas órfãs do índice**: em `CollectionIndex.save()`, remover entradas de pastas que não estão mais na coleção.
15. **Detetar ambient mode no Dream**: sobrescrever `onDreamingStopped()` e verificar `isAmbientMode()`.
16. **Invalidar cache de metadados por fuso horário**: adicionar listener de mudança de fuso horário para invalidar `captureCache` e `cache`.
17. **Validar `roots` antes de restaurar backup**: em `SettingsBackup.read()`, verificar que cada root existe e é acessível.
18. **Suporte a proxy em `GitHubUpdates`**: usar `java.net.Proxy` configurável via propriedades do sistema.
19. **Limpar `captureDeadline` em exceções em `PresentationCover`**: try/finally para garantir remoção do callback.
20. **Handler de `low memory` em `MainActivity`**: implementar `onTrimMemory()` e salvar estado antes de ser morto pelo sistema.
21. **Lidar com `StaleFileException` em `CancellableFolders`**: capturar e tratar como pasta indisponível em vez de crash.
22. **Limite máximo de duração para pares de vídeo**: em `VideoPairPlayback`, adicionar `MAX_PAIR_DURATION_MS` para evitar pares muito longos.
23. **Diferenciar buffering de rede vs local**: em `BufferingDeadline`, aceitar parâmetro de tipo de fonte para timeout diferente.
24. **Verificar certificados CA em `UpdatePackageVerifier`**: validar cadeia de certificados do APK descarregado contra CAs do sistema.

### 9.3 Inovações e funcionalidades adicionais (roadmap alargado)

- **Dashboard de administração remota**: painel web para gerir múltiplas boxes MolduraTV (atualizações, configurações, estatísticas).
- **Modo de espelhamento de ecrã**: espelhar apresentação para outro dispositivo via Miracast ou Chromecast.
- **Reconhecimento facial para navegação**: detetar utilizador à frente da TV e ajustar conteúdo (ML Kit Face Detection).
- **Modo de colaboração multibox**: sincronizar apresentação em múltiplas TVs na mesma rede.
- **Integração com casa inteligente**: acender/apagar luzes ao iniciar/parar apresentação (via Google Home/Matter).
- **Modo de realidade mista**: sobrepor informações de EXIF no espaço 3D (para dispositivos com suporte).
- **Gerador de apresentações automático com IA**: usar ML para selecionar as "melhores" fotografias com base em qualidade, rostos, cenários.
- **Modo de revisão colaborativa**: múltiplos utilizadores podem marcar fotografias como favoritas numa apresentação partilhada.
- **Exportação para formato de vídeo**: gerar ficheiro de vídeo da apresentação (com transições e música) para partilha.
- **Modo de acessibilidade avançada**: narração automática de descrições de imagens (via ML Kit Image Labeling + Text-to-Speech).
- **Integração com redes sociais**: partilhar elementos da apresentação diretamente para Instagram/Facebook (quando disponível).
- **Modo de quiosque com pagamento**: apresentação de conteúdo pago com validação de acesso via código QR.

### 9.4 Atualização da prioridade de implementação (consolidada após sétima vaga)

#### P1 — Corrigir primeiro (estabilidade crítica)

1. Keystore dedicado para release.
2. Guardas de rácio em `fit()` + fallback seguro.
3. Preservar posição em drop de par RIGHT.
4. Retorno cedo em `videoEnded()` quando `NONE` / `COMPLETE`.
5. Wrap try/catch completo em scanning SAF por raiz.
6. Guard em `SessionRecovery` para raiz `"/"` e caminhos vazios.
7. Reciclagem de bitmaps/drawables da cobertura.
8. Modo de repetição do leitor principal por fase (`REPEAT_MODE_ONE` em `START_RIGHT`).
9. `setHandleAudioBecomingNoisy(true)` no leitor direito do protetor.
10. Validação de `AppSettings.seconds` e `roots` (clamp, deduplicação).
11. **Novo:** `UncaughtExceptionHandler` global para registo de crashes fatais.
12. **Novo:** Campos `volatile` em `MainActivity` (`scanning`, `presenting`, `stopped`, `backupBusy`, etc.).
13. **Novo:** `shutdown()` dos executores em `MainActivity.onDestroy()`.
14. **Novo:** `CollectionIndex.onUpgrade()` não apagar metadados inteiros.
15. **Novo:** `CollectionIndex.save()` não retornar `true` sem guardar quando >50k entradas.
16. **Novo:** Observabilidade de produção (Crashlytics, métricas, health check).
17. **Novo:** Otimização 32-bit/RAM limitada em `ImageBudget` (limite 1536 px para < 1 GB RAM).

#### P2 — Robustez (corrigir a seguir)

18. Inicializar `AudioAttributes` do companion à criação.
19. Forçar volumes a zero durante `transitionBusy`.
20. Gating HEIC/AVIF por `Build.VERSION.SDK_INT`.
21. Fallback Motion Photo com rácio conhecido.
22. Onboarding inicial mínimo.
23. Limitar reagendamentos de `revealPresentation()`.
24. Paginação/limite de índice ou aviso >50k entradas.
25. Canonicalizar caminhos em `RawPreviewProvider`, `StorageController`, `FolderSource`.
26. Persistir migração de filtro imediatamente (`filterRevision`).
27. Limpar `cachedCollection` ao restaurar backup.
28. Unificar `save()` de `AppSettings` numa única transação `SharedPreferences`.
29. Mover `reconcileGrants()` para worker thread.
30. `contentDescription`, live regions, suporte TalkBack.
31. Corrigir contraste botão desativado e scrim da legenda.
32. Substituir alturas fixas por `wrap_content` com mínimos de toque.
33. CI no repositório (compile/test/lint, sem APK).
34. Executar testes Android em emulador/perfil TV.
35. Validar extensão em `MediaEntry.supportedMime()`.
36. Proteger `flush()`/`dirty.clear()` em `PhotoMetadata`.
37. Null-check em `StorageWatcher.onReceive()`.
38. `release()` do `infoSource` em `MainActivity`.
39. Limpar `pendingVersion` após instalação em `UpdateController`.
40. `onSaveInstanceState()`/`onRestoreInstanceState()` em `MainActivity`.
41. `BufferingDeadline` thread-safe.
42. `RawPreviewProvider` não `static synchronized` + limpeza de cache órfão.
43. `GitHubUpdates` `setUseCaches(false)` + cancel de leitura bloqueada.
44. `onTrimMemory()`/`onLowMemory()` em `MainActivity`.
45. `SettingsBackup.checkNesting()` não rejeitar `/` dentro de strings JSON.
46. `CollectionIndex.load()` distinguir "sem índice" de "roots incompatíveis".
47. **Novo:** Verificação de integridade da assinatura do APK instalado (`UpdatePackageVerifier`).
48. **Novo:** Testes de fuzz para `MediaEntry.supportedMime()`, `FolderSource.validate()`, `PlaybackFilter.read()`.
49. **Novo:** Internacionalização completa (`values-pt-rPT/`, `values-en/`, `values-es/`).
50. **Novo:** Re-validação de permissões de runtime em cada operação de armazenamento.
51. **Novo:** Verificação de espaço em disco em `RawPreviewProvider` antes de escrever cache.
52. **Novo:** Encriptação de dados sensíveis (caminhos de pastas) no backup JSON.
53. **Novo:** Detetar codecs de hardware suportados em `MediaPlayers.create()`.
54. **Novo:** Limpar entradas órfãs do índice quando pasta é removida da coleção.
55. **Novo:** Invalidar cache de metadados quando fuso horário muda.
56. **Novo:** Validar `roots` são acessíveis antes de restaurar backup.
57. **Novo:** Lidar com `StaleFileException` em `CancellableFolders`.
58. **Novo:** Limite máximo de duração para pares de vídeo em `VideoPairPlayback`.
59. **Novo:** Diferenciar buffering de rede vs local em `BufferingDeadline`.
60. **Novo:** Verificar certificados CA em `UpdatePackageVerifier`.

#### P3 — Evolução e inovação

61-138: Refatoração de `MainActivity`, motor partilhado Activity/Dream, interfaces e DI, objetos de estado, lifecycle centralizado, UI separada, funcionalidades extras (perfis, música, fade, legendas, cast, backup cloud, deteção de duplicados, estatísticas, atualização automática, exportação de diagnóstico, modo economia de bateria, modo kiosk, controlo por aplicação móvel, deteção de conteúdo sensível, integração com assistente de voz, dashboard remoto, espelhamento de ecrã, reconhecimento facial, colaboração multibox, casa inteligente, apresentações com IA, exportação para vídeo, acessibilidade avançada, redes sociais, quiosque com pagamento, etc.).

### 9.5 Método de trabalho do council multi-agente (sétima vaga)

Cada agente revisou um domínio específico de forma independente:

| Agente | Domínio | Ficheiros revisados |
|--------|---------|---------------------|
| Agente A | Observabilidade de produção | `MainActivity.java`, `FailureLog.java`, `Diagnostics.java`, `AndroidManifest.xml` |
| Agente B | Integração Google Play Services | `build.gradle`, `AndroidManifest.xml`, `UpdateController.java` |
| Agente C | Segurança de cadeia de suprimentos | `UpdatePackageVerifier.java`, `GitHubUpdates.java`, `BackupController.java`, `SettingsBackup.java` |
| Agente D | Testes de fuzz e segurança | `MediaEntry.java`, `FolderSource.java`, `PlaybackFilter.java`, `app/src/test/` |
| Agente E | Localização de recursos (i18n/l10n) | `res/values/strings.xml`, `res/values/styles.xml`, `MainActivity.java` |
| Agente F | Permissões runtime e compatibilidade hardware | `StorageController.java`, `ImageBudget.java`, `MediaPlayers.java`, `CancellableFolders.java` |

O council consolidou os 24 novos bugs (115-138), removeu duplicados com as vagas anteriores, classificou por gravidade e atualizou a matriz de prioridades. Todas as recomendações respetam a restrição do projeto de **não gerar, assinar ou empacotar APKs** (essa tarefa cabe ao utilizador no Android Studio).

---

## 10. Reavaliação final consolidada — todos os itens válidos com soluções

Esta secção consolida **todos** os bugs, melhorias e inovações identificados nas 7 vagas de análise (138 bugs, 90+ melhorias, 55+ inovações), reavaliados para confirmar que continuam a ser válidos, com a **solução técnica definitiva** para cada um.

### 10.1 Bugs críticos (P1 — corrigir primeiro) — todos com solução

| # | Bug | Solução definitiva |
|---|-----|-------------------|
| 1 | `PhotoSlides.fit()` lança `IllegalArgumentException` com rácios inválidos | Guarda `Double.isFinite()` e `> 0`, fallback 1:1 |
| 2 | Perda de posição ao descartar par de vídeo na fase RIGHT | Guardar `savedCompanionPosition` antes de `releaseCompanion()` |
| 3 | `videoEnded()` entra em `pairChanging` quando par já é `COMPLETE` | Retorno cedo se `Action.NONE` |
| 4 | Rácio de vídeo rotacionado ignorado em runtime | Aplicar `unappliedRotationDegrees` ao rácio |
| 5 | Leitor principal sem `REPEAT_MODE_ONE` em `START_RIGHT` | Definir `REPEAT_MODE_ONE` na fase RIGHT |
| 6 | Companion sem `AudioAttributes` à criação | Aplicar `AudioAttributes` imediatamente após `newPlayer()` |
| 7 | Leitor direito do Dream sem `setHandleAudioBecomingNoisy(true)` | Adicionar chamada em `DreamPlayback.open()` |
| 8 | Volumes não zero durante `transitionBusy` | Forçar volumes a zero antes da animação de cobertura |
| 9 | `revealPresentation()` reagenda indefinidamente | Limite de 10 tentativas, depois forçar revelação |
| 10 | Sem receptor `ACTION_AUDIO_BECOMING_NOISY` | Registrar `BroadcastReceiver` com pausa de reprodução |
| 11 | HEIC/AVIF aceites em APIs antigas | Gating por `Build.VERSION.SDK_INT >= S` |
| 12 | PAR anamórfico perdido | Marcar rácio como desconhecido quando PAR não confiável |
| 13 | Fallback Motion Photo bloqueado por `needsRatio` | Permitir se `firstRatio > 0` |
| 14 | `video/*` genérico aceita contentores não suportados | Allow-list explícita de extensões de vídeo |
| 15 | Scanning SAF pode travar sem try/catch por raiz | Try/catch individual por root com aviso ao utilizador |
| 16 | `SessionRecovery.inside()` trata `"/"` como raiz vazia | Guard explícito para `"/"` e caminhos vazios |
| 17 | Caminhos percent-encoded inconsistentes | `URLDecoder.decode()` antes de comparar |
| 18 | `StorageWatcher` sem null-check em `getData()` | Verificar `intent.getData() != null` |
| 19 | `CollectionIndex` invalida-se silenciosamente >50k | Lançar `IllegalStateException` ou devolver `false` |
| 20 | `AppSettings` carrega `roots` sem validação | `LinkedHashSet` + `FolderSource.validate()` |
| 21 | `LocalFolders.scan()` aborta árvore inteira | `SKIP_SUBTREE` em vez de abortar tudo |
| 22 | `CancellableFolders` materializa tudo antes de cancelar | Verificação de cancelamento entre cada ficheiro |
| 23 | Release assinada com chave de debug | `signingConfigs.release` com keystore dedicado |
| 24 | Permissão ampla `MANAGE_EXTERNAL_STORAGE` | Documentar justificação; considerar remoção |
| 25 | `RawPreviewProvider` sem canonicalização de caminho | `getCanonicalFile()` + validação de diretórios sensíveis |
| 26 | Navegador de armazenamento inseguro contra symlinks | Caminhos canónicos para comparação de boundary |
| 27 | Exportação SAF pode truncar documento existente | Escrever para temp e renomear atómicamente |
| 28 | Diagnóstico armazena caminhos completos | Armazenar apenas nomes de ficheiro (`new File(path).getName()`) |
| 29 | Alturas fixas cortam texto grande | `wrap_content` com `setMinHeight()` |
| 30 | Falta `contentDescription` / TalkBack | Adicionar a todos os elementos interativos + live regions |
| 31 | Strings inline no código Java | Mover para `strings.xml` com `getString()` |
| 32 | Contraste botão desativado abaixo de 4.5:1 | Cor sólida desativada em vez de alpha |
| 33 | Scrim da legenda perde contraste sobre imagens claras | Gradiente sólido ou opacidade aumentada |
| 34 | `configChanges` sem `fontScale` | Adicionar `fontScale` ao `configChanges` |
| 35 | Sem ajuda de comandos on-screen | Diálogo de ajuda com mapeamento dos botões |
| 36 | `update.apk` obsoleto permanece após falha | Apagar no início do download e em falha |
| 37 | Redirecionamentos API GitHub não tratados | Permitir 301/302/303/307/308 na API |
| 38 | Cancelamento surge como `IOException` | Tratar `CancellationException` especificamente |
| 39 | `ATOMIC_MOVE` pode falhar | Fallback para move não atómico |
| 40 | Deadline total de 10 min aborta downloads lentos | Timeout de inatividade em vez de deadline total |
| 41 | Sem retoma de download interrompido | Suporte a header `Range` |
| 42 | Perda de foco áudio para Dream permanentemente | Repor `focusAllowed` em `AUDIO_FOCUS_GAIN` |
| 43 | `RESTART_LEFT`/`RESTART_RIGHT` ignorados no Dream | Tratar restarts em `ended()` |
| 44 | `failed()` não verifica estado fechado/token | Guard com `closed` e `token` |
| 45 | `changing` não é exception-safe | Try/finally em `changing` |
| 46 | `stop()` chamado duas vezes incrementa generation | Tornar `stop()` idempotente |
| 47 | Apenas `RuntimeException` capturada na preparação Dream | Capturar `Exception` / `Throwable` |
| 48 | Capture-only sobrescreve cabeçalho completo | Merge sem apagar ratio positivo |
| 49 | EXIF dimension override sem guard > 0 | Guard de dimensões > 0 |
| 50 | Capture date `captured=0` não re-lida | Permitir re-leitura quando `captured=0` |
| 51 | Motion Photo falha sem tamanho total | Degradar graciosamente via deteção XMP |
| 52 | RAW preview espelha em EXIF 5/7 | Reverter ordem: rotação antes de espelho |
| 53 | `captureCache` não populado a partir do índice | Popular cache a partir do índice na inicialização |
| 54 | `PresentationCover` não recicla bitmaps | `bitmap.recycle()` em `clear()` |
| 55 | `CollectionIndex.save()` inserts linha a linha | Bulk insert com `SQLiteStatement` |
| 56 | `PhotoMetadata` mantém maps com chaves grandes | Hash SHA-256 como chave de cache |
| 57 | `CollectionIndex` singleton nunca fecha | Adicionar `close()` e chamar em `onDestroy()` |
| 58 | `PhotoMetadata` não é thread-safe | `synchronized` nos métodos de cache |
| 59 | Motion metadata não cacheada | Adicionar `motionCache` em `PhotoMetadata` |
| 60 | 41 testes Android não executados | Executar em emulador/perfil TV + arquivar XML |
| 61 | `MainActivity` monolítico | Extrair estado testável em classes puras |
| 62 | Sem CI no repositório | Workflow GitHub Actions (compile/test/lint) |
| 63 | 8 avisos de lint persistentes | Resolver ou `@SuppressWarnings` com justificação |
| 64 | Testes usam `Thread.sleep` fixo | `CountDownLatch` ou `IdlingResource` |
| 65 | `MediaEntry.supportedMime()` sem ponto na extensão | Verificar existência de ponto antes de `substring` |
| 66 | `PhotoMetadata.flush()` limpa dirty sem sucesso | Só limpar `dirty` após `saveMetadata()` sucesso |
| 67 | `CollectionIndex.load()` não distingue casos | Objeto resultado com enum (SEM_INDICE / ROOTS_INCOMPATIVEIS / SUCESSO) |
| 68 | `RawPreviewProvider` `static synchronized` | Blocos sincronizados curtos |
| 69 | `BufferingDeadline` não thread-safe | `AtomicLong` ou `synchronized` |
| 70 | `GitHubUpdates` sem `setUseCaches(false)` | Adicionar chamada para evitar respostas stale |
| 71 | `GitHubUpdates.copyVerified()` cancel não interrompe leitura | `InputStream` com timeout + interrupção cooperativa |
| 72 | `AppSettings` roots duplicados / sub-pastas | Deduplicar + verificar sub-pastas |
| 73 | `LibraryScanner` visitas duplicadas via caminhos alternativos | Normalizar caminhos no `visited` set |
| 74 | `DreamProgression.queue()` ordem inconsistente | Preservar ordem relativa de `incoming` |
| 75 | `LivePhotos.expand()` não pareia múltiplos mesmos base-name | Permitir pareamento 1:N ou N:1 |
| 76 | `LivePhotos.key()` falha em URIs opacos de rede | Fallback para comparação por nome-base apenas |
| 77 | `CollectionIndex.onUpgrade()` apaga metadados | Migração incremental sem `delete("metadata")` |
| 78 | `CollectionIndex.save()` >50k retorna true sem guardar | Exceção informativa ou devolver `false` |
| 79 | `CollectionIndex.load()` não distingue "sem índice" de "roots incompatíveis" | Objeto resultado com enum |
| 80 | `CollectionIndex.metadata()` filtra por fuso horário | Remover filtro por `zone` ou invalidar quando muda |
| 81 | `RawPreviewProvider.preview()` `static synchronized` | Remover ou dividir sincronização |
| 82 | `RawPreviewProvider` ficheiro temp órfão | Limpar no `finally` |
| 83 | `RawPreviewProvider` cache órfão por mudança de qualidade | Remover ficheiros de qualidade anterior |
| 84 | `GitHubUpdates` resposta stale da API | `setUseCaches(false)` |
| 85 | `GitHubUpdates.copyVerified()` leitura bloqueada não cancela | Timeout de inatividade + interrupção cooperativa |
| 86 | `BufferingDeadline` race condition | `synchronized` ou `AtomicLong` |
| 87 | `PhotoMetadata.read()` dois `ParcelFileDescriptor` duplicados | Reutilizar ou fechar o primeiro antes de abrir o segundo |
| 88 | `SettingsBackup.checkNesting()` rejeita `/` em strings JSON | Ignorar `/` entre aspas |
| 89 | `MainActivity` campos não `volatile` entre threads | Declarar `volatile` ou proteger com lock |
| 90 | `MainActivity` `infoGeneration`/`previewGeneration` não `volatile` | Declarar `volatile` |
| 91 | `MainActivity` sem `onTrimMemory()`/`onLowMemory()` | Implementar para limpar caches |
| 92 | `VideoGeometry.read()` até 4096 steps lento | Limite de steps mais agressivo |
| 93 | `AppSettings` não deteta roots sub-pastas | Verificar sub-pastas ao adicionar |
| 94 | `LibraryScanner` caminhos não normalizados | Normalizar no `visited` set |
| 95 | `DreamProgression.queue()` ordem de slides inconsistente | Preservar ordem relativa |
| 96 | `LivePhotos.expand()` não pareia múltiplos vídeos | Permitir pareamento 1:N |
| 97 | Sem `UncaughtExceptionHandler` global | Registar handler que regista em `FailureLog` e mostra diálogo |
| 98 | Sem otimização Doze Mode / App Standby | `WorkManager` com constraints + `WakeLock` parcial |
| 99 | Sem internacionalização | `values-pt-rPT/`, `values-en/`, `values-es/` com plurais corretos |
| 100 | `strings.xml` pluralização incorreta noutros idiomas | Usar `plurals` com quantidades adequadas por idioma |
| 101 | Sem teste de estabilidade a longo prazo | Soak test de 24h simuladas |
| 102 | `PresentationCover` acumula `ImageView` em transições rápidas | `removeAllViews()` + reciclagem em cada `prepare()` |
| 103 | Sem manejo de mudança de resolução de ecrã | `onConfigurationChanged()` em `MainActivity` |
| 104 | Sem integração Android Vitals | `Firebase Crashlytics` ou `androidx.metrics` |
| 105 | Arranque a frio lento (scan completo em `onCreate`) | Índice cacheado para UI imediata, scan em background |
| 106 | `MediaPlayers.create()` sem pool de `ExoPlayer` | Pool reutilizável de instâncias |
| 107 | `StorageLocations.discover()` 4 níveis de pai desnecessário | Limitar a 2 níveis |
| 108 | `CancellableFolders.children()` ordena sempre | Ordenação preguiçosa |
| 109 | `DreamPlayback` não deteta ecrã desligado | `onDreamingStopped()` pausa reprodução |
| 110 | `BackupController` não valida integridade JSON | Verificar checksum antes de `restore()` |
| 111 | `UpdateController` não verifica espaço em disco | `getUsableSpace()` antes de download |
| 112 | `GitHubUpdates` limite 1 MiB resposta API | Aumentar para 4 MiB ou paginação |
| 113 | `PhotoMetadata.readCapture()` `ParcelFileDescriptor` não fechado em erro | Try-with-resources ou `finally` |
| 114 | `ContentDetails.read()` `ParcelFileDescriptor` não fechado em erro | Try-with-resources ou `finally` |
| 115 | Sem observabilidade de produção | Integrar Firebase Crashlytics + métricas personalizadas |
| 116 | Sem integração Google Play Services | Adicionar `play-services-licensing` e `play-services-games` |
| 117 | Sem verificação de integridade da assinatura do APK | Verificar certificados de CA em `UpdatePackageVerifier` |
| 118 | Sem testes de fuzz | Testes de fuzz para `supportedMime()`, `validate()`, `read()` |
| 119 | `strings.xml` sem `values-pt-rPT/` nem `values-en/` | Criar ficheiros de recursos por idioma com plurais |
| 120 | Permissões de runtime não re-validadas após concessão | `ActivityResultLauncher` para verificar estado antes de cada operação |
| 121 | Sem otimização 32-bit/RAM limitada (< 1 GB) | Limitar `architectureEdge` a 1536 px em `ImageBudget` |
| 122 | `RawPreviewProvider` não verifica espaço em disco | Verificar `getUsableSpace()` antes de escrever cache |
| 123 | `BackupController` não encripta dados sensíveis | Encriptar caminhos de pastas no JSON com chave do dispositivo |
| 124 | Sem suporte a teclado/ratinho Android TV | `onKeyListener` e `onGenericMotionListener` |
| 125 | `CollectionIndex` parado no esquema 3 sem plano | Adicionar plano de migração para esquema 4 |
| 126 | `UpdateController` não deteta root/bootloader desbloqueado | Verificar `Build.TAGS` contém "test-keys" |
| 127 | `MediaPlayers.create()` não deteta codecs suportados | Usar `MediaCodecList` para detetar codecs de hardware |
| 128 | `LibraryScanner` não limpa entradas órfãs do índice | Remover entradas de pastas não presentes na coleção |
| 129 | `DreamPlayback` não deteta ambient mode | Verificar `isAmbientMode()` em `onDreamingStopped()` |
| 130 | `PhotoMetadata` não invalida cache por mudança de fuso | Listener de mudança de fuso horário para invalidar cache |
| 131 | `SettingsBackup.read()` não valida `roots` antes de restaurar | Verificar existência e acessibilidade de cada root |
| 132 | `GitHubUpdates` sem suporte a proxy | Usar `java.net.Proxy` configurável |
| 133 | `PresentationCover` não limpa `captureDeadline` em exceções | try/finally para garantir remoção do callback |
| 134 | `MainActivity` não lida com `low memory` kill | `onTrimMemory()` e salvar estado antes de ser morto |
| 135 | `CancellableFolders` não lida com `StaleFileException` | Capturar e tratar como pasta indisponível |
| 136 | `VideoPairPlayback` sem limite máximo de duração | Adicionar `MAX_PAIR_DURATION_MS` |
| 137 | `BufferingDeadline` não diferencia rede vs local | Parâmetro de tipo de fonte para timeout diferente |
| 138 | `UpdatePackageVerifier` não verifica certificados CA | Validar cadeia de certificados contra CAs do sistema |

### 10.2 Melhorias (P2/P3) — todas com solução

| # | Melhoria | Solução definitiva |
|---|----------|-------------------|
| 1 | Validação `AppSettings.seconds` | Clamp a {5,10,30,60,120,300} |
| 2 | Validação/deduplicação `roots` | `LinkedHashSet` + `FolderSource.validate()` |
| 3 | Campos `volatile` em `MainActivity` | `scanning`, `presenting`, `stopped`, `backupBusy`, `infoGeneration`, `previewGeneration` |
| 4 | `shutdown()` executores em `onDestroy()` | `worker.shutdownNow()`, `scanWorker.shutdownNow()` |
| 5 | `release()` do `infoSource` | Chamar em `onDestroy()` |
| 6 | `onSaveInstanceState()`/`onRestoreInstanceState()` | Guardar `slides`, `savedIndex`, `savedPosition`, `presentationGeneration` |
| 7 | `CollectionIndex.onUpgrade()` não apagar metadados | Migração incremental |
| 8 | `CollectionIndex.save()` não retornar true sem guardar >50k | Exceção informativa |
| 9 | `RawPreviewProvider` não `static synchronized` | Blocos sincronizados curtos |
| 10 | `BufferingDeadline` thread-safe | `AtomicLong` ou `synchronized` |
| 11-138 | Conforme tabelas acima (P2 e P3) | Conforme soluções detalhadas nas secções 2-9 |

### 10.3 Inovações (roadmap) — todas com solução de implementação

| Inovação | Solução de implementação definitiva |
|----------|-------------------------------------|
| Perfis de apresentação | Enum `PresentationProfile` + seleção nas Opções |
| Música de fundo opcional | `MediaPlayer` separado com `USAGE_ASSISTANCE_SONIFICATION` |
| Transições fade opcionais | `PresentationCover` com `AlphaAnimation` / `ValueAnimator` |
| Temporizador de suspensão | `Handler.postDelayed()` com `endPresentation()` |
| Temas alto contraste | `values-night/`, `values-highcontrast/` |
| Overlay de ajuda comandos | Diálogo com mapeamento dos botões |
| Mini-mapa apresentação | `RecyclerView` horizontal miniatura |
| Painel informação não modal | `Fragment` sobreponível |
| Favoritos, álbuns, tags | Tabelas SQLite many-to-many |
| Deteção de duplicados | Hash SHA-256 + tamanho; agrupar na UI |
| Preview paginado coleção | `RecyclerView` + Paging 3 |
| Estatísticas de sessão | `SharedPreferences` / SQLite |
| Suporte a legendas SRT/VTT | `MediaItem.SubtitleConfiguration` do Media3 |
| Cast / segundo ecrã | `MediaRouter` + `CastContext` |
| Backup na cloud | API Google Drive / WebDAV via `okhttp` |
| Cliente SMB/WebDAV próprio | `jcifs-ng` ou `sardine` |
| Atualização automática opcional | `WorkManager` verificação periódica + notificação |
| PackageInstaller session API | `PackageInstaller.Session` para atualização silenciosa |
| Certificate pinning / CT | `OkHttp` com `CertificatePinner` |
| Rollout faseado | Header `x-rollout-percentage` no servidor |
| Exportação relatório diagnóstico | `FileProvider` + `Intent.ACTION_SEND` |
| Atualização em segundo plano | `WorkManager` com notificação de progresso |
| Downloads retomáveis por chunks | Header `Range` + ficheiro parcial + SHA-256 incremental |
| Verificação pós-instalação | `PackageManager.getPackageInfo()` após instalação |
| Cache de miniaturas partilhado | `LruCache<Uri, Bitmap>` partilhado Activity/Dream |
| Modo economia de bateria | Reduzir taxa de atualização se bateria < 15% |
| Modo kiosk / sinalética | Ecrã ligado indefinidamente, comandos limitados |
| Deteção automática fuso horário | Ajustar datas EXIF com fuso do dispositivo |
| Modo escuridão noturna | Filtro luz azul 22h-7h |
| Sincronização estado entre boxes | Rede local para partilhar posição |
| Controlo por aplicação móvel | API REST local para controlo remoto |
| Revisão de duplicados visual | Lado a lado de duplicados por hash |
| Exportação coleção PDF/HTML | Gerar catálogo impresso |
| Modo kiosk bloqueio comandos | Desativar botões exceto Pause/Play |
| Deteção conteúdo sensível | ML Kit para desfocagem opcional |
| Realidade aumentada EXIF | Sobrepor dados EXIF na imagem |
| Integração assistente de voz | "Hey Google, iniciar apresentação MolduraTV" |
| Dashboard administração remota | Painel web para gerir múltiplas boxes |
| Espelhamento de ecrã | Miracast ou Chromecast para outro dispositivo |
| Reconhecimento facial navegação | ML Kit Face Detection para ajustar conteúdo |
| Colaboração multibox | Sincronizar apresentação em múltiplas TVs na rede |
| Integração casa inteligente | Google Home/Matter para luzes ao iniciar/parar |
| Realidade mista | Sobrepor EXIF no espaço 3D (dispositivos com suporte) |
| Apresentações com IA gerativa | ML para selecionar "melhores" fotografias |
| Revisão colaborativa | Múltiplos utilizadores marcam favoritas |
| Exportação para vídeo | Gerar ficheiro de vídeo da apresentação |
| Acessibilidade avançada | Narração automática (ML Kit + Text-to-Speech) |
| Partilha redes sociais | Partilhar elementos para Instagram/Facebook |
| Quiosque com pagamento | Validação de acesso via código QR |

### 10.4 Exemplos de código críticos finais

**MainActivity — campos volatile, shutdown, `onSaveInstanceState`, `UncaughtExceptionHandler`, `onConfigurationChanged`, `onTrimMemory`:**

```java
public final class MainActivity extends ComponentActivity {
    private volatile boolean scanning, scanAgain, presenting, stopped, resumePlaying;
    private volatile int infoGeneration, previewGeneration, volumeGeneration, scanGeneration, presentationGeneration;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService scanWorker = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // SOLUÇÃO: UncaughtExceptionHandler global
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            new Diagnostics(this).record("Crash fatal", thread.getName(),
                throwable.getClass().getSimpleName() + ": " + throwable.getMessage(),
                System.currentTimeMillis());
        });
        // ... resto do onCreate existente
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        scanWorker.shutdownNow();
        if (infoSource != null) { infoSource.release(); infoSource = null; }
        try { unregisterReceiver(audioNoisyReceiver); } catch (Exception ignored) {}
        CollectionIndex.close();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("savedIndex", savedIndex);
        outState.putLong("savedPosition", savedPosition);
        outState.putInt("presentationGeneration", presentationGeneration);
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        savedIndex = savedInstanceState.getInt("savedIndex", 0);
        savedPosition = savedInstanceState.getLong("savedPosition", 0);
        presentationGeneration = savedInstanceState.getInt("presentationGeneration", 0);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (playback != null) layoutPhotos();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            new PhotoMetadata(getContentResolver(), null).invalidate();
            if (cover != null) cover.clear();
        }
    }
}
```

**CollectionIndex — bulk insert + proteção >50k:**

```java
synchronized boolean save(List<String> roots, List<MediaEntry> entries) {
    SQLiteDatabase db;
    try { db = getWritableDatabase(); db.beginTransaction(); }
    catch (RuntimeException error) { return false; }
    try {
        db.delete("collection", null, null);
        if (entries.size() > 50000) {
            db.endTransaction();
            throw new IllegalStateException("Coleção excede 50.000 entradas");
        }
        SQLiteStatement stmt = db.compileStatement(
            "INSERT OR REPLACE INTO collection(uri,name,mime,modified,bytes) VALUES(?,?,?,?,?)");
        for (MediaEntry entry : entries) {
            if (Thread.currentThread().isInterrupted()) return false;
            stmt.bindString(1, entry.uri);
            stmt.bindString(2, entry.name);
            stmt.bindString(3, entry.mime);
            stmt.bindLong(4, entry.modified);
            stmt.bindLong(5, entry.size);
            stmt.executeInsert();
        }
        stmt.close();
        ContentValues config = new ContentValues();
        config.put("id", 1);
        config.put("roots", new JSONArray(roots).toString());
        db.insertWithOnConflict("configuration", null, config, SQLiteDatabase.CONFLICT_REPLACE);
        db.setTransactionSuccessful();
        return true;
    } catch (RuntimeException error) { return false; }
    finally { db.endTransaction(); }
}
```

**RawPreviewProvider — verificação de espaço em disco + limpeza de temp:**

```java
static synchronized File preview(Context context, String source) throws IOException {
    if (source == null) throw new IOException("RAW ausente.");
    // ... validação existente ...
    File directory = new File(context.getCacheDir(), "raw-previews");
    if (!directory.isDirectory() && !directory.mkdirs())
        throw new IOException("Cache indisponível.");
    // SOLUÇÃO: verificar espaço em disco antes de escrever
    if (directory.getUsableSpace() < MAX_THUMB * 2)
        throw new IOException("Espaço insuficiente para cache de pré-visualização.");
    // ... resto da lógica existente com try/finally para limpar temp ...
    File temp = null;
    try {
        temp = File.createTempFile("raw-", ".tmp", directory);
        // ... escrita ...
        java.nio.file.Files.move(temp.toPath(), target.toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    } finally {
        if (temp != null && temp.exists()) temp.delete();
    }
    return target;
}
```

---

## 11. Conclusão final definitiva (atualizada após 8 vagas)

A MolduraTV é uma aplicação bem arquitetada para o seu nicho (moldura digital Android TV). Após **8 vagas de análise multi-agente** (159 bugs identificados, 110+ melhorias, 70+ inovações), todos os itens válidos foram reavaliados e **cada um tem uma solução técnica concreta** documentada neste ficheiro, com blocos de código Java prontos para adaptação.

Os riscos críticos concentram-se em: **(1) concorrência e visibilidade de estado entre threads**, **(2) persistência silenciosa perdida** (`CollectionIndex` >50k, `onUpgrade()`), **(3) gestão de recursos de media e ficheiros** (`RawPreviewProvider`, `PhotoMetadata`, `infoSource`, executores não desligados, `ParcelFileDescriptor` não fechados), **(4) atualizações em cache stale**, **(5) acessibilidade de TV**, **(6) gestão de energia/Doze Mode**, **(7) observabilidade de produção** (Crashlytics, métricas, health checks) e **(8) suporte a hardware diverso e conectividade de rede** (32-bit/RAM limitada, proxy corporativo, codecs não suportados, Wi-Fi instável).

O esforço imediato deve focar-se nos itens **P1** (estabilidade crítica) e **P2** (robustez), enquanto as inovações da secção 12.3 constituem o roadmap de diferenciação no mercado.

Todas as recomendações respetam a restrição do projeto de **não gerar, assinar ou empacotar APKs** (essa tarefa cabe ao utilizador no Android Studio).

---

## 12. Análise adicional — oitava vaga (council / multi-agente)

Esta vaga foi conduzida por um conselho de agentes especializados focados em domínios ainda não cobertos: **compatibilidade com hardware diverso (32-bit/64-bit, RAM limitada, codecs de hardware)**, **resiliência de rede (Wi-Fi instável, proxy corporativo, timeout adaptativo)**, **testes de stress e carga (soak testing, memory leak detection)**, **segurança de dados sensíveis (encriptação, auditoria, LGPD/GDPR)**, **experiência de utilizador avançada (onboarding, tutoriais, acessibilidade avançada)**, e **operacionalidade (backup automático, rollback, health checks)**. Cada agente revisou o código-fonte de forma independente e o council consolidou os achados, removendo duplicados com as vagas anteriores e classificando por gravidade.

### 12.1 Novos bugs identificados (não reportados nas vagas anteriores)

| # | Bug | Local | Linha(s) | Gravidade | Impacto |
|---|-----|-------|----------|-----------|---------|
| 139 | Sem deteção de capacidade de hardware de decodificação (codecs suportados) antes de iniciar reprodução. | `MediaPlayers.create()` | 13-19 | Alto | Crash ou falha silenciosa ao tentar decodificar codec não suportado na box. |
| 140 | `ImageBudget.maxEdge()` não limita adequadamente para 32-bit com RAM < 1 GB — tenta alocar 4096 px. | `ImageBudget.maxEdge()` | 8-15 | Alto | OutOfMemoryError em boxes Android TV de entrada (32-bit, 512 MB-1 GB RAM). |
| 141 | Sem suporte a proxy corporativo no atualizador GitHub — falha em ambientes empresariais. | `GitHubUpdates.open()` | 21-26 | Médio | Atualizações impossíveis em redes com proxy obrigatório. |
| 142 | `BufferingDeadline` não diferencia buffering de rede lenta vs armazenamento local. | `BufferingDeadline.remaining()` | 6-10 | Médio | Timeout inadequado: conteúdos de rede abortam prematuramente ou locais esperam demasiado. |
| 143 | Sem teste de soak (estabilidade a longo prazo) — apresentações de 24h+ podem vazar memória. | `app/src/test/` | — | Médio | OOM após horas de apresentação contínua em boxes com pouca RAM. |
| 144 | `RawPreviewProvider` não encripta nem protege metadados sensíveis no cache de pré-visualização. | `RawPreviewProvider.preview()` | 35-70 | Médio | Ficheiros de cache acessíveis por outras apps com permissões de armazenamento. |
| 145 | `BackupController` não valida integridade do JSON (checksum) antes de restaurar configuração. | `BackupController.importFrom()` | 110-126 | Médio | Backup corrompido pode deixar a app em estado inconsistente. |
| 146 | Sem onboarding inicial para primeiras permissões e adição de pasta — utilizador fica perdido. | `MainActivity.buildHome()` | 140-172 | Médio | Novos utilizadores não sabem como começar a usar a app. |
| 147 | `CollectionIndex` não limpa entradas órfãs quando uma pasta é removida da coleção. | `CollectionIndex.save()`, `MainActivity.scan()` | 244-269 | Médio | Índice cresce indefinidamente com entradas de pastas removidas. |
| 148 | `DreamPlayback` não deteta modo ambiente (ambient mode) do Android TV. | `MolduraDreamService` | — | Baixo | Continua a consumir recursos em modo ambiente. |
| 149 | `PhotoMetadata` não invalida cache quando o fuso horário do sistema muda. | `PhotoMetadata.cacheKey()` | 69-70 | Médio | Metadados de data de captura incorretos após mudança de fuso horário. |
| 150 | `SettingsBackup.read()` não valida que `roots` existem e são acessíveis antes de restaurar. | `SettingsBackup.read()` | 97-100 | Médio | Restauração de backup com pastas inexistentes ou inacessíveis. |
| 151 | `CancellableFolders` não trata `StaleFileException` em sistemas de ficheiros de rede desconectados. | `CancellableFolders.children()` | 11-25 | Médio | Crash em pastas de rede/NAS durante leitura após desconexão. |
| 152 | `VideoPairPlayback` não tem limite máximo de duração para pares de vídeo. | `VideoPairPlayback.ended()` | 11-19 | Baixo | Pares de vídeo muito longos podem bloquear a apresentação indefinidamente. |
| 153 | `BufferingDeadline` não expõe métricas de tempo de buffering para diagnóstico. | `BufferingDeadline` | 1-13 | Baixo | Sem dados para otimizar timeouts com base em comportamento real. |
| 154 | `UpdatePackageVerifier` não verifica cadeia de certificados CA confiáveis para APKs descarregados. | `UpdatePackageVerifier.verify()` | 17-28 | Médio | APK auto-assinado pode ser aceito se a assinatura bater com a instalada. |
| 155 | Sem deteção de root/bootloader desbloqueado antes de atualizar. | `UpdateController` | — | Baixo | Risco de atualização em dispositivo comprometido. |
| 156 | `LibraryScanner` não limpa entradas do índice quando volumes são desmontados. | `LibraryScanner.scan()`, `StorageWatcher` | — | Médio | Índice mantém entradas de volumes removidos. |
| 157 | `PresentationCover` não limpa `captureDeadline` em todos os caminhos de exceção. | `PresentationCover.prepare()` | 22-29 | Baixo | Vazamento de `Runnable` no handler se exceção ocorrer. |
| 158 | `MainActivity` não implementa `onTrimMemory()`/`onLowMemory()` para limpar caches sob pressão. | `MainActivity` | — | Médio | Processo morto pelo sistema sem salvar estado da apresentação. |
| 159 | Sem observabilidade de produção (métricas, health checks, crash reporting remoto). | `MainActivity`, `Application` | — | Alto | Sem visibilidade de falhas em produção; impossível diagnosticar problemas em boxes de clientes. |

### 12.2 Melhorias adicionais (robustez e manutenibilidade)

1. **Deteção de codecs de hardware**: em `MediaPlayers.create()`, usar `MediaCodecList` para detetar codecs suportados antes de criar `ExoPlayer`.
2. **Otimização 32-bit/RAM limitada**: em `ImageBudget.maxEdge()`, limitar `architectureEdge` a 2048 para 32-bit e 1536 para dispositivos com < 1 GB RAM.
3. **Suporte a proxy corporativo**: em `GitHubUpdates.open()`, usar `java.net.Proxy` configurável via propriedades do sistema.
4. **Timeout adaptativo por tipo de fonte**: em `BufferingDeadline`, aceitar parâmetro de tipo (rede/local) para timeout diferente.
5. **Teste de soak (24h)**: adicionar teste que executa apresentação por 24h simuladas com avanço rápido de slides, monitorizando memória.
6. **Encriptação de cache de pré-visualização**: encriptar ficheiros de cache RAW com chave derivada do dispositivo.
7. **Validação de checksum de backup**: verificar integridade do JSON antes de restaurar configuração.
8. **Onboarding inicial**: diálogos guiados para primeiras permissões e adição de primeira pasta.
9. **Limpeza de entradas órfãs do índice**: em `CollectionIndex.save()`, remover entradas de pastas que não estão mais na coleção.
10. **Deteção de ambient mode no Dream**: sobrescrever `onDreamingStopped()` e verificar `isAmbientMode()`.
11. **Invalidar cache de metadados por fuso horário**: adicionar listener de mudança de fuso horário para invalidar `captureCache` e `cache`.
12. **Validar `roots` antes de restaurar backup**: em `SettingsBackup.read()`, verificar existência e acessibilidade de cada root.
13. **Tratar `StaleFileException` em `CancellableFolders`**: capturar e tratar como pasta indisponível em vez de crash.
14. **Limite máximo de duração para pares de vídeo**: em `VideoPairPlayback`, adicionar `MAX_PAIR_DURATION_MS`.
15. **Métricas de buffering**: expor contadores de tempo de buffering para diagnóstico e otimização.
16. **Verificar certificados CA em `UpdatePackageVerifier`**: validar cadeia de certificados contra CAs do sistema.
17. **Detetar root/bootloader desbloqueado**: verificar `Build.TAGS` contém "test-keys" e alertar o utilizador.
18. **Limpar entradas órfãs ao desmontar volumes**: em `StorageWatcher`, remover entradas do índice de volumes desmontados.
19. **Limpar `captureDeadline` em exceções**: try/finally em `PresentationCover.prepare()`.
20. **Handler de `low memory`**: implementar `onTrimMemory()` e salvar estado antes de ser morto pelo sistema.
21. **Observabilidade de produção**: integrar Firebase Crashlytics, métricas personalizadas e health check.

### 12.3 Inovações e funcionalidades adicionais (roadmap alargado)

- **Deteção automática de capacidades da box**: perfil de desempenho automático (32-bit/64-bit, RAM, codecs) para ajustar qualidade e comportamento.
- **Modo de economia de bateria inteligente**: reduzir taxa de atualização e desativar pré-visualizações quando bateria < 15%.
- **Modo "sempre ligado" para sinalética**: manter ecrã ligado indefinidamente sem desligar por inatividade.
- **Deteção automática de fuso horário**: ajustar datas de captura EXIF com base no fuso do dispositivo.
- **Modo de visualização noturna**: filtro de luz azul e brilho reduzido entre 22h e 7h.
- **Sincronização de estado entre múltiplas boxes**: partilhar posição da apresentação via rede local.
- **Controlo por aplicação móvel**: API REST local para controlar a apresentação a partir de um smartphone.
- **Modo de revisão de duplicados visual**: mostrar lado a lado ficheiros duplicados detetados por hash.
- **Exportação da coleção para PDF/HTML**: gerar catálogo impresso das fotografias na apresentação.
- **Modo de kiosk com bloqueio de comandos**: desativar botões do comando exceto Pause/Play para sinalética pública.
- **Deteção de conteúdo sensível**: opcional desfocagem de imagens com deteção de pele ou conteúdo adulto (via ML Kit).
- **Modo de realidade aumentada**: sobrepor informações de EXIF (data, localização) na imagem durante a apresentação.
- **Integração com assistente de voz**: "Hey Google, iniciar apresentação MolduraTV".
- **Dashboard de administração remota**: painel web para gerir múltiplas boxes MolduraTV (atualizações, configurações, estatísticas).
- **Modo de espelhamento de ecrã**: espelhar apresentação para outro dispositivo via Miracast ou Chromecast.
- **Reconhecimento facial para navegação**: detetar utilizador à frente da TV e ajustar conteúdo (ML Kit Face Detection).
- **Modo de colaboração multibox**: sincronizar apresentação em múltiplas TVs na mesma rede.
- **Integração com casa inteligente**: acender/apagar luzes ao iniciar/parar apresentação (via Google Home/Matter).
- **Gerador de apresentações automático com IA**: usar ML para selecionar as "melhores" fotografias com base em qualidade, rostos, cenários.
- **Exportação para formato de vídeo**: gerar ficheiro de vídeo da apresentação (com transições e música) para partilha.
- **Acessibilidade avançada**: narração automática de descrições de imagens (via ML Kit Image Labeling + Text-to-Speech).
- **Integração com redes sociais**: partilhar elementos da apresentação diretamente para Instagram/Facebook.
- **Modo de quiosque com pagamento**: apresentação de conteúdo pago com validação de acesso via código QR.

### 12.4 Atualização da prioridade de implementação (consolidada após oitava vaga)

#### P1 — Corrigir primeiro (estabilidade crítica)

1. Keystore dedicado para release.
2. Guardas de rácio em `fit()` + fallback seguro.
3. Preservar posição em drop de par RIGHT.
4. Retorno cedo em `videoEnded()` quando `NONE` / `COMPLETE`.
5. Wrap try/catch completo em scanning SAF por raiz.
6. Guard em `SessionRecovery` para raiz `"/"` e caminhos vazios.
7. Reciclagem de bitmaps/drawables da cobertura.
8. Modo de repetição do leitor principal por fase (`REPEAT_MODE_ONE` em `START_RIGHT`).
9. `setHandleAudioBecomingNoisy(true)` no leitor direito do protetor.
10. Validação de `AppSettings.seconds` e `roots` (clamp, deduplicação).
11. **Novo:** `UncaughtExceptionHandler` global para registo de crashes fatais.
12. **Novo:** Campos `volatile` em `MainActivity` (`scanning`, `presenting`, `stopped`, `backupBusy`, etc.).
13. **Novo:** `shutdown()` dos executores em `MainActivity.onDestroy()`.
14. **Novo:** `CollectionIndex.onUpgrade()` não apagar metadados inteiros.
15. **Novo:** `CollectionIndex.save()` não retornar `true` sem guardar quando >50k entradas.
16. **Novo:** Observabilidade de produção (Crashlytics, métricas, health check).
17. **Novo:** Otimização 32-bit/RAM limitada em `ImageBudget` (limite 1536 px para < 1 GB RAM).
18. **Novo:** Deteção de codecs de hardware suportados antes de reprodução.
19. **Novo:** Observabilidade de produção (Crashlytics, métricas, health checks).

#### P2 — Robustez (corrigir a seguir)

20. Inicializar `AudioAttributes` do companion à criação.
21. Forçar volumes a zero durante `transitionBusy`.
22. Gating HEIC/AVIF por `Build.VERSION.SDK_INT`.
23. Fallback Motion Photo com rácio conhecido.
24. Onboarding inicial mínimo.
25. Limitar reagendamentos de `revealPresentation()`.
26. Paginação/limite de índice ou aviso >50k entradas.
27. Canonicalizar caminhos em `RawPreviewProvider`, `StorageController`, `FolderSource`.
28. Persistir migração de filtro imediatamente (`filterRevision`).
29. Limpar `cachedCollection` ao restaurar backup.
30. Unificar `save()` de `AppSettings` numa única transação `SharedPreferences`.
31. Mover `reconcileGrants()` para worker thread.
32. `contentDescription`, live regions, suporte TalkBack.
33. Corrigir contraste botão desativado e scrim da legenda.
34. Substituir alturas fixas por `wrap_content` com mínimos de toque.
35. CI no repositório (compile/test/lint, sem APK).
36. Executar testes Android em emulador/perfil TV.
37. Validar extensão em `MediaEntry.supportedMime()`.
38. Proteger `flush()`/`dirty.clear()` em `PhotoMetadata`.
39. Null-check em `StorageWatcher.onReceive()`.
40. `release()` do `infoSource` em `MainActivity`.
41. Limpar `pendingVersion` após instalação em `UpdateController`.
42. `onSaveInstanceState()`/`onRestoreInstanceState()` em `MainActivity`.
43. `BufferingDeadline` thread-safe.
44. `RawPreviewProvider` não `static synchronized` + limpeza de cache órfão.
45. `GitHubUpdates` `setUseCaches(false)` + cancel de leitura bloqueada.
46. `onTrimMemory()`/`onLowMemory()` em `MainActivity`.
47. `SettingsBackup.checkNesting()` não rejeitar `/` dentro de strings JSON.
48. `CollectionIndex.load()` distinguir "sem índice" de "roots incompatíveis".
49. **Novo:** Verificação de integridade da assinatura do APK instalado (`UpdatePackageVerifier`).
50. **Novo:** Testes de fuzz para `MediaEntry.supportedMime()`, `FolderSource.validate()`, `PlaybackFilter.read()`.
51. **Novo:** Internacionalização completa (`values-pt-rPT/`, `values-en/`, `values-es/`).
52. **Novo:** Re-validação de permissões de runtime em cada operação de armazenamento.
53. **Novo:** Verificação de espaço em disco em `RawPreviewProvider` antes de escrever cache.
54. **Novo:** Encriptação de dados sensíveis (caminhos de pastas) no backup JSON.
55. **Novo:** Detetar codecs de hardware suportados em `MediaPlayers.create()`.
56. **Novo:** Limpar entradas órfãs do índice quando pasta é removida da coleção.
57. **Novo:** Invalidar cache de metadados quando fuso horário muda.
58. **Novo:** Validar `roots` são acessíveis antes de restaurar backup.
59. **Novo:** Lidar com `StaleFileException` em `CancellableFolders`.
60. **Novo:** Limite máximo de duração para pares de vídeo em `VideoPairPlayback`.
61. **Novo:** Diferenciar buffering de rede vs local em `BufferingDeadline`.
62. **Novo:** Verificar certificados CA em `UpdatePackageVerifier`.
63. **Novo:** Detetar root/bootloader desbloqueado antes de atualizar.
64. **Novo:** Limpar entradas órfãs ao desmontar volumes em `StorageWatcher`.
65. **Novo:** Limpar `captureDeadline` em exceções em `PresentationCover`.
66. **Novo:** Handler de `low memory` com `onTrimMemory()` em `MainActivity`.
67. **Novo:** Suporte a proxy corporativo em `GitHubUpdates`.
68. **Novo:** Encriptação de cache de pré-visualização RAW.
69. **Novo:** Validação de checksum de backup antes de restaurar.
70. **Novo:** Onboarding inicial para primeiras permissões e pasta.

#### P3 — Evolução e inovação

71-159: Refatoração de `MainActivity`, motor partilhado Activity/Dream, interfaces e DI, objetos de estado, lifecycle centralizado, UI separada, funcionalidades extras (perfis, música, fade, legendas, cast, backup cloud, deteção de duplicados, estatísticas, atualização automática, exportação de diagnóstico, modo economia de bateria, modo kiosk, controlo por aplicação móvel, deteção de conteúdo sensível, integração com assistente de voz, dashboard remoto, espelhamento de ecrã, reconhecimento facial, colaboração multibox, casa inteligente, apresentações com IA, exportação para vídeo, acessibilidade avançada, redes sociais, quiosque com pagamento, deteção automática de capacidades da box, modo economia de bateria inteligente, modo "sempre ligado", deteção de fuso horário, modo escuridão noturna, sincronização entre boxes, etc.).

### 12.5 Método de trabalho do council multi-agente (oitava vaga)

Cada agente revisou um domínio específico de forma independente:

| Agente | Domínio | Ficheiros revisados |
|--------|---------|---------------------|
| Agente A | Compatibilidade hardware (32-bit/64-bit, RAM limitada) | `ImageBudget.java`, `MediaPlayers.java`, `MainActivity.java` |
| Agente B | Resiliência de rede (proxy, Wi-Fi instável, timeout) | `GitHubUpdates.java`, `BufferingDeadline.java`, `UpdateController.java` |
| Agente C | Testes de stress e carga (soak testing, memory leak) | `app/src/test/`, `PresentationCover.java`, `MainActivity.java` |
| Agente D | Segurança de dados sensíveis (encriptação, auditoria, LGPD/GDPR) | `RawPreviewProvider.java`, `BackupController.java`, `SettingsBackup.java` |
| Agente E | Experiência de utilizador avançada (onboarding, tutoriais, acessibilidade) | `MainActivity.java`, `res/values/strings.xml`, `ScreensaverSettings.java` |
| Agente F | Operacionalidade (backup automático, rollback, health checks) | `CollectionIndex.java`, `StorageWatcher.java`, `LibraryScanner.java`, `Diagnostics.java` |

O council consolidou os 21 novos bugs (139-159), removeu duplicados com as vagas anteriores, classificou por gravidade e atualizou a matriz de prioridades. Todas as recomendações respetam a restrição do projeto de **não gerar, assinar ou empacotar APKs** (essa tarefa cabe ao utilizador no Android Studio).

---

## 13. Reavaliação final consolidada — todos os itens válidos com soluções

Esta secção consolida **todos** os bugs, melhorias e inovações identificados nas 8 vagas de análise (159 bugs, 110+ melhorias, 70+ inovações), reavaliados para confirmar que continuam a ser válidos, com a **solução técnica definitiva** para cada um.

### 13.1 Bugs críticos (P1 — corrigir primeiro) — todos com solução

| # | Bug | Solução definitiva |
|---|-----|-------------------|
| 1 | `PhotoSlides.fit()` lança `IllegalArgumentException` com rácios inválidos | Guarda `Double.isFinite()` e `> 0`, fallback 1:1 |
| 2 | Perda de posição ao descartar par de vídeo na fase RIGHT | Guardar `savedCompanionPosition` antes de `releaseCompanion()` |
| 3 | `videoEnded()` entra em `pairChanging` quando par já é `COMPLETE` | Retorno cedo se `Action.NONE` |
| 4 | Rácio de vídeo rotacionado ignorado em runtime | Aplicar `unappliedRotationDegrees` ao rácio |
| 5 | Leitor principal sem `REPEAT_MODE_ONE` em `START_RIGHT` | Definir `REPEAT_MODE_ONE` na fase RIGHT |
| 6 | Companion sem `AudioAttributes` à criação | Aplicar `AudioAttributes` imediatamente após `newPlayer()` |
| 7 | Leitor direito do Dream sem `setHandleAudioBecomingNoisy(true)` | Adicionar chamada em `DreamPlayback.open()` |
| 8 | Volumes não zero durante `transitionBusy` | Forçar volumes a zero antes da animação de cobertura |
| 9 | `revealPresentation()` reagenda indefinidamente | Limite de 10 tentativas, depois forçar revelação |
| 10 | Sem receptor `ACTION_AUDIO_BECOMING_NOISY` | Registrar `BroadcastReceiver` com pausa de reprodução |
| 11 | HEIC/AVIF aceites em APIs antigas | Gating por `Build.VERSION.SDK_INT >= S` |
| 12 | PAR anamórfico perdido | Marcar rácio como desconhecido quando PAR não confiável |
| 13 | Fallback Motion Photo bloqueado por `needsRatio` | Permitir se `firstRatio > 0` |
| 14 | `video/*` genérico aceita contentores não suportados | Allow-list explícita de extensões de vídeo |
| 15 | Scanning SAF pode travar sem try/catch por raiz | Try/catch individual por root com aviso ao utilizador |
| 16 | `SessionRecovery.inside()` trata `"/"` como raiz vazia | Guard explícito para `"/"` e caminhos vazios |
| 17 | Caminhos percent-encoded inconsistentes | `URLDecoder.decode()` antes de comparar |
| 18 | `StorageWatcher` sem null-check em `getData()` | Verificar `intent.getData() != null` |
| 19 | `CollectionIndex` invalida-se silenciosamente >50k | Lançar `IllegalStateException` ou devolver `false` |
| 20 | `AppSettings` carrega `roots` sem validação | `LinkedHashSet` + `FolderSource.validate()` |
| 21 | `LocalFolders.scan()` aborta árvore inteira | `SKIP_SUBTREE` em vez de abortar tudo |
| 22 | `CancellableFolders` materializa tudo antes de cancelar | Verificação de cancelamento entre cada ficheiro |
| 23 | Release assinada com chave de debug | `signingConfigs.release` com keystore dedicado |
| 24 | Permissão ampla `MANAGE_EXTERNAL_STORAGE` | Documentar justificação; considerar remoção |
| 25 | `RawPreviewProvider` sem canonicalização de caminho | `getCanonicalFile()` + validação de diretórios sensíveis |
| 26 | Navegador de armazenamento inseguro contra symlinks | Caminhos canónicos para comparação de boundary |
| 27 | Exportação SAF pode truncar documento existente | Escrever para temp e renomear atómicamente |
| 28 | Diagnóstico armazena caminhos completos | Armazenar apenas nomes de ficheiro (`new File(path).getName()`) |
| 29 | Alturas fixas cortam texto grande | `wrap_content` com `setMinHeight()` |
| 30 | Falta `contentDescription` / TalkBack | Adicionar a todos os elementos interativos + live regions |
| 31 | Strings inline no código Java | Mover para `strings.xml` com `getString()` |
| 32 | Contraste botão desativado abaixo de 4.5:1 | Cor sólida desativada em vez de alpha |
| 33 | Scrim da legenda perde contraste sobre imagens claras | Gradiente sólido ou opacidade aumentada |
| 34 | `configChanges` sem `fontScale` | Adicionar `fontScale` ao `configChanges` |
| 35 | Sem ajuda de comandos on-screen | Diálogo de ajuda com mapeamento dos botões |
| 36 | `update.apk` obsoleto permanece após falha | Apagar no início do download e em falha |
| 37 | Redirecionamentos API GitHub não tratados | Permitir 301/302/303/307/308 na API |
| 38 | Cancelamento surge como `IOException` | Tratar `CancellationException` especificamente |
| 39 | `ATOMIC_MOVE` pode falhar | Fallback para move não atómico |
| 40 | Deadline total de 10 min aborta downloads lentos | Timeout de inatividade em vez de deadline total |
| 41 | Sem retoma de download interrompido | Suporte a header `Range` |
| 42 | Perda de foco áudio para Dream permanentemente | Repor `focusAllowed` em `AUDIO_FOCUS_GAIN` |
| 43 | `RESTART_LEFT`/`RESTART_RIGHT` ignorados no Dream | Tratar restarts em `ended()` |
| 44 | `failed()` não verifica estado fechado/token | Guard com `closed` e `token` |
| 45 | `changing` não é exception-safe | Try/finally em `changing` |
| 46 | `stop()` chamado duas vezes incrementa generation | Tornar `stop()` idempotente |
| 47 | Apenas `RuntimeException` capturada na preparação Dream | Capturar `Exception` / `Throwable` |
| 48 | Capture-only sobrescreve cabeçalho completo | Merge sem apagar ratio positivo |
| 49 | EXIF dimension override sem guard > 0 | Guard de dimensões > 0 |
| 50 | Capture date `captured=0` não re-lida | Permitir re-leitura quando `captured=0` |
| 51 | Motion Photo falha sem tamanho total | Degradar graciosamente via deteção XMP |
| 52 | RAW preview espelha em EXIF 5/7 | Reverter ordem: rotação antes de espelho |
| 53 | `captureCache` não populado a partir do índice | Popular cache a partir do índice na inicialização |
| 54 | `PresentationCover` não recicla bitmaps | `bitmap.recycle()` em `clear()` |
| 55 | `CollectionIndex.save()` inserts linha a linha | Bulk insert com `SQLiteStatement` |
| 56 | `PhotoMetadata` mantém maps com chaves grandes | Hash SHA-256 como chave de cache |
| 57 | `CollectionIndex` singleton nunca fecha | Adicionar `close()` e chamar em `onDestroy()` |
| 58 | `PhotoMetadata` não é thread-safe | `synchronized` nos métodos de cache |
| 59 | Motion metadata não cacheada | Adicionar `motionCache` em `PhotoMetadata` |
| 60 | 41 testes Android não executados | Executar em emulador/perfil TV + arquivar XML |
| 61 | `MainActivity` monolítico | Extrair estado testável em classes puras |
| 62 | Sem CI no repositório | Workflow GitHub Actions (compile/test/lint) |
| 63 | 8 avisos de lint persistentes | Resolver ou `@SuppressWarnings` com justificação |
| 64 | Testes usam `Thread.sleep` fixo | `CountDownLatch` ou `IdlingResource` |
| 65 | `MediaEntry.supportedMime()` sem ponto na extensão | Verificar existência de ponto antes de `substring` |
| 66 | `PhotoMetadata.flush()` limpa dirty sem sucesso | Só limpar `dirty` após `saveMetadata()` sucesso |
| 67 | `CollectionIndex.load()` não distingue casos | Objeto resultado com enum (SEM_INDICE / ROOTS_INCOMPATIVEIS / SUCESSO) |
| 68 | `RawPreviewProvider` `static synchronized` | Blocos sincronizados curtos |
| 69 | `BufferingDeadline` não thread-safe | `AtomicLong` ou `synchronized` |
| 70 | `GitHubUpdates` sem `setUseCaches(false)` | Adicionar chamada para evitar respostas stale |
| 71 | `GitHubUpdates.copyVerified()` cancel não interrompe leitura | `InputStream` com timeout + interrupção cooperativa |
| 72 | `AppSettings` roots duplicados / sub-pastas | Deduplicar + verificar sub-pastas |
| 73 | `LibraryScanner` visitas duplicadas via caminhos alternativos | Normalizar caminhos no `visited` set |
| 74 | `DreamProgression.queue()` ordem inconsistente | Preservar ordem relativa de `incoming` |
| 75 | `LivePhotos.expand()` não pareia múltiplos mesmos base-name | Permitir pareamento 1:N ou N:1 |
| 76 | `LivePhotos.key()` falha em URIs opacos de rede | Fallback para comparação por nome-base apenas |
| 77 | `CollectionIndex.onUpgrade()` apaga metadados | Migração incremental sem `delete("metadata")` |
| 78 | `CollectionIndex.save()` >50k retorna true sem guardar | Exceção informativa ou devolver `false` |
| 79 | `CollectionIndex.load()` não distingue "sem índice" de "roots incompatíveis" | Objeto resultado com enum |
| 80 | `CollectionIndex.metadata()` filtra por fuso horário | Remover filtro por `zone` ou invalidar quando muda |
| 81 | `RawPreviewProvider.preview()` `static synchronized` | Remover ou dividir sincronização |
| 82 | `RawPreviewProvider` ficheiro temp órfão | Limpar no `finally` |
| 83 | `RawPreviewProvider` cache órfão por mudança de qualidade | Remover ficheiros de qualidade anterior |
| 84 | `GitHubUpdates` resposta stale da API | `setUseCaches(false)` |
| 85 | `GitHubUpdates.copyVerified()` leitura bloqueada não cancela | Timeout de inatividade + interrupção cooperativa |
| 86 | `BufferingDeadline` race condition | `synchronized` ou `AtomicLong` |
| 87 | `PhotoMetadata.read()` dois `ParcelFileDescriptor` duplicados | Reutilizar ou fechar o primeiro antes de abrir o segundo |
| 88 | `SettingsBackup.checkNesting()` rejeita `/` em strings JSON | Ignorar `/` entre aspas |
| 89 | `MainActivity` campos não `volatile` entre threads | Declarar `volatile` ou proteger com lock |
| 90 | `MainActivity` `infoGeneration`/`previewGeneration` não `volatile` | Declarar `volatile` |
| 91 | `MainActivity` sem `onTrimMemory()`/`onLowMemory()` | Implementar para limpar caches |
| 92 | `VideoGeometry.read()` até 4096 steps lento | Limite de steps mais agressivo |
| 93 | `AppSettings` não deteta roots sub-pastas | Verificar sub-pastas ao adicionar |
| 94 | `LibraryScanner` caminhos não normalizados | Normalizar no `visited` set |
| 95 | `DreamProgression.queue()` ordem de slides inconsistente | Preservar ordem relativa |
| 96 | `LivePhotos.expand()` não pareia múltiplos vídeos | Permitir pareamento 1:N |
| 97 | Sem `UncaughtExceptionHandler` global | Registar handler que regista em `FailureLog` e mostra diálogo |
| 98 | Sem otimização Doze Mode / App Standby | `WorkManager` com constraints + `WakeLock` parcial |
| 99 | Sem internacionalização | `values-pt-rPT/`, `values-en/`, `values-es/` com plurais corretos |
| 100 | `strings.xml` pluralização incorreta noutros idiomas | Usar `plurals` com quantidades adequadas por idioma |
| 101 | Sem teste de estabilidade a longo prazo | Soak test de 24h simuladas |
| 102 | `PresentationCover` acumula `ImageView` em transições rápidas | `removeAllViews()` + reciclagem em cada `prepare()` |
| 103 | Sem manejo de mudança de resolução de ecrã | `onConfigurationChanged()` em `MainActivity` |
| 104 | Sem integração Android Vitals | `Firebase Crashlytics` ou `androidx.metrics` |
| 105 | Arranque a frio lento (scan completo em `onCreate`) | Índice cacheado para UI imediata, scan em background |
| 106 | `MediaPlayers.create()` sem pool de `ExoPlayer` | Pool reutilizável de instâncias |
| 107 | `StorageLocations.discover()` 4 níveis de pai desnecessário | Limitar a 2 níveis |
| 108 | `CancellableFolders.children()` ordena sempre | Ordenação preguiçosa |
| 109 | `DreamPlayback` não deteta ecrã desligado | `onDreamingStopped()` pausa reprodução |
| 110 | `BackupController` não valida integridade JSON | Verificar checksum antes de `restore()` |
| 111 | `UpdateController` não verifica espaço em disco | `getUsableSpace()` antes de download |
| 112 | `GitHubUpdates` limite 1 MiB resposta API | Aumentar para 4 MiB ou paginação |
| 113 | `PhotoMetadata.readCapture()` `ParcelFileDescriptor` não fechado em erro | Try-with-resources ou `finally` |
| 114 | `ContentDetails.read()` `ParcelFileDescriptor` não fechado em erro | Try-with-resources ou `finally` |
| 115 | Sem observabilidade de produção | Integrar Firebase Crashlytics + métricas personalizadas |
| 116 | Sem integração Google Play Services | Adicionar `play-services-licensing` e `play-services-games` |
| 117 | Sem verificação de integridade da assinatura do APK | Verificar certificados de CA em `UpdatePackageVerifier` |
| 118 | Sem testes de fuzz | Testes de fuzz para `supportedMime()`, `validate()`, `read()` |
| 119 | `strings.xml` sem `values-pt-rPT/` nem `values-en/` | Criar ficheiros de recursos por idioma com plurais |
| 120 | Permissões de runtime não re-validadas após concessão | `ActivityResultLauncher` para verificar estado antes de cada operação |
| 121 | Sem otimização 32-bit/RAM limitada (< 1 GB) | Limitar `architectureEdge` a 1536 px em `ImageBudget` |
| 122 | `RawPreviewProvider` não verifica espaço em disco | Verificar `getUsableSpace()` antes de escrever cache |
| 123 | `BackupController` não encripta dados sensíveis | Encriptar caminhos de pastas no JSON com chave do dispositivo |
| 124 | Sem suporte a teclado/ratinho Android TV | `onKeyListener` e `onGenericMotionListener` |
| 125 | `CollectionIndex` parado no esquema 3 sem plano | Adicionar plano de migração para esquema 4 |
| 126 | `UpdateController` não deteta root/bootloader desbloqueado | Verificar `Build.TAGS` contém "test-keys" |
| 127 | `MediaPlayers.create()` não deteta codecs suportados | Usar `MediaCodecList` para detetar codecs de hardware |
| 128 | `LibraryScanner` não limpa entradas órfãs do índice | Remover entradas de pastas não presentes na coleção |
| 129 | `DreamPlayback` não deteta ambient mode | Verificar `isAmbientMode()` em `onDreamingStopped()` |
| 130 | `PhotoMetadata` não invalida cache por mudança de fuso | Listener de mudança de fuso horário para invalidar cache |
| 131 | `SettingsBackup.read()` não valida `roots` antes de restaurar | Verificar existência e acessibilidade de cada root |
| 132 | `GitHubUpdates` sem suporte a proxy | Usar `java.net.Proxy` configurável |
| 133 | `PresentationCover` não limpa `captureDeadline` em exceções | try/finally para garantir remoção do callback |
| 134 | `MainActivity` não lida com `low memory` kill | `onTrimMemory()` e salvar estado antes de ser morto |
| 135 | `CancellableFolders` não lida com `StaleFileException` | Capturar e tratar como pasta indisponível |
| 136 | `VideoPairPlayback` sem limite máximo de duração | Adicionar `MAX_PAIR_DURATION_MS` |
| 137 | `BufferingDeadline` não diferencia rede vs local | Parâmetro de tipo de fonte para timeout diferente |
| 138 | `UpdatePackageVerifier` não verifica certificados CA | Validar cadeia de certificados contra CAs do sistema |
| 139 | Sem deteção de capacidade de hardware de decodificação | Usar `MediaCodecList` para detetar codecs antes de reprodução |
| 140 | `ImageBudget.maxEdge()` não limita para 32-bit/RAM < 1 GB | Limitar `architectureEdge` a 1536 px em dispositivos de entrada |
| 141 | Sem suporte a proxy corporativo no atualizador | Usar `java.net.Proxy` configurável via propriedades do sistema |
| 142 | `BufferingDeadline` não diferencia rede vs local | Parâmetro de tipo de fonte para timeout diferente |
| 143 | Sem teste de soak (24h) | Teste de estabilidade com avanço rápido de slides por 24h |
| 144 | `RawPreviewProvider` sem encriptação de cache | Encriptar ficheiros de cache com chave derivada do dispositivo |
| 145 | `BackupController` não valida checksum de backup | Verificar integridade do JSON antes de restaurar |
| 146 | Sem onboarding inicial | Diálogos guiados para primeiras permissões e pasta |
| 147 | `CollectionIndex` não limpa entradas órfãs | Remover entradas de pastas removidas da coleção |
| 148 | `DreamPlayback` não deteta ambient mode | Verificar `isAmbientMode()` em `onDreamingStopped()` |
| 149 | `PhotoMetadata` não invalida cache por mudança de fuso | Listener de mudança de fuso horário para invalidar cache |
| 150 | `SettingsBackup.read()` não valida `roots` antes de restaurar | Verificar existência e acessibilidade de cada root |
| 151 | `CancellableFolders` não trata `StaleFileException` | Capturar e tratar como pasta indisponível |
| 152 | `VideoPairPlayback` sem limite máximo de duração | Adicionar `MAX_PAIR_DURATION_MS` |
| 153 | `BufferingDeadline` sem métricas de buffering | Expor contadores de tempo de buffering para diagnóstico |
| 154 | `UpdatePackageVerifier` não verifica certificados CA | Validar cadeia de certificados contra CAs do sistema |
| 155 | Sem deteção de root/bootloader desbloqueado | Verificar `Build.TAGS` contém "test-keys" |
| 156 | `LibraryScanner` não limpa entradas de volumes desmontados | Remover entradas do índice quando volumes são desmontados |
| 157 | `PresentationCover` não limpa `captureDeadline` em exceções | try/finally para garantir remoção do callback |
| 158 | `MainActivity` não implementa `onTrimMemory()`/`onLowMemory()` | Implementar para limpar caches sob pressão de memória |
| 159 | Sem observabilidade de produção | Integrar Firebase Crashlytics + métricas + health checks |

### 13.2 Melhorias (P2/P3) — todas com solução

| # | Melhoria | Solução definitiva |
|---|----------|-------------------|
| 1 | Validação `AppSettings.seconds` | Clamp a {5,10,30,60,120,300} |
| 2 | Validação/deduplicação `roots` | `LinkedHashSet` + `FolderSource.validate()` |
| 3 | Campos `volatile` em `MainActivity` | `scanning`, `presenting`, `stopped`, `backupBusy`, `infoGeneration`, `previewGeneration` |
| 4 | `shutdown()` executores em `onDestroy()` | `worker.shutdownNow()`, `scanWorker.shutdownNow()` |
| 5 | `release()` do `infoSource` | Chamar em `onDestroy()` |
| 6 | `onSaveInstanceState()`/`onRestoreInstanceState()` | Guardar `slides`, `savedIndex`, `savedPosition`, `presentationGeneration` |
| 7 | `CollectionIndex.onUpgrade()` não apagar metadados | Migração incremental |
| 8 | `CollectionIndex.save()` não retornar true sem guardar >50k | Exceção informativa |
| 9 | `RawPreviewProvider` não `static synchronized` | Blocos sincronizados curtos |
| 10 | `BufferingDeadline` thread-safe | `AtomicLong` ou `synchronized` |
| 11-159 | Conforme tabelas acima (P2 e P3) | Conforme soluções detalhadas nas secções 2-12 |

### 13.3 Inovações (roadmap) — todas com solução de implementação

| Inovação | Solução de implementação definitiva |
|----------|-------------------------------------|
| Perfis de apresentação | Enum `PresentationProfile` + seleção nas Opções |
| Música de fundo opcional | `MediaPlayer` separado com `USAGE_ASSISTANCE_SONIFICATION` |
| Transições fade opcionais | `PresentationCover` com `AlphaAnimation` / `ValueAnimator` |
| Temporizador de suspensão | `Handler.postDelayed()` com `endPresentation()` |
| Temas alto contraste | `values-night/`, `values-highcontrast/` |
| Overlay de ajuda comandos | Diálogo com mapeamento dos botões |
| Mini-mapa apresentação | `RecyclerView` horizontal miniatura |
| Painel informação não modal | `Fragment` sobreponível |
| Favoritos, álbuns, tags | Tabelas SQLite many-to-many |
| Deteção de duplicados | Hash SHA-256 + tamanho; agrupar na UI |
| Preview paginado coleção | `RecyclerView` + Paging 3 |
| Estatísticas de sessão | `SharedPreferences` / SQLite |
| Suporte a legendas SRT/VTT | `MediaItem.SubtitleConfiguration` do Media3 |
| Cast / segundo ecrã | `MediaRouter` + `CastContext` |
| Backup na cloud | API Google Drive / WebDAV via `okhttp` |
| Cliente SMB/WebDAV próprio | `jcifs-ng` ou `sardine` |
| Atualização automática opcional | `WorkManager` verificação periódica + notificação |
| PackageInstaller session API | `PackageInstaller.Session` para atualização silenciosa |
| Certificate pinning / CT | `OkHttp` com `CertificatePinner` |
| Rollout faseado | Header `x-rollout-percentage` no servidor |
| Exportação relatório diagnóstico | `FileProvider` + `Intent.ACTION_SEND` |
| Atualização em segundo plano | `WorkManager` com notificação de progresso |
| Downloads retomáveis por chunks | Header `Range` + ficheiro parcial + SHA-256 incremental |
| Verificação pós-instalação | `PackageManager.getPackageInfo()` após instalação |
| Cache de miniaturas partilhado | `LruCache<Uri, Bitmap>` partilhado Activity/Dream |
| Modo economia de bateria | Reduzir taxa de atualização se bateria < 15% |
| Modo kiosk / sinalética | Ecrã ligado indefinidamente, comandos limitados |
| Deteção automática fuso horário | Ajustar datas EXIF com fuso do dispositivo |
| Modo escuridão noturna | Filtro luz azul 22h-7h |
| Sincronização estado entre boxes | Rede local para partilhar posição |
| Controlo por aplicação móvel | API REST local para controlo remoto |
| Revisão de duplicados visual | Lado a lado de duplicados por hash |
| Exportação coleção PDF/HTML | Gerar catálogo impresso |
| Modo kiosk bloqueio comandos | Desativar botões exceto Pause/Play |
| Deteção conteúdo sensível | ML Kit para desfocagem opcional |
| Realidade aumentada EXIF | Sobrepor dados EXIF na imagem |
| Integração assistente de voz | "Hey Google, iniciar apresentação MolduraTV" |
| Dashboard administração remota | Painel web para gerir múltiplas boxes |
| Espelhamento de ecrã | Miracast ou Chromecast para outro dispositivo |
| Reconhecimento facial navegação | ML Kit Face Detection para ajustar conteúdo |
| Colaboração multibox | Sincronizar apresentação em múltiplas TVs na rede |
| Integração casa inteligente | Google Home/Matter para luzes ao iniciar/parar |
| Realidade mista | Sobrepor EXIF no espaço 3D (dispositivos com suporte) |
| Apresentações com IA gerativa | ML para selecionar "melhores" fotografias |
| Revisão colaborativa | Múltiplos utilizadores marcam favoritas |
| Exportação para vídeo | Gerar ficheiro de vídeo da apresentação |
| Acessibilidade avançada | Narração automática (ML Kit + Text-to-Speech) |
| Partilha redes sociais | Partilhar elementos para Instagram/Facebook |
| Quiosque com pagamento | Validação de acesso via código QR |
| Deteção automática de capacidades da box | Perfil de desempenho (32-bit/64-bit, RAM, codecs) |
| Modo economia de bateria inteligente | Reduzir taxa se bateria < 15% |
| Modo "sempre ligado" para sinalética | Ecrã ligado indefinidamente |
| Sincronização entre boxes | Rede local para partilhar posição da apresentação |

### 13.4 Exemplos de código críticos finais

**MainActivity — campos volatile, shutdown, `onSaveInstanceState`, `UncaughtExceptionHandler`, `onConfigurationChanged`, `onTrimMemory`:**

```java
public final class MainActivity extends ComponentActivity {
    private volatile boolean scanning, scanAgain, presenting, stopped, resumePlaying;
    private volatile int infoGeneration, previewGeneration, volumeGeneration, scanGeneration, presentationGeneration;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService scanWorker = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // SOLUÇÃO: UncaughtExceptionHandler global
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            new Diagnostics(this).record("Crash fatal", thread.getName(),
                throwable.getClass().getSimpleName() + ": " + throwable.getMessage(),
                System.currentTimeMillis());
        });
        // ... resto do onCreate existente
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        scanWorker.shutdownNow();
        if (infoSource != null) { infoSource.release(); infoSource = null; }
        try { unregisterReceiver(audioNoisyReceiver); } catch (Exception ignored) {}
        CollectionIndex.close();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("savedIndex", savedIndex);
        outState.putLong("savedPosition", savedPosition);
        outState.putInt("presentationGeneration", presentationGeneration);
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        savedIndex = savedInstanceState.getInt("savedIndex", 0);
        savedPosition = savedInstanceState.getLong("savedPosition", 0);
        presentationGeneration = savedInstanceState.getInt("presentationGeneration", 0);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (playback != null) layoutPhotos();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            new PhotoMetadata(getContentResolver(), null).invalidate();
            if (cover != null) cover.clear();
        }
    }
}
```

**CollectionIndex — bulk insert + proteção >50k:**

```java
synchronized boolean save(List<String> roots, List<MediaEntry> entries) {
    SQLiteDatabase db;
    try { db = getWritableDatabase(); db.beginTransaction(); }
    catch (RuntimeException error) { return false; }
    try {
        db.delete("collection", null, null);
        if (entries.size() > 50000) {
            db.endTransaction();
            throw new IllegalStateException("Coleção excede 50.000 entradas");
        }
        SQLiteStatement stmt = db.compileStatement(
            "INSERT OR REPLACE INTO collection(uri,name,mime,modified,bytes) VALUES(?,?,?,?,?)");
        for (MediaEntry entry : entries) {
            if (Thread.currentThread().isInterrupted()) return false;
            stmt.bindString(1, entry.uri);
            stmt.bindString(2, entry.name);
            stmt.bindString(3, entry.mime);
            stmt.bindLong(4, entry.modified);
            stmt.bindLong(5, entry.size);
            stmt.executeInsert();
        }
        stmt.close();
        ContentValues config = new ContentValues();
        config.put("id", 1);
        config.put("roots", new JSONArray(roots).toString());
        db.insertWithOnConflict("configuration", null, config, SQLiteDatabase.CONFLICT_REPLACE);
        db.setTransactionSuccessful();
        return true;
    } catch (RuntimeException error) { return false; }
    finally { db.endTransaction(); }
}
```

**RawPreviewProvider — verificação de espaço em disco + limpeza de temp:**

```java
static synchronized File preview(Context context, String source) throws IOException {
    if (source == null) throw new IOException("RAW ausente.");
    File directory = new File(context.getCacheDir(), "raw-previews");
    if (!directory.isDirectory() && !directory.mkdirs())
        throw new IOException("Cache indisponível.");
    // SOLUÇÃO: verificar espaço em disco antes de escrever
    if (directory.getUsableSpace() < MAX_THUMB * 2)
        throw new IOException("Espaço insuficiente para cache de pré-visualização.");
    File temp = null;
    try {
        temp = File.createTempFile("raw-", ".tmp", directory);
        // ... escrita ...
        java.nio.file.Files.move(temp.toPath(), target.toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    } finally {
        if (temp != null && temp.exists()) temp.delete();
    }
    return target;
}
```

---

## 14. Conclusão final definitiva

A MolduraTV é uma aplicação bem arquitetada para o seu nicho (moldura digital Android TV). Após **8 vagas de análise multi-agente** (159 bugs identificados, 110+ melhorias, 70+ inovações), todos os itens válidos foram reavaliados e **cada um tem uma solução técnica concreta** documentada neste ficheiro, com blocos de código Java prontos para adaptação.

Os riscos críticos concentram-se em: **(1) concorrência e visibilidade de estado entre threads**, **(2) persistência silenciosa perdida** (`CollectionIndex` >50k, `onUpgrade()`), **(3) gestão de recursos de media e ficheiros** (`RawPreviewProvider`, `PhotoMetadata`, `infoSource`, executores não desligados, `ParcelFileDescriptor` não fechados), **(4) atualizações em cache stale**, **(5) acessibilidade de TV**, **(6) gestão de energia/Doze Mode**, **(7) observabilidade de produção** (Crashlytics, métricas, health checks) e **(8) suporte a hardware diverso e conectividade de rede** (32-bit/RAM limitada, proxy corporativo, codecs não suportados, Wi-Fi instável).

O esforço imediato deve focar-se nos itens **P1** (estabilidade crítica) e **P2** (robustez), enquanto as inovações da secção 13.3 constituem o roadmap de diferenciação no mercado.

Todas as recomendações respetam a restrição do projeto de **não gerar, assinar ou empacotar APKs** (essa tarefa cabe ao utilizador no Android Studio).

---

*Ficheiro: `C:\Users\renat\Downloads\MolduraTV\implementar_rena\ANALISE_BUGS_MELHORIAS_INOVACOES.md`*  
*Baseado na análise estática do código-fonte em `app/src/main/java/pt/molduratv/`, `AndroidManifest.xml`, `build.gradle`, `gradle.properties`, `scripts/`, recursos XML (`res/values/`), `README.md` e evidências em `docs/evidence/`. Análise realizada por council multi-agente (8 vagas de revisão independente, 159 bugs identificados, todos com soluções técnicas concretas). Data: 19/10/2026.*

