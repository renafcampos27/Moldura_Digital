# Análise Multi-Agente e Deliberação do Council — MolduraTV (`moldura_digital` v0.12.0)

**Projeto:** `C:\Users\renat\Downloads\MolduraTV` (`pt.molduratv`, `versionCode 13`, `versionName 0.12.0`)  
**Ficheiro de entrega:** `C:\Users\renat\Downloads\MolduraTV\implementar_rena\ANALISE_COUNCIL_MULTI_AGENTE_0_12_0.md`  
**Método:** Execução em paralelo de **4 Agentes Especialistas** sobre 100% da árvore de código (`app/src/main`, `app/src/test`, `app/src/androidTest`, `scripts/`, `docs/`, `build.gradle`), seguida de **deliberação cruzada do Council** com validação linha a linha nos ficheiros-fonte.  
**Conformidade `AGENTS.md`:** Nenhuma tarefa de empacotamento (`assemble*`, `bundle*`, `package*`, `install*`) foi executada e nenhum APK foi gerado.

---

## 1. Resumo Executivo do Council

A arquitetura da **MolduraTV v0.12.0** destaca-se positivamente pela separação entre regras de negócio puras (testáveis na JVM) e integração Android/Media3. No entanto, a auditoria linha a linha pelos 4 agentes especialistas e a verificação cruzada do Council revelaram:

1. **Erros factuais na 5ª vaga dos relatórios anteriores (`#61`–`#96`):** 6 itens reportados anteriormente são **Falsos Positivos** (como `#64`, `#67`, `#68`, `#85`, `#87`, `#88`, `#89`) porque o código já faz `shutdownNow()`, já usa `volatile` nos tokens de geração partilhados, corre todos os callbacks do ExoPlayer na Main Thread e já ignora `/` dentro de strings JSON em `SettingsBackup.checkNesting()`.
2. **Bugs críticos e altos inéditos (ou subdiagnosticados) descobertos nesta sessão:**
   - **Congelamento perpétuo do Protetor de Ecrã (`DreamPlayback.java:79, 99, 121`):** Ao contrário do que foi diagnosticado antes (*"fica apenas sem som"*), a perda de foco de áudio coloca `setPlayWhenReady(false)` nos leitores ExoPlayer, o que **congela também o temporizador de fotografias e vídeos em `STATE_READY`** sem nunca disparar `armTimeout()` (que só vigia `STATE_BUFFERING`). Além disso, `DreamPlayback` e `MainActivity` roubam foco de áudio ao sistema mesmo com `settings.muted == true` ou ao exibir apenas fotografias.
   - **Timeout imediato (0 ms) após falha em `MainActivity.skipFailed()` (`MainActivity.java:886-908`):** Nos dois ramos de substituição *in-place* (fallback de Motion Photo para JPEG e substituição de par pela 2ª foto), `mainDeadline.reset()` não é chamado, fazendo com que a foto substituta sofra timeout instantâneo ao entrar em `STATE_BUFFERING`.
   - **Bug visual no botão `"Todos / Nenhum"` de `FilterDialog` (`FilterDialog.java:36-48`):** O botão limpa `selected` e chama `listView.setItemChecked(i, all)`, mas não atualiza o array `checks[]` retido internamente pelo `AlertController`. Ao fazer scroll com o D-pad na TV nas listas de proporções/formatos, o `ArrayAdapter` do Android volta a marcar visualmente as caixas recicladas.
   - **Revogação indevida / fuga de permissões SAF (`MainActivity.java:339` vs `BackupController.java:190` e `GrantRetention.java:22`):** Remover uma pasta em `MainActivity.manageFolders()` chama `releasePersistableUriPermission` diretamente sem passar por `GrantRetention.needed()`.
   - **Deduplicação cega a Motion Photos em `SessionRecovery.onlyNew()` (`SessionRecovery.java:37-40`):** Como `MediaEntry.asMotionVideo()` partilha o mesmo `uri` da fotografia original, `onlyNew()` descarta o vídeo incorporado (ou a foto) quando o par já existe na sessão.
   - **Tripla abertura de ficheiro e duplo parsing EXIF por fotografia (`PhotoMetadata.java:83, 127-136`) + ausência de cache para `motionVideo` (`PhotoMetadata.java:36`).**

---

## 2. Composição do Multi-Agente e do Council

| Agente | Especialidade | Âmbito Auditado |
|---|---|---|
| **Agente 1** | Reprodução, ExoPlayer, Pares de Vídeo, UI/TV, D-Pad e DreamService | `MainActivity`, `DreamPlayback`, `MolduraDreamService`, `DreamProgression`, `VideoPairPlayback`, `PhotoSlides`, `MediaPlayers`, `PresentationCover`, `BufferingDeadline`, `FilterDialog`, `FilterPreview`, `ContentDetails`, `ScreensaverSettings` |
| **Agente 2** | Armazenamento, SAF, SQLite, Metadados EXIF/Vídeo, RAW e Live/Motion Photos | `LibraryScanner`, `LocalFolders`, `CancellableFolders`, `FolderSource`, `StorageController`, `StorageLocations`, `StorageWatcher`, `CollectionIndex`, `CollectionOrder`, `SessionPreparer`, `SessionRecovery`, `PhotoMetadata`, `CaptureDates`, `VideoGeometry`, `MotionPhotos`, `LivePhotos`, `RawPreviewProvider`, `ImageBudget`, `HeaderBudget`, `MediaEntry`, `PlaybackFilter` |
| **Agente 3** | Segurança, Privacidade, Backup/Restauro, Grants SAF e Atualizador GitHub | `AndroidManifest.xml`, `res/xml/*`, `AppSettings`, `SettingsBackup`, `BackupController`, `GrantRetention`, `UpdateController`, `GitHubUpdates`, `ReleaseUpdate`, `UpdatePackageVerifier`, `UpdateIdentity`, `Diagnostics`, `FailureLog` |
| **Agente 4** | Qualidade, Testes Unitários/Instrumentados, Build/R8, Scripts e Docs | `build.gradle`, `app/build.gradle`, `proguard-rules.pro`, `scripts/*.ps1`, `docs/*.md`, `README.md`, 23 classes em `app/src/test`, 9 classes em `app/src/androidTest` |

