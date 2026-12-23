# Análise council — MolduraTV v0.12.0 (quarta vaga)

**Projeto:** `C:\Users\renat\Downloads\MolduraTV`
**Âmbito:** bugs, melhorias e inovações, complementares aos relatórios existentes em `implementar_rena/` (`ANALISE_BUGS_MELHORIAS_INOVACOES.md` e `ANALISE_MULTI_AGENTE.md`).
**Método:** quatro análises especializadas em paralelo (reprodução e ciclo de vida; segurança, privacidade e armazenamento; performance, memória e UX/TV; testes, build e inovação), seguidas de verificação no código dos achados de maior severidade. Não foram modificados ficheiros do projeto, não foram corridos builds nem foram gerados APKs (conforme `AGENTS.md`).

**Nota de leitura:** os relatórios antigos estão em UTF-8 (apesar de algumas ferramentas os apresentarem como binários ou com acentos corrompidos). Os IDs citados abaixo (#NN) referem-se à numeração desses relatórios.

---

## 1. Resumo executivo

A base do código está madura e várias preocupações já listadas estão corretas (validação de backups, verificação de assinatura e SHA-256 do atualizador, bloqueio de symlinks, `allowBackup=false`, ausência de logs com caminhos). O council encontrou três grupos de problemas que merecem atenção:

1. **Experiência em TV (alta):** o foco do D-pad é roubado para o botão Play em vários pontos, e o áudio do protetor de ecrã fica mudo até ao slide seguinte após perda de foco.
2. **Robustez na preparação (média):** falhas em `Error` ou em exceções não-Runtime podem deixar o protetor de ecrã preso no texto "a preparar", e uma falha em `LibraryScanner` pode deixar o scan bloqueado sem mensagem.
3. **Performance em bibliotecas grandes (média-alta):** chamadas repetidas ao `ContentResolver` por entrada, aparagem do índice a cada flush e um único lock para leituras e escritas do índice.

Há ainda uma lacuna de testes relevante: a barreira de segurança do atualizador (`UpdatePackageVerifier`) não tem testes unitários, e a máquina de reinício de `DreamPlayback` só é coberta em teste instrumentado.

---

## 2. Correções aos relatórios existentes

Itens que o council considerou incorretos ou não reproduzíveis tal como estão descritos:

| # | Situação | Motivo |
|---|---|---|
| 1 | Incorreto | `fit()` não é alcançável nos pares: `arrange` só cria pares com rácio finito e > 0. `DreamPlayback.layout()` já tem guarda. |
| 5 | Não reproduzível | Na Activity o turno RIGHT é reiniciado manualmente (`RESTART_LEFT`). No Dream o leitor esquerdo já usa `REPEAT_MODE_ONE`. |
| 43 | Ramo inalcançável | Com `REPEAT_MODE_ONE` o leitor não entra em `STATE_ENDED`, logo `RESTART_LEFT` não é gerado. |
| 44 | Já protegido | Os chamadores validam token e estado antes de `failed()`. |
| 46 | Sem efeito | `stop()` duplo só incrementa `generation`. |
| 47 | Não crasha | A exceção de `worker.submit` com `Runnable` fica no `Future` e é engolida. O efeito real está em 3.1 abaixo. |
| 66 | Já protegido | `StorageWatcher` já é null-safe. |
| 67 | Incorreto | Os executores são encerrados em `onDestroy` (`MainActivity.java:1103`). |
| 68 | Incorreto | `infoSource` é o próprio `player`, não um segundo `ExoPlayer`, e é libertado em `releasePlayer`. |
| 74 | Sem efeito | Todos os chamadores passam `30000`. |

---

## 3. Bugs confirmados nos relatórios existentes

Verificados no código durante esta análise:

| # | Severidade | Estado | Evidência |
|---|---|---|---|
| 42 | **Alta** | Confirmado | `DreamPlayback.java:99` põe `focusAllowed=false` em perda de foco; só volta a `true` em `open()` (`:74`). Como `:121` usa `begun && focusAllowed`, o protetor fica mudo até ao slide seguinte. |
| 7 | Média | Confirmado | `DreamPlayback.java:81` cria o leitor direito sem `setHandleAudioBecomingNoisy(true)`. O esquerdo tem-no em `:79`. |
| 2 | Média | Confirmado | `MainActivity.java:858`: em fase RIGHT, a posição é `0` se `mainFailed=false`, perdendo o progresso do vídeo audível. |
| 4 | Média | Confirmado | Rotação não aplicada: `PhotoSlides.java:63-66` (comentário incorreto sobre `VideoSize`), `MainActivity.java:799`, `DreamPlayback.java:103`. |
| 9 | Média | Confirmado | `MainActivity.java:763-771`: `revealPresentation` reagenda a cada 100 ms sem limite. `refreshTimeouts` (`:628-629`) só vigia `STATE_BUFFERING`. |
| 3 | Baixa | Confirmado | `NONE` (par já `COMPLETE`) cai no bloco `pairChanging`. |
| 8 | Baixa | Confirmado | `MainActivity.java:598`: com `transitionBusy` o volume não vai a zero. |
| 54/81 | Baixa | Confirmado | `PresentationCover.java:84-89`: `clear()` remove as vistas sem reciclar bitmaps. |
| 15 | **Alta** | Confirmado e mais grave | `LibraryScanner.java:29` chama `getTreeDocumentId` fora do `try`. Uma exceção termina a tarefa do `scanWorker` (`MainActivity.java:245`), `scanning` fica `true` e o botão Play fica desativado (`:182`), sem mensagem. |
| 19 | Média | Confirmado | `CollectionIndex.java:50`: acima de 50 000 entradas apaga a configuração. |
| 55/87 | Média | Confirmado | `CollectionIndex.java:57`: `insertWithOnConflict` linha a linha. |
| 57/99 | Baixa | Confirmado | `CollectionIndex.get()` (`:12-13`) nunca fecha a base de dados. |
| 58/95 | Média | Confirmado | `PhotoMetadata` não tem sincronização e é usado por `worker` e `scanWorker`. |
| 30 | Média | Confirmado | Não existe `contentDescription` de pesquisa em todo o código. |
| 32 | Baixa | Confirmado | `MainActivity.java:183`: alfa 0.4 no botão desativado. |
| 34 | Baixa | Confirmado | `AndroidManifest.xml`: `configChanges` sem `fontScale`. |
| 25/29 | Média | Confirmado | `MainActivity.java:136` e `:474`: `dp(56)` fixo nos botões. |

---

## 4. Novos bugs

### 4.1 Reprodução e ciclo de vida

**N-R1. Dream sem fallback se a preparação falhar** — *Média*
- **Ficheiros:** `MolduraDreamService.java:39-50`, `DreamPlayback.java:36`.
- **Cenário:** um `Error` (por exemplo `OutOfMemoryError`) ou uma exceção não-Runtime durante `LibraryScanner`/`SessionPreparer` é engolida pelo `Future`. `collection()` nunca é chamado e o ecrã fica para sempre no texto `dream_preparing`, sem registo em `Diagnostics`.
- **Correção:** `catch (Throwable)` no lambda, com `Diagnostics.record` e `playback.collection(emptyList())` no handler.

**N-R2. Activity sem timeout de primeiro frame** — *Média*
- **Ficheiros:** `MainActivity.java:628-629, 763-771`.
- **Cenário:** o leitor fica em `READY` com áudio mas sem `onRenderedFirstFrame` (superfície não anexada, codec que não produz frames). A cobertura fica visível e o ciclo corre indefinidamente.
- **Correção:** armar um deadline de primeiro frame, análogo ao `BufferingDeadline`, que faça `skipFailed` após N segundos e limite os reagendamentos.

**N-R3. `VideoGeometry.sniff` aborta a sondagem** — *Baixa*
- **Ficheiros:** `VideoGeometry.java:46-47, 66`.
- **Cenário:** só `EOFException` é tratada. Outra `IOException` interrompe o ciclo e devolve `0`, sem tentar os restantes extractors. Impacto: perda de precisão (a `PhotoMetadata` recorre ao `MediaMetadataRetriever`).
- **Correção:** tratar `IOException` por candidato com `continue`.

### 4.2 Segurança, privacidade e armazenamento

**N-S1. Restauro aceita caminhos locais sem os mostrar** — *Média*
- **Ficheiros:** `SettingsBackup.java:40, 100`, `BackupController.java:128-131`.
- **Cenário:** um backup `.json` de terceiros pode incluir `file:///storage/emulated/0/...` apontando para pastas privadas. A pré-visualização mostra só o número de pastas ("2 pasta(s)"). Ao confirmar, a app passa a exibir essas fotos no protetor de ecrã. `FolderSource.validate(..., allowLocal=true)` aceita qualquer caminho absoluto.
- **Correção:** listar os caminhos na pré-visualização e exigir confirmação explícita quando existem entradas `file:`, ou limitá-las aos volumes devolvidos por `StorageLocations.discover()`.

**N-S2. Grants SAF de pastas removidas podem ficar retidos** — *Baixa/Média*
- **Ficheiros:** `GrantRetention.java:17-22`, `BackupController.java:190-201`.
- **Cenário:** `mayCover()` devolve `true` para qualquer authority diferente de `externalstorage` quando existe outra raiz do mesmo provider. Após restauro ou reautorização, o grant de uma pasta removida pode continuar persistido. A remoção direta (`MainActivity.java:338-339`) já liberta o grant, por isso a exposição fica limitada a restauros.
- **Correção:** para providers não-`externalstorage`, comparar a igualdade exata com a raiz guardada, ou libertar os grants órfãos após o restauro.

**N-S3. SHA-256 vem do mesmo canal que o URL** — *Informativa*
- **Ficheiros:** `ReleaseUpdate.java:58-61`, `GitHubUpdates.java:89`.
- **Cenário:** o `digest` e o `browser_download_url` vêm do mesmo JSON da API. O SHA-256 protege contra corrupção, não contra uma Release comprometida. A autenticidade assenta na verificação de assinatura (`UpdateIdentity.java:23`), que é a barreira real.
- **Correção:** documentar esta dependência e manter a verificação de assinatura obrigatória.

**N-S4. Backup local revela estrutura de pastas** — *Baixa*
- **Ficheiros:** `BackupController.java:99`, `SettingsBackup.java:55-65`.
- **Cenário:** o backup grava caminhos absolutos em armazenamento partilhado. Qualquer app com acesso a esse armazenamento, ou quem receber o ficheiro, vê a estrutura de pastas.
- **Correção:** aviso antes de guardar, ou opção de guardar apenas nomes relativos.

**N-S5. `REQUEST_INSTALL_PACKAGES` permanente** — *Baixa*
- **Ficheiro:** `AndroidManifest.xml:3`.
- **Nota:** é necessária para o atualizador. Justificar no README e na documentação de privacidade.

### 4.3 Performance, memória e UX/TV

**N-P1. Foco roubado no D-pad** — *Alta (TV)*
- **Ficheiros:** `MainActivity.java:264`, `:387`, `:927` (confirmados): `playButton.requestFocus()` é chamado a cada conclusão de scan ou preparação. Quem navegou para "Diagnóstico" ou "Permissões" é levado de volta ao Play.
- **Correção:** mover o foco só se `getCurrentFocus()==null` ou se o foco estava num botão que ficou desativado.

**N-P2. Chamadas repetidas ao `ContentResolver` por entrada** — *Alta (SAF, bibliotecas grandes)*
- **Ficheiros:** `PhotoMetadata.java:37, 53-68` (`currentVersion()` em cada `inspect()`/`readCapture()`), `PhotoSlides.java:35, 44` (`ratio()` por candidato; até 12 vezes por slide em PAIRS com `matchSimilar`), `SessionPreparer.java:31, 38, 47, 52` (a mesma entrada inspecionada várias vezes).
- **Impacto:** em 50 000 itens SAF, centenas de milhares de chamadas IPC.
- **Correção:** resolver a versão uma vez por URI durante a preparação e passá-la a `inspect`/`readCapture`.

**N-P3. Aparagem do índice a cada flush** — *Média-alta*
- **Ficheiros:** `CollectionIndex.java:86` (`DELETE … NOT IN (… LIMIT 50000)`), `PhotoMetadata.java:48, 94` (flush a cada 256 entradas).
- **Impacto:** cada flush ordena a tabela inteira; o custo da primeira indexação é quadrático.
- **Correção:** aparar só quando `COUNT(*) > 50000` e apenas uma vez por scan.

**N-P4. Executor único para tarefas não relacionadas** — *Média*
- **Ficheiro:** `MainActivity.java:31`. O `worker` é partilhado por preparação (`:364`), prévia de filtros (`:398`), informação de conteúdo (`:999`) e reconstrução do índice (`:968`). Carregar "Informação" durante uma preparação longa pode ficar bloqueado até ela terminar.
- **Correção:** executor dedicado para informação e prévia.

**N-P5. EXIF analisado duas vezes por imagem** — *Média*
- **Ficheiro:** `PhotoMetadata.java:127` chama `readCapture()` (abre o ficheiro e faz parse EXIF, `:83-85`); `:134-136` abre o ficheiro outra vez. Para RAW, `:128` pode gerar a pré-visualização JPEG nesta chamada.
- **Correção:** passar o `captured` e o `ExifInterface` já lido para `read()`.

**N-P6. Pré-visualizações RAW serializadas** — *Média*
- **Ficheiro:** `RawPreviewProvider.java:26`: `static synchronized preview()`. Um RAW lento bloqueia todas as outras pré-visualizações, incluindo os acertos de cache (`:42`).
- **Correção:** verificar a cache antes de entrar na secção sincronizada e usar lock por chave.

**N-P7. Um único lock para leituras e escritas do índice** — *Média*
- **Ficheiro:** `CollectionIndex.java:28, 44, 65, 73`. `save()` com 50 000 linhas bloqueia `metadata()`, o que acontece quando a prévia de filtros corre durante o scan.
- **Correção:** `setWriteAheadLogging(true)` no helper e transações curtas em lotes.

**N-P8. Contagem na thread UI a cada atualização** — *Baixa*
- **Ficheiro:** `MainActivity.java:176`: `library.stream().filter(...).count()` em `updateSummary()`.
- **Correção:** calcular foto/vídeo quando `library` muda.

**N-P9. Botão de informação possivelmente sobreposto aos controlos** — *Baixa (a verificar em 720p)*
- **Ficheiro:** `MainActivity.java:474`: margem inferior fixa de `92dp`. Pode sobrepor a barra de progresso do `PlayerControlView`. Não verificado em dispositivo.

**N-P10. Verificação de mojibake** — *Não é bug, a confirmar*
- As ferramentas de leitura mostram acentos corrompidos em alguns ficheiros, mas o PowerShell com UTF-8 mostra o texto correto. Em `MainActivity.java` existem apenas 2 ocorrências de `Ã` seguido de outro caractere; convém confirmar se são literais intencionais.

### 4.4 Testes e build

**N-T1. `test-device.ps1` aceita execuções incompletas** — *Média*
- O script exige um número mínimo fixo de testes. Se testes forem removidos, o script continua a passar. O mínimo deve ser lido do próprio código ou validado contra a contagem real de `@Test` em `androidTest`.
- **Nota:** as contagens nos análises intermédias divergem (uma indica 41 `@Test` instrumentados; uma pesquisa global indica 157 `@Test` entre `test` e `androidTest`). Validar antes de fixar o mínimo.

**N-T2. `build.ps1` não compila `androidTest`** — *Média*
- Corre `compileDebugJavaWithJavac`, `testDebugUnitTest` e `lintDebug`. Acrescentar `:app:compileDebugAndroidTestJavaWithJavac` é só compilação, sem pacote, e respeita o `AGENTS.md`.

**N-T3. R8 sem atributos de linha** — *Média*
- `proguard-rules.pro` não preserva `SourceFile,LineNumberTable`. Os stack traces de release ficam pouco úteis para `FailureLog` e `Diagnostics`. Acrescentar `-keepattributes SourceFile,LineNumberTable` e `-renamesourcefileattribute SourceFile`, e guardar `mapping.txt` por versão.

**N-T4. Avisos de lint sem baseline** — *Baixa*
- Seis dos oito avisos do lint: `ScopedStorage` (`MANAGE_EXTERNAL_STORAGE`), `OldTargetApi`, `VectorRaster` (`tv_banner.xml`), `AndroidGradlePluginVersion` (Gradle 9.8.0 vs. 9.8.1 indicado), `GradleDependency` (`androidx.annotation` 1.9.1 vs. 1.11.0), `DiscouragedApi` (`screenOrientation="landscape"`).

**N-T5. `gradle.properties` sem cache nem paralelismo** — *Baixa*
- Faltam `org.gradle.caching=true` e `org.gradle.parallel=true`. Testar a configuration cache antes de a ativar.

---

## 5. Lacunas de testes

Por ordem de risco:

1. **`UpdatePackageVerifier`:** zero testes. É a barreira de identidade, versão e assinatura antes de instalar um APK. A decisão pode ser extraída para uma classe pura e testada na JVM.
2. **`DreamPlayback`:** sem testes JVM. Nenhum teste apanha `RESTART_LEFT`/`RESTART_RIGHT`. Extrair as transições para uma máquina de estados pura, no modelo de `DreamProgression`.
3. **`LibraryScanner`, `StorageWatcher`, `StorageLocations`, `MediaPlayers`, `ContentDetails`, `UpdateController`:** zero referências. Um fornecedor fake que lance exceção numa raiz cobriria N-R1 e 15.
4. **`AppSettings` e `ScreensaverSettings`:** sem testes. `AppSettings` normaliza `order`, `layoutMode`, `liveMode`, `motionMode` e `filterRevision`, mas o construtor não limita `seconds`, ao contrário de `SettingsBackup.Data`.
5. **`PlaybackFilter`:** `format()` mapeia `video/x-matroska`, `video/webm`, `video/3gpp`, `video/mp2t` e `video/x-flv`, sem cobertura. Um teste parametrizado sobre `mayAccept` cobre isto.
6. **`FilterDialog`:** o aviso de `contradictory()` e o botão "Todos / Nenhum" não são exercitados.

---

## 6. Inovações

Propostas justificadas pelo código existente:

1. **Ocultar sem apagar.** Lista local de exclusão indexada pelo URI, acionada no item atual e reversível num ecrã "Ocultos". Respeita o princípio de não escrever nos conteúdos (`PLAN.md`). Entraria no backup com novo esquema, seguindo o padrão de `SettingsBackup`.
2. **"Neste dia em anos anteriores".** `CaptureDates` já lê a data de captura e o índice v2 a guarda. Um novo modo de ordem (o `order` já é extensível) pode priorizar conteúdos com o mesmo dia e mês. Não exige ML.
3. **Relatório de capacidades da box.** Um ecrã que consulte `MediaCodecList` e `resolveActivity` geraria automaticamente a evidência que o `VALIDATION.md` pede (HEIC, HDR, 4K, codecs), sem tocar nos ficheiros do utilizador. Ajuda também onde `ACTION_DREAM_SETTINGS` não existe.
4. **Auto-quarentena de formatos.** `FailureLog` já categoriza falhas e `PlaybackFilter` já exclui formatos. Após N falhas do mesmo formato, sugerir a exclusão neste equipamento, com confirmação e reversão em `FilterDialog`.

---

## 7. Plano de implementação consolidado

**P1 — Corrigir primeiro (estabilidade e experiência em TV)**
- N-R1 / 42: áudio do Dream e fallback de preparação (`DreamPlayback.java:99, 121`; `MolduraDreamService.java:39-50`).
- 15 / N-R2: scan preso e timeout de primeiro frame (`LibraryScanner.java:29`; `MainActivity.java:628-629, 763-771`).
- N-P1: foco do D-pad (`MainActivity.java:264, 387, 927`).
- N-S1: mostrar caminhos no restauro (`BackupController.java:128-131`).

**P2 — Robustez e performance**
- N-P2: resolver versões SAF uma vez por URI.
- N-P3: aparagem do índice só por scan.
- N-P5: EXIF lido uma vez.
- N-P6 e N-P7: lock de RAW por chave; WAL no índice.
- 7, 2, 4, 9: noisy no Dream, posição em drop RIGHT, rotação, timeouts.
- N-S2: grants órfãos.
- N-T1 e N-T2: scripts de validação.

**P3 — Evolução**
- Lacunas de testes da secção 5, começando por `UpdatePackageVerifier`.
- N-T3 (R8), N-T4 (lint baseline), N-T5 (cache Gradle).
- Inovações 1 e 4; depois 2 e 3.

---

## 8. Validação pendente

- Perfilar, no Android Studio Profiler, um scan de biblioteca com 10 000+ itens (N-P2, N-P3, N-P7).
- Confirmar em dispositivo o foco do D-pad após scan (N-P1) e o overlap do botão de informação em 720p (N-P9).
- Confirmar se `AppSettings.save()` faz I/O síncrono na thread UI (chamado a partir de diálogos, `MainActivity.java:290-324`). Não foi lido nesta análise.
- Confirmar as ocorrências de `Ã` em `MainActivity.java` (N-P10).
- Compilar e testar com as tarefas permitidas (`:app:compileDebugJavaWithJavac`, `:app:testDebugUnitTest`, `:app:lintDebug`). Os APKs e os testes instrumentados que exigem pacote ficam a cargo do utilizador no Android Studio.

---

## 9. Conclusão

O council confirmou que vários itens já listados estão corretos e identificou cerca de vinte problemas novos, dos quais os mais urgentes são o áudio do protetor de ecrã após perda de foco, o foco do D-pad que volta ao Play, e a robustez do scan e da preparação. A nível de performance, o maior ganho previsível vem de reduzir chamadas ao `ContentResolver` e de rever os locks do índice. Na qualidade, a prioridade é cobrir `UpdatePackageVerifier` e a máquina de estados do `DreamPlayback` com testes.