---

## 3. Veredito do Council sobre a 5ª Vaga Anterior (`#61` a `#96`)

O Council auditou todas as afirmações `#61`–`#96` de `ANALISE_BUGS_MELHORIAS_INOVACOES.md` diretamente contra o código-fonte da v0.12.0:

| # | Afirmação na 5ª Vaga | Veredito do Council | Evidência Exata (`ficheiro:linha`) |
|---|---|---|---|
| **#61** | `MediaEntry.supportedMime()` usa `lastIndexOf('.') + 1` sem verificar se existe ponto | **CONFIRMADO** | `MediaEntry.java:31-32`: se `name` não tiver ponto (ex.: `"mp4"`), `lastIndexOf('.')` é `-1`, `substring(0)` usa o nome inteiro como extensão. |
| **#62** | `FolderSource.display()` faz `uri.getPath().substring(6)` sem validar tamanho/prefixo | **CONFIRMADO** | `FolderSource.java:32`: lança `NullPointerException` ou `StringIndexOutOfBoundsException` se `getPath()` for nulo ou `< 6` chars. |
| **#63** | `PhotoMetadata.inspect()` perde `dirty` se `index == null` | **PARCIAL** | `PhotoMetadata.java:48-50, 107-110`: em produção `index` nunca é `null` (`MainActivity.java:95`, `MolduraDreamService.java:43`), mas se `index.saveMetadata(dirty)` falhar no SQLite, `dirty.clear()` descarta os metadados. |
| **#64** | `PhotoMetadata.readVideoInfo()` no `catch` chama `readCapture(entry)` que lança `IOException` não capturada | **FALSO POSITIVO** | `PhotoMetadata.java:73-97, 124`: `readCapture()` captura internamente `IOException \| RuntimeException` (linha 90) e nunca propaga exceções. |
| **#65** | `LocalFolders.scan()` chama `directory.toRealPath()` em `preVisitDirectory`, abortando a árvore se falhar | **CONFIRMADO** | `LocalFolders.java:28`: `IOException` em `preVisitDirectory` não vai para `visitFileFailed` e aborta `Files.walkFileTree` inteiro. |
| **#66** | `StorageWatcher` lê `intent.getData().getPath()` sem null-check | **PARCIAL** | `StorageWatcher.java:15`: já tem ternário `intent.getData() == null ? null : ...` (não há NPE), mas passa `path = null` ao callback. |
| **#67** | `MainActivity` não chama `shutdown()` nos executores `worker` e `scanWorker` | **FALSO POSITIVO** | `MainActivity.java:1103`: `onDestroy()` chama explicitamente `worker.shutdownNow(); scanWorker.shutdownNow();`. |
| **#68** | `MainActivity` guarda `infoSource` (`ExoPlayer`) e nunca chama `release()` nele | **FALSO POSITIVO** | `MainActivity.java:994, 985`: `infoSource = player` é apenas uma referência ao `player` principal, libertado em `releasePlayer()`. |
| **#69** | `UpdateController` não limpa `pendingVersion` após instalação | **PARCIAL** | `UpdateController.java:32-37, 108, 126-146`: `pendingVersion` nunca é posto a `null`, embora `onCreate` por si só não reinvoque o instalador sem o callback de permissão. |
| **#70** | `MainActivity` não sobrescreve `onSaveInstanceState()` | **PARCIAL** | `MainActivity.java:1106-1108`: sobrescreve para `backups` e `updates`, mas não guarda o estado da apresentação (`presenting`, `savedIndex`, `savedPosition`). |
| **#71** | `CancellableFolders.children()` lança `IOException("Pasta indisponível.")` genérica | **CONFIRMADO** | `CancellableFolders.java:15`: não distingue pasta inexistente de falta de permissão (`exists()` vs `canRead()`). |
| **#72** | `PhotoMetadata.cacheKey()` inclui `ZoneId.systemDefault().getId()` | **PARCIAL** | `PhotoMetadata.java:70`: intencional para datas EXIF locais, mas invalida desnecessariamente `ratio` e `motion` (que independem de fuso horário). |
| **#73** | `SettingsBackup.read()` não valida unicidade de `roots` e `BackupController` mostra erro genérico | **PARCIAL** | `SettingsBackup.java:44` já deduplica `roots` com `LinkedHashSet`; confirma-se que `BackupController.java:121-124` engole o detalhe do `IllegalArgumentException`. |
| **#74** | `BufferingDeadline.remaining()` aceita `limit <= 0` | **SEM EFEITO** | `MainActivity.java:628-629` passa sempre a constante `30000`. |
| **#75** | `startPresentation()` tem data race ao copiar `library` | **PARCIAL (Bug lógico, não data race)** | `library` só é mutada na UI thread (`MainActivity.java:227, 257, 348`), mas se `scan()` terminar enquanto `prepareSlides()` corre sobre o índice em cache, `prepareRecoveredSources()` (`:265`) prepara toda a coleção uma segunda vez. |
| **#76** | `CollectionIndex.onUpgrade()` apaga toda a tabela `metadata` | **CONFIRMADO** | `CollectionIndex.java:26`: `db.delete("metadata", null, null)` apaga todos os metadados após `ALTER TABLE`. |
| **#77** | `CollectionIndex.save()` com `> 50 000` entradas apaga configuração e retorna `true` sem guardar nada | **CONFIRMADO** | `CollectionIndex.java:49-52`: apaga `collection` e `configuration` e devolve `true`. |
| **#78** | `CollectionIndex.load()` não distingue "sem índice" de "`roots` alteradas" | **CONFIRMADO** | `CollectionIndex.java:32-34`: ambos os casos devolvem `Collections.emptyList()`. |
| **#79** | `CollectionIndex.metadata()` filtra por `zone`, perdendo `ratio`/`motion` se o fuso mudar | **CONFIRMADO** | `CollectionIndex.java:67-68`: `WHERE uri=? AND modified=? AND bytes=? AND zone=?`. |
| **#80** | `RawPreviewProvider.preview()` é `static synchronized` | **CONFIRMADO** | `RawPreviewProvider.java:26`: bloqueia globalmente até os *cache hits* (`:42`). |
| **#81** | `RawPreviewProvider` deixa `.tmp` órfão se falhar `compress`/`move` | **PARCIAL** | `RawPreviewProvider.java:66`: o `finally` já apaga `temp`, mas ficheiros `.tmp` de *crashes* anteriores nunca são limpos na linha `68` (que só filtra `.jpg`). |
| **#82** | `RawPreviewProvider` acumula ficheiros de `qualityMode` anterior sem limite | **PARCIAL** | `RawPreviewProvider.java:68-69`: ficam na pasta, mas são abrangidos pelo limite global `MAX_CACHE` de 96 MiB. |
| **#83** | `GitHubUpdates` não chama `setUseCaches(false)` | **CONFIRMADO** | `GitHubUpdates.java:21-28`: falta `current.setUseCaches(false)`. |
| **#84** | `GitHubUpdates.copyVerified()` não interrompe `input.read()` bloqueado | **PARCIAL** | `GitHubUpdates.java:23, 78`: `readTimeout` limita o bloqueio a 20s, mas `disconnect()` faz `input.read()` lançar `SocketException`/`IOException` em vez de `CancellationException`. |
| **#85** | `BufferingDeadline` não é thread-safe entre threads do ExoPlayer | **FALSO POSITIVO** | `MainActivity.java:537, 628, 689, 781`: todos os listeners do ExoPlayer e acessos a `BufferingDeadline` correm na Main Thread. |
| **#86** | `PhotoMetadata.read()` abre 2 `ParcelFileDescriptor` para o mesmo ficheiro | **CONFIRMADO (Abre 3!)** | `PhotoMetadata.java:83, 127, 128, 134`: abre 1 em `readCapture()`, 1 para `BitmapFactory` e 1 para `ExifInterface` (3 descritores por foto!). |
| **#87** | `SettingsBackup.checkNesting()` rejeita `/` dentro de strings JSON (caminhos/URLs) | **FALSO POSITIVO** | `SettingsBackup.java:116-121`: o ramo `else if (value == '\'' \|\| value == '/')` só corre quando `quoted == false`. |
| **#88** | `MainActivity` acede a `scanning`, `presenting`, `stopped`, `backupBusy` de várias threads sem `volatile` | **FALSO POSITIVO** | `MainActivity.java`: todas as leituras e escritas desses 4 campos ocorrem exclusivamente na UI thread (`handler.post`). |
| **#89** | `MainActivity` acede a `infoGeneration` e `previewGeneration` sem `volatile` | **FALSO POSITIVO** | `MainActivity.java:58-59`: `previewGeneration` **já é `volatile`** na linha 59, e `infoGeneration` só é acedido na UI thread (`:995, 1005, 1011, 1026`). |
| **#90** | `MainActivity` não implementa `onTrimMemory()` / `onLowMemory()` | **CONFIRMADO** | `MainActivity.java` e `MolduraDreamService.java`: nenhum liberta caches sob pressão de memória. |
| **#91** | `VideoGeometry.read()` itera até 4096 steps | **PARCIAL** | `VideoGeometry.java:34, 52-53`: limitado por `HeaderBudget` a 4 MiB e 1s, mas 1s por vídeo sem cabeçalho ainda atrasa lotes grandes. |
| **#92** | `AppSettings` não deteta `roots` que são subpastas umas das outras | **CONFIRMADO** | `AppSettings.java:33-36`, `MainActivity.java:194-198`: só verifica igualdade literal de string. |
| **#93** | `LibraryScanner` não cruza caminhos `file://` e `content://` ou aliases no `visited` set | **CONFIRMADO** | `LibraryScanner.java:16, 32`: `localVisited` e `visited` são disjuntos. |
| **#94** | `DreamProgression.queue()` acumula slides em `pending` após múltiplos refreshes | **PARCIAL** | `DreamProgression.java:14`: se `collection()` correr várias vezes durante o mesmo slide, `pending` retém itens de refreshes intermédios. |
| **#95** | `LivePhotos.expand()` exige 1 imagem e 1 vídeo por chave base | **POR DESIGN** | `LivePhotos.java:6, 22`: regra intencional contra exportações ambíguas. |
| **#96** | `LivePhotos.key()` falha em URIs `content://` cujos segmentos não terminam em `entry.name` | **CONFIRMADO** | `LivePhotos.java:56`: falha em DocumentProviders com IDs opacos ou codificação distinta. |

---

## 4. Novos Bugs Confirmados pelo Council (Inéditos ou Reclassificados)

### 4.1 Reprodução, Áudio, ExoPlayer e Protetor de Ecrã (`DreamPlayback` e `MainActivity`)

#### `[BUG-C01]` **CRÍTICO** — Perda de foco de áudio congela eternamente o Protetor de Ecrã (inclusive em fotografias e no modo sem som) e rouba foco a apps de música
- **Local:** `DreamPlayback.java:79, 81, 98-100, 119-121, 129` e `MainActivity.java:502-505, 605-610`
- **Detalhe técnico:**
  1. Em `DreamPlayback.java:79` (`left.setAudioAttributes(MediaPlayers.audio(), true)`) e `MainActivity.java:502, 605`, o ExoPlayer pede `AUDIOFOCUS_GAIN` ao Android **mesmo quando `settings.muted == true` ou quando o slide é uma fotografia estática**. Se o utilizador estiver a ouvir Spotify/Rádio na TV e a moldura ou o protetor de ecrã arrancar em modo mudo, a música da TV é interrompida.
  2. Em `DreamPlayback.java:99`, quando ocorre `PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS` ou `AUDIO_BECOMING_NOISY`, o listener define `focusAllowed = false; sync();`.
  3. Na linha `121`, `left.setPlayWhenReady(begun && focusAllowed)` passa a `false`. No ExoPlayer, `playWhenReady = false` **pausa também o `ImageRenderer` (temporizador da fotografia) e os vídeos**. Como o player permanece em `Player.STATE_READY` (não está em `STATE_BUFFERING`), `armTimeout()` (`:135`) nunca é acionado e `STATE_ENDED` nunca ocorre: **o protetor de ecrã fica congelado na mesma imagem para sempre**.
- **Correção:**
  - Só ativar `handleAudioFocus = true` quando `!settings.muted && !entry.isPhoto()` no leitor com o turno audível ativo.
  - Em `DreamPlayback`, se perder o foco de áudio durante um vídeo audível, mutar o volume (`left.setVolume(0); right.setVolume(0);`) mantendo `setPlayWhenReady(begun)` a `true` para que o protetor de ecrã continue a avançar visualmente.

#### `[BUG-C02]` **ALTO** — Timeout imediato (0 ms) ao substituir item *in-place* em `MainActivity.skipFailed()`
- **Local:** `MainActivity.java:886-908, 628`
- **Detalhe técnico:** Quando o player principal falha por `timeout` (30s em `STATE_BUFFERING`, linha `88`), `mainDeadline` acumula $\ge 30\,000\text{ ms}$. Em `skipFailed()` (`:886`), `mainDeadline.reset()` **não é invocado**. Se a falha acionar o fallback de Motion Photo para fotografia estática (`:894-900`) ou a substituição de um par de fotos pela segunda foto (`:905-907`), o código faz `player.replaceMediaItem(index, ...)` e `player.prepare()` sem passar por `transitionTo()` nem `releasePlayer()`. No instante em que o player entra em `STATE_BUFFERING` para carregar a foto substituta, `refreshTimeouts()` (`:628`) calcula `mainDeadline.remaining(..., 30000) == 0` e dispara `handler.postDelayed(timeout, 0)`, descartando imediatamente a foto substituta como falhada!
- **Correção:** Chamar `mainDeadline.reset();` antes de `player.prepare(); refreshTimeouts();` nas linhas `899` e `907`.

#### `[BUG-C03]` **MÉDIO** — `DreamPlayback` ignora a opção `"Preencher com corte"` (`settings.crop`) e reduz a nitidez (`ImageBudget`) em slides individuais
- **Local:** `DreamPlayback.java:39, 79, 168-177, 180` e `MediaPlayers.java:15`
- **Detalhe técnico:**
  - `DreamPlayback.view()` (`:39`) fixa `RESIZE_MODE_FIT` e `layout()` (`:168-177`) nunca aplica `RESIZE_MODE_ZOOM` quando `settings.crop == true` (ao contrário de `MainActivity.java:831-832`).
  - Na linha `79`, `MediaPlayers.create(context, settings.layoutMode, settings.qualityMode)` passa `settings.layoutMode` (`AUTOMATIC`) mesmo quando `!slide.paired()`, fazendo `MediaPlayers.java:15` calcular `ImageBudget.maxEdge(..., paired=true, ...)`, dividindo a RAM do bitmap por `8` em vez de `5` (Automático) ou `3` (Nativo).
  - Além disso, `DreamPlayback.view()` não ativa `setKeepContentOnPlayerReset(true)`, causando *flash* preto em todas as trocas de slide.

#### `[BUG-C04]` **MÉDIO** — `ContentDetails` mostra `"Duração: 0:10"` em fotografias e soma `+1:00` (`1:10`) na fotografia da direita
- **Local:** `MainActivity.java:718, 996-997` e `ContentDetails.java:14-16`
- **Detalhe técnico:** Na linha `718`, `MainActivity` adiciona `+ 60_000` ms ao `imageDurationMs` do `companion` para evitar que a foto da direita termine antes da esquerda. Ao abrir `"Informação"` (`showContentInfo`, `:996-997`), passa `player.getDuration()` e `companion.getDuration()` a `ContentDetails.tracks()`. O utilizador vê uma duração de vídeo artificial para fotografias estáticas e vê sempre mais 1 minuto na foto da direita. Adicionalmente, para vídeos com $\ge 60$ minutos, `ContentDetails.java:16` (`%d:%02d`) não formata horas (`%d:%02d:%02d`).
- **Correção:** Em `ContentDetails.tracks()`, omitir a linha `"Duração: ..."` quando `entry.isPhoto()` for `true` e formatar horas quando `total >= 3600`.

#### `[BUG-C05]` **MÉDIO** — Duas instâncias de `MainActivity` dessincronizam `AppSettings` ao configurar o Protetor de Ecrã no sistema
- **Local:** `res/xml/moldura_dream.xml:3`, `AndroidManifest.xml:24`, `MainActivity.java:92, 1079-1085`
- **Detalhe técnico:** `moldura_dream.xml` define `android:settingsActivity="pt.molduratv.MainActivity"` e a Activity tem `launchMode` predefinido (`standard`). Se o utilizador abrir as definições de protetor de ecrã do sistema a partir da `MainActivity #1` e clicar em "Configurar" nas definições do Android TV, o sistema cria uma `MainActivity #2`. Ao voltar à `MainActivity #1`, `onStart()` (`:1079`) não recarrega `settings`, sobrescrevendo as alterações feitas em `MainActivity #2`.
- **Correção:** Definir `android:launchMode="singleTop"` em `AndroidManifest.xml:24` e recarregar `settings = new AppSettings(this)` em `onStart()` / `onNewIntent()`.

#### `[BUG-C06]` **BAIXO** — Código morto em `MainActivity.dropCompanion()` e corrida de `transitionBusy` em `next()`
- **Local:** `MainActivity.java:855-876` e `MainActivity.java:1059-1071`
- **Detalhe técnico:** Em `dropCompanion()`, o `if (!slide.first.isPhoto()) { ... return; }` (`:855-864`) torna inalcançáveis as linhas `868-872` e o ramo falso do ternário na linha `875`. Em `next()` (`:1062-1067`), quando `recoveredSlides` não está vazio, `transitionBusy` é forçado a `false` na linha `1067` mesmo que uma captura `PresentationCover` já estivesse em execução.

---

### 4.2 UI Android TV, Foco D-Pad e Diálogos

#### `[BUG-C07]` **ALTO** — Botão `"Todos / Nenhum"` em `FilterDialog` não atualiza `checks[]`, voltando a marcar caixas ao fazer scroll com o D-Pad
- **Local:** `FilterDialog.java:36-38, 45-48`
- **Detalhe técnico:** `.setMultiChoiceItems(labels, checks, ...)` guarda a referência ao array `checks[]` no `AlertController`. Sempre que o utilizador faz scroll vertical com o D-pad na TV (nas listas de 11 proporções ou 12 formatos), o `getView()` do `AlertController` lê `checks[position]` e chama `listView.setItemChecked(position, checks[position])`. Como o listener de `"Todos / Nenhum"` na linha `47` atualiza `selected` e chama `setItemChecked(i, all)` mas **nunca atualiza `checks[i] = all`** (nem o listener da linha `38` atualiza `checks[which] = checked`), fazer scroll reverte visualmente os checkboxes das linhas recicladas!
- **Correção:** Na linha `38`, adicionar `checks[which] = checked;`; na linha `47`, adicionar `Arrays.fill(checks, all);` antes do ciclo `for`.

#### `[BUG-C08]` **ALTO** — Roubo de foco D-Pad no fim do scan e perda de foco quando os controlos se ocultam
- **Local:** `MainActivity.java:82, 264`
- **Detalhe técnico:**
  - Na linha `264`, `if (!library.isEmpty()) playButton.requestFocus(); else addButton.requestFocus();` executa sempre que um scan termina, roubando o foco a quem estava a navegar em `"Opções"`, `"Diagnóstico"` ou `"Atualizações"`, e corre mesmo com `presenting == true`.
  - Na linha `82`, o runnable `hideControls` esconde `controls` e `infoButton` (`View.GONE`) sem devolver o foco a `playback.requestFocus()`.

---

### 4.3 Armazenamento, SAF, Indexação SQLite e Metadados

#### `[BUG-C09]` **ALTO** — `SessionRecovery.onlyNew()` descarta o vídeo incorporado (ou a foto) de Motion Photos
- **Local:** `SessionRecovery.java:35-45` e `MediaEntry.java:29`
- **Detalhe técnico:** `MediaEntry.asMotionVideo()` cria a entrada de vídeo da Motion Photo mantendo **exatamente o mesmo `entry.uri`** da fotografia original (`motionVideo = true`). Em `SessionRecovery.onlyNew()` (`:37, 40`), o conjunto `known` indexa apenas `slide.first.uri` e `slide.second.uri`. Se a fotografia já estiver em `existing` (ou num slide anterior), a parte de vídeo (`motionVideo = true`) é tratada como duplicada e descartada silenciosamente!
- **Correção:** Indexar em `known` a chave composta `entry.uri + "#" + entry.motionVideo`.

#### `[BUG-C10]` **ALTO** — `PhotoMetadata.inspect()` não faz cache de `entry.motionVideo`, sondando cada vídeo Motion Photo duas vezes por preparação
- **Local:** `PhotoMetadata.java:36` e `SessionPreparer.java:38, 52`
- **Detalhe técnico:** Na linha `36` de `PhotoMetadata.java`, `if (entry.motionVideo) return readVideoInfo(entry);` retorna antes da cache em memória e do SQLite. Como `SessionPreparer.prepare()` chama `metadata.ratio(entry)` no filtro (linha `38`) e `PhotoSlides.arrange()` volta a chamar `metadata.ratio(entry)` (linha `52`), cada vídeo de Motion Photo sofre **duas sondagens completas** (`VideoGeometry` + `MediaMetadataRetriever`).
- **Correção:** Incluir `entry.motionVideo` em `cacheKey(entry)` e cachear o resultado em `cache`.

#### `[BUG-C11]` **ALTO** — `PhotoMetadata.currentVersion()` executa milhares de queries IPC SAF redundantes e `read()` abre 3 `ParcelFileDescriptor` por fotografia
- **Local:** `PhotoMetadata.java:37, 53-68, 75, 83, 126-149`
- **Detalhe técnico:**
  1. `inspect()` (`:37`) e `readCapture()` (`:75`) chamam `currentVersion(entry)` **antes** de verificar a cache em memória (`:40`) e o `CollectionIndex` (`:42`), executando um `resolver.query()` IPC Binder por cada ficheiro SAF mesmo quando `entry.modified > 0 && entry.size > 0` já vieram do `LibraryScanner` ou do `CollectionIndex`.
  2. Para cada foto não cacheada, `read(entry)` (`:127-136`) chama `readCapture(entry)` (abre o 1º FD e faz parse EXIF), abre o 2º FD em `entry.playbackUri()` (que para ficheiros RAW força `RawPreviewProvider` a descodificar e comprimir um JPEG completo na cache só para ler `inJustDecodeBounds`!) e abre o 3º FD em `entry.uri` para criar um segundo `ExifInterface` e reler `exifCapture(exif)` na linha `142`.

#### `[BUG-C12]` **MÉDIO** — `CancellableFolders` e `LocalFolders` executam `File.isDirectory()` dentro do comparador do `sort()` ($O(N \log N)$ syscalls e risco de `IllegalArgumentException`) e na UI Thread
- **Local:** `CancellableFolders.java:22-23`, `LocalFolders.java:19`, `StorageController.java:90, 167, 171`
- **Detalhe técnico:** `Comparator.comparing((File f) -> !f.isDirectory())` invoca `stat()` em cada comparação do TimSort; se um diretório num volume USB mudar de estado durante o sort, viola o contrato do `Comparator` e lança `IllegalArgumentException`. Depois, `StorageController.java:171` volta a chamar `child.isDirectory()` na UI thread para cada item listado.

#### `[BUG-C13]` **MÉDIO** — `StorageLocations.discover()` pode subir até `"/"` em montagens com menos de 4 níveis de profundidade
- **Local:** `StorageLocations.java:40-41` e `SessionRecovery.java:12-13`
- **Detalhe técnico:** O ciclo `for (int parent = 0; parent < 4 && volume != null; parent++) volume = volume.getParentFile();` assume a profundidade padrão `/storage/<UUID>/Android/data/<pkg>/files`. Em firmwares de boxes Android TV que montam volumes em caminhos mais curtos (ex.: `/mnt/usb/files`), subir 4 níveis atinge `"/"`. Combinado com `SessionRecovery.inside()` (`:12`), onde `volumePath = "/"` produz `root = ""` e faz match a todos os caminhos `file:///...`, isto pode expor ou limpar toda a árvore local.

---

### 4.4 Segurança, Permissões SAF, Backup, Definições e Atualizador

#### `[BUG-C14]` **ALTO** — Remoção de pasta em `MainActivity.manageFolders()` revoga URI Permission sem consultar `GrantRetention.needed()`
- **Local:** `MainActivity.java:338-340` vs `BackupController.java:190-202` e `GrantRetention.java:10-25`
- **Detalhe técnico:** Em `MainActivity.java:339`, ao remover uma pasta da lista, o código chama diretamente `getContentResolver().releasePersistableUriPermission(Uri.parse(root), Intent.FLAG_GRANT_READ_URI_PERMISSION)`. Se esse grant cobria outra subpasta ainda presente em `settings.roots` (ou se havia grants órfãos de escrita/leitura), não usa `GrantRetention.needed()`. Além disso, `GrantRetention.mayCover()` (`:22`) retorna sempre `true` para qualquer `authority` diferente de `com.android.externalstorage.documents`, retendo eternamente grants órfãos do mesmo fornecedor de rede/SAF.

#### `[BUG-C15]` **MÉDIO** — Pré-visualização de restauro de backup omite `"Qualidade das fotografias"` e não mostra os caminhos das pastas a restaurar
- **Local:** `BackupController.java:128-139`
- **Detalhe técnico:** O resumo apresentado ao utilizador em `"Restaurar backup?"` (`:130-138`) mostra todas as definições exceto `photoQuality` (introduzida no esquema 8) e mostra apenas `"Pastas: N pasta(s)"` sem listar quais os caminhos `file://` ou `content://` que passarão a ser varridos pela aplicação.

#### `[BUG-C16]` **MÉDIO** — `AppSettings` não valida `seconds` nem `roots` ao ler `SharedPreferences` e faz dois `apply()` separados em `save()`
- **Local:** `AppSettings.java:16, 32-46`
- **Detalhe técnico:** Enquanto `SettingsBackup.Data` exige `seconds` em `{5, 10, 30, 60, 120, 300}`, `AppSettings` lê `prefs.getInt("seconds", 60)` sem validação. Se o valor em `SharedPreferences` for inválido, `settings.snapshot()` lança `IllegalArgumentException` ao exportar backup ou abrir a prévia de filtros. Em `save()` (`:39` e `:45`), faz duas transações `apply()` separadas em vez de uma única.

---

### 4.5 Qualidade, Testes, Scripts e Documentação

#### `[BUG-C17]` **MÉDIO** — `scripts/test-device.ps1` valida apenas `>= 7` testes (quando existem 39) e pode abortar por output do `adb` em `stderr`
- **Local:** `scripts/test-device.ps1:2, 8, 15` e `scripts/build.ps1:8-17`
- **Detalhe técnico:**
  - `test-device.ps1:15` verifica `[int]$Matches[1] -lt 7`, um valor histórico da v0.2.0, quando existem **39 `@Test`** em `app/src/androidTest`.
  - `test-device.ps1:8` usa `2>&1` com `$ErrorActionPreference = 'Stop'`, o que no Windows PowerShell 5.1 lança `NativeCommandError` se o `adb` escrever `* daemon not running; starting now *` em `stderr`.
  - `build.ps1:15, 17` não inclui `:app:compileDebugAndroidTestJavaWithJavac` (tarefa apenas de compilação, sem empacotamento, permitida por `AGENTS.md`).

#### `[BUG-C18]` **MÉDIO** — Testes instrumentados poluem o singleton SQLite `CollectionIndex` e `ExpandedMediaTest` só testa upgrade `1 -> 2` (schema atual é `3`)
- **Local:** `IndexAndImageTest.java:21-38`, `ExpandedMediaTest.java:35, 66-72`, `HeaderMetadataTest.java:68`
- **Detalhe técnico:** Os testes escrevem em `CollectionIndex.get(context)` sem limpar com `clearIndex()` em `@Before`/`@After`. Em `ExpandedMediaTest.java:70`, `onUpgrade(db, 1, 2)` não testa o upgrade para a versão `3` atual (`CollectionIndex.java:16`).

#### `[BUG-C19]` **BAIXO** — Contradições documentais por "sedimentação" em `README.md` e `docs/*.md`
- **Local:** `README.md:69, 74, 90, 98, 147`, `docs/PLAN.md:20-34, 43, 129-130`, `docs/LIVE-RAW-DREAM.md:9, 41`, `docs/PLAYBACK-FILTERS.md:29, 35`, `docs/VALIDATION.md:106-141`
- **Detalhe técnico:** O corpo dos documentos afirma que o backup atual é esquema 6 ou 7 e o índice SQLite é versão 2, enquanto os rodapés no fim dos ficheiros indicam esquema 8 e índice versão 3; a tabela de validação em `docs/VALIDATION.md` termina na v0.8.0.

---

## 5. Melhorias Técnicas e de Performance Recomendadas pelo Council

1. **Eliminação de 99% do tráfego IPC SAF em sessões indexadas (`PhotoMetadata.java:37, 75`):**
   - Quando `entry.modified > 0 && entry.size > 0` (já preenchidos por `LibraryScanner` ou `CollectionIndex.load()`), consultar `cache` e `index.metadata(entry)` **antes** de chamar `currentVersion(entry)`. Ganho estimado: de ~10 000 chamadas IPC Binder para **0 chamadas IPC** em coleções SAF já indexadas.
2. **Leitura unificada de metadados fotográficos num único descritor + bypass de geração RAW no `SessionPreparer` (`PhotoMetadata.java:126-149`):**
   - Ler `ExifInterface` uma única vez a partir de `entry.uri` e, para ficheiros RAW (`entry.isRaw()`), obter as dimensões a partir do cabeçalho EXIF / thumbnail EXIF sem invocar `RawPreviewProvider` durante o `SessionPreparer`. As pré-visualizações JPEG de ficheiros RAW passam a ser geradas apenas *just-in-time* quando o slide RAW entra em reprodução.
3. **Inserção em lote com `SQLiteStatement` pré-compilado + Write-Ahead Logging (WAL) + aparagem única por sessão (`CollectionIndex.java:16, 53-60, 77-86`):**
   - Ativar `setWriteAheadLoggingEnabled(true)` para leituras e escritas concorrentes sem bloqueio mútuo entre UI/prévia e scan.
   - Substituir `new ContentValues()` por `SQLiteStatement` em loop e executar o `DELETE ... NOT IN (... LIMIT 50000)` apenas uma vez no final do scan em vez de a cada 256 ficheiros.
   - Se `entries.size() > 50000`, persistir as primeiras 50 000 entradas ordenadas em vez de apagar o índice e a configuração.
4. **Sondagem direta do MP4 incorporado em Motion Photos (`MotionPhotos.java:45-51` + `VideoGeometry.java:38-41`):**
   - Devolver o par `(offset, length)` do MP4 embutido no final do JPEG em `MotionPhotos` e passá-lo ao `FileChannel` de `VideoGeometry.read()`, evitando tentar fazer *sniff* de vídeo no cabeçalho JPEG inicial.
5. **Locking granular por chave SHA-256 em `RawPreviewProvider` (`RawPreviewProvider.java:26, 42`):**
   - Verificar `if (target.exists() && target.length() > 0) return target;` fora de qualquer lock global e sincronizar apenas por chave SHA-256 num `ConcurrentHashMap`.
6. **Preservação de linhas de código no R8 (`app/proguard-rules.pro`):**
   - Adicionar `-keepattributes SourceFile,LineNumberTable` e `-renamesourcefileattribute SourceFile` para que os relatórios em `Diagnostics` / `FailureLog` tenham referências úteis em builds de release.

---

## 6. Inovações Estratégicas para a MolduraTV (Ancoradas no Código Existente)

1. **Modo de Ordem `"Memórias deste Dia"` (`CollectionOrder` + `CaptureDates` + `CollectionIndex`):**
   - Como o índice SQLite v3 já guarda `captured` (timestamp de captura EXIF/vídeo), adicionar uma 5ª opção de ordenação que priorize conteúdos capturados no mesmo dia e mês ($\pm 3$ dias) em anos anteriores, apresentando um discreto indicador `"Há N anos"` na legenda (`caption`).
2. **Controlo e Indicador Visual de Turno de Áudio em Pares de Vídeo (`MainActivity` + `VideoPairPlayback`):**
   - Quando dois vídeos verticais estão em reprodução lado a lado, exibir um subtil indicador visual no vídeo que tem o turno de som ativo (`Phase.LEFT` vs `Phase.RIGHT`) e permitir alternar imediatamente o áudio entre o vídeo esquerdo e o direito com a tecla `DPAD_UP` / botão nos controlos, sem ter de esperar pelo fim do primeiro vídeo.
3. **Ocultar Conteúdo da Apresentação sem Tocar nos Ficheiros (`AppSettings` + `SessionPreparer`):**
   - Fiel à regra de ouro do projeto (nunca modificar nem apagar ficheiros das pastas do utilizador), adicionar nos controlos de reprodução a ação **"Ocultar da moldura"**, que adiciona o `uri` a uma lista local de exclusão reversível em `"Opções → Conteúdos ocultos"` (e incluída no backup JSON).
4. **Painel `"Capacidades da Box e Televisor"` integrado em `Diagnostics`:**
   - Consultar `MediaCodecList` e `Display.HdrCapabilities` diretamente na TV para mostrar: arquitetura (32/64 bits), heap disponível, descodificadores hardware para H.264/HEVC/VP9/AV1, `maxSupportedInstances` (capacidade real da box para descodificar 2 vídeos em simultâneo) e formatos HDR suportados pelo ecrã via HDMI.
5. **Auto-Quarentena Inteligente de Formatos Problemáticos (`FailureLog` + `PlaybackFilter`):**
   - Se `FailureLog` registar 3 falhas consecutivas de descodificação/timeout no mesmo formato de contentor (ex.: `video/x-flv` ou `image/avif` numa box sem codec compatível), sugerir ao utilizador desativar esse formato em `PlaybackFilter`.
6. **Partilha e Restauro de Configuração por QR Code no Ecrã da TV (`SettingsBackup`):**
   - Gerar na TV um QR Code com o payload `SettingsBackup` comprimido (Deflate + Base64) e permitir importar definições/filtros sem depender de pen USB ou seletor de ficheiros SAF da box.

---

## 7. Plano de Implementação Priorizado pelo Council

### Fase P1 — Críticos e Experiência Imediata em TV (Alto Impacto / Baixo Risco)
1. **`[BUG-C01]` Foco de áudio e congelamento do Dream:** Corrigir `DreamPlayback.java:79, 81, 99, 121, 129` e `MainActivity.java:502, 605` (não pedir foco de áudio em fotos ou `muted`; não pausar `playWhenReady` no Dream ao perder foco; adicionar `setHandleAudioBecomingNoisy(true)` no leitor direito).
2. **`[BUG-C02]` Reset de `mainDeadline` em `skipFailed()`:** Adicionar `mainDeadline.reset()` nos dois ramos *in-place* de `MainActivity.java:899, 907`.
3. **`[BUG-C07]` + `[BUG-C08]` Foco D-Pad e `FilterDialog`:** Atualizar `checks[]` em `FilterDialog.java:38, 47`; não roubar foco em `MainActivity.java:264` se o utilizador já estiver noutro controlo; repor `playback.requestFocus()` em `hideControls` (`:82`).
4. **`[BUG-C09]` + `[BUG-C13]` Recuperação de sessão e caminhos:** Incluir `motionVideo` na chave de `SessionRecovery.onlyNew()` (`SessionRecovery.java:37-40`); proteger `root.isEmpty()` em `SessionRecovery.inside()` (`:12`) e `LocalFolders.scan()` (`:28`).
5. **`[BUG-C14]` Reconciliação de Grants SAF:** Usar `GrantRetention` ao remover pastas em `MainActivity.java:339`.

### Fase P2 — Performance em Coleções Grandes, Robustez e Persistência
6. **`[BUG-C10]` + `[BUG-C11]` Otimização de `PhotoMetadata`:** Cachear `motionVideo`, evitar `currentVersion()` quando `modified > 0 && size > 0`, unificar descritores em `read()` e não gerar preview RAW apenas para ler dimensões.
7. **`CollectionIndex` e `RawPreviewProvider`:** Ativar WAL, usar `SQLiteStatement` em lote, aparar `metadata` uma vez por scan, preservar até 50 000 entradas em `save()`, e trocar `static synchronized` em `RawPreviewProvider` por lock por chave.
8. **`[BUG-C03]` + `[BUG-C04]` + `[BUG-C05]` Consistência Activity/Dream:** Aplicar `settings.crop` e `setKeepContentOnPlayerReset(true)` em `DreamPlayback`; omitir duração artificial de fotos em `ContentDetails`; adicionar `launchMode="singleTop"` em `AndroidManifest.xml`.
9. **`[BUG-C15]` + `[BUG-C16]` Backup e Definições:** Validar `seconds` e `roots` no construtor de `AppSettings`, unificar `save()`, e mostrar `photoQuality` e caminhos na pré-visualização de restauro em `BackupController`.

### Fase P3 — Qualidade de Testes, Scripts, Documentação e Inovações
10. **`[BUG-C17]` + `[BUG-C18]` + `[BUG-C19]` Scripts, Testes e Docs:** Atualizar `scripts/test-device.ps1` para 39 testes, adicionar `:app:compileDebugAndroidTestJavaWithJavac` em `scripts/build.ps1`, limpar `CollectionIndex` nos `@Before`/`@After` de `androidTest`, testar `onUpgrade(1 -> 3)` e uniformizar `README.md` / `docs/*.md`.
11. **Inovações:** Implementar *"Ocultar sem apagar"*, *"Memórias deste Dia"*, indicador/controlo de turno de áudio em pares de vídeo e o painel *"Capacidades da Box"* em `Diagnostics`.
