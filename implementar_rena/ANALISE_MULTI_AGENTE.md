# Análise multi-agente — MolduraTV (v0.12.0)

Pasta de trabalho: `implementar_rena`  
Objetivo: consolidar problemas, otimizações, melhorias, inovações, funcionalidades extras e organização sugerida, com base na análise por domínios (vídeo, áudio, codec/container, UI/TV, performance, app para box Android).

---

## 1. Resumo executivo

A MolduraTV tem uma base sólida para uma app de moldura digital Android TV: scanning cancelável, índice SQLite, recuperação de sessão, pares de vídeo com duas fases de áudio, filtros, backups validados e atualizador com verificação de assinatura. A validação automática passa (116 testes JVM, lint sem erros, R8 aprovado).

Os principais riscos estão concentrados em:

1. Robustez de reprodução (rácios inválidos, rotação, descarte de pares, repeat-mode de áudio).
2. Robustez de scanning/recuperação (exceções SAF, raiz `/`).
3. Ciclo de release (assinatura com chave de debug).
4. Acessibilidade e UX de TV (foco, tamanhos fixos, strings inline).
5. Escalabilidade de memória/índice (bitmaps da cobertura, >50k entradas).
6. Ausência de onboarding inicial.

---

## 2. Problemas / bugs identificados

### 2.1 Vídeo

1. `PhotoSlides.fit()` pode receber rácios `0`/inválidos e lançar `IllegalArgumentException` no layout.
2. Ao descartar um par de vídeo na fase RIGHT por motivo não fatal, a posição é forçada a `0`, perdendo progresso do segundo vídeo.
3. `videoEnded` cai no bloco `pairChanging` mesmo quando o par já está `COMPLETE`.
4. O rácio de vídeo rotacionado é ignorado em runtime (`confirmVideoSize` não considera `unappliedRotationDegrees`).

### 2.2 Áudio

5. No ramo `START_RIGHT`, o leitor principal não é colocado em `REPEAT_MODE_ONE`; `updateCompanion()` também não repõe o modo correto, podendo causar reinícios/callbacks repetidos.
6. O companion não inicializa `AudioAttributes` à criação; só são aplicados depois em `syncPlayback()`.
7. No `DreamPlayback`, o leitor da direita não tem `setHandleAudioBecomingNoisy(true)`.
8. Perda de foco de áudio no protetor é permanente até ao fim do slide (comportamento documentado, mas sem retoma automática).
9. Durante `transitionBusy`, os volumes não são forçados a zero antes da animação de cobertura.
10. Não existe receptor explícito de `ACTION_AUDIO_BECOMING_NOISY`; dependência total do ExoPlayer.

### 2.3 Codec / container

11. HEIC/AVIF são aceites mesmo em APIs antigas, falhando no descodificador.
12. PAR anamórfico pode ser perdido quando o probe de cabeçalho falha.
13. Fallback de Motion Photo é bloqueado por `needsRatio` mesmo com rácio conhecido.
14. Aceitação de `video/*` genérico pode tentar contentores não suportados.

### 2.4 UI / Android TV

15. Alturas fixas (`dp(56)`, `240dp`) podem cortar com escalas de texto grandes.
16. Falta de `contentDescription` e anúncios de acessibilidade.
17. Strings maioritariamente inline.
18. Banner vetorial 320×180 pode renderizar mal em alguns launchers.
19. Dream settings abre a app completa em vez de um ecrã dedicado.

### 2.5 Performance

20. `PresentationCover.clear()` não recicla bitmaps/drawables.
21. `CollectionIndex.save()` com mais de 50 000 entradas invalida o índice.
22. `revealPresentation()` pode reagendar-se indefinidamente.
23. Scanning single-thread pode bloquear em fornecedores lentos.
24. Potencial método duplicado inválido em `VideoPairPlayback` (validar contra compilador).

### 2.6 App para box Android

25. `LibraryScanner.scan` e `MainActivity.scan` podem ficar presos se SAF lançar exceção.
26. `SessionRecovery.inside` pode tratar `"/"` como raiz vazia e remover tudo.
27. `requestLegacyExternalStorage` é configuração morta com targetSdk 36.
28. Sem onboarding inicial para permissões/pastas.
29. Release assinada com chave de debug (risco de cadeia de atualização).

---

## 3. Otimizações

- Guardar rácios `<= 0` como “desconhecido” e usar fallback seguro em `fit()`.
- Reciclar bitmaps/drawables no clear da cobertura.
- Limitar tentativas de revelação da apresentação.
- Paralelizar scanning por raiz com cancelamento.
- Paginar/limitar índice ou avisar em coleções muito grandes.
- Gating de HEIC/AVIF por `Build.VERSION.SDK_INT`.
- Preservar PAR ou marcar rácio como desconhecido em fallback de geometria.
- Inicializar `AudioAttributes` do companion à criação.
- Forçar volumes a zero durante `transitionBusy`.
- Adicionar `setHandleAudioBecomingNoisy(true)` ao leitor da direita no protetor.
- Repor modo de repetição do leitor principal por fase.
- Permitir fallback Motion Photo quando `slide.firstRatio > 0`.
- Wrap try/catch em scanning SAF e postar falha.
- Guardar `root.isEmpty()` em `SessionRecovery`.
- Remover configuração morta ou documentar.
- Adicionar onboarding mínimo.
- Usar keystore dedicada para release.

---

## 4. Melhorias

- Preservar posição ao descartar par de vídeo na fase RIGHT.
- Retornar cedo em `videoEnded` quando a ação é `NONE`.
- Considerar rácio rotacionado em runtime.
- Validar banner em launchers reais e considerar PNG fallback.
- Criar ecrã de settings dedicado ao protetor.
- Externalizar strings para `strings.xml`.
- Adicionar `contentDescription`, foco e anúncios de acessibilidade.
- Ajustar alturas para `wrap_content` com mínimos de toque.
- Documentar onboarding e gating de formatos.
- Adicionar CI para compile/test/lint.

---

## 5. Inovações / funcionalidades extras

- Perfis de apresentação (dia/noite).
- Música de fundo opcional.
- Transições fade opcionais.
- Favoritos, álbuns, tags e pesquisa por nome/data.
- Temporizador de suspensão.
- Suporte a legendas (SRT/VTT).
- Cast / segundo ecrã.
- Backup na cloud.
- Deteção de duplicados.
- Estatísticas de sessão.
- Verificação automática opcional de atualizações.
- Exportação de relatório de diagnóstico.

---

## 6. Organização sugerida

- Extrair `MainActivity` em:
  - `PresentationController`
  - `SlideNavigator`
  - `VideoPairCoordinator`
  - `PresentationCoverManager`
- Manter classes puras (`PhotoSlides`, `SessionPreparer`, `SessionRecovery`, `VideoPairPlayback`) como estão.
- Adicionar interfaces para serviços de armazenamento/pesquisa.
- Validar método duplicado em `VideoPairPlayback` contra compilação real.
- Adicionar CI sem geração de APKs.
- Documentar gating de formatos, onboarding e reciclagem de bitmaps.

---

## 7. Prioridade de implementação

### P1 (corrigir primeiro)

1. Guardas de rácio em `fit()` + fallback seguro.
2. Preservar posição em drop de par na fase RIGHT.
3. Retorno cedo em `videoEnded`.
4. Wrap try/catch em scanning SAF.
5. Guard em `SessionRecovery`.
6. Reciclagem de bitmaps da cobertura.
7. Modo de repetição do leitor principal por fase.
8. `setHandleAudioBecomingNoisy(true)` no leitor direito do protetor.

### P2 (robustez)

9. Inicializar `AudioAttributes` do companion.
10. Forçar volumes a zero durante transições.
11. Gating de HEIC/AVIF por API.
12. Fallback Motion Photo com rácio conhecido.
13. Onboarding inicial.
14. Limitar reagendamentos de revelação.
15. Paginação/limite de índice.

### P3 (evolução)

16. Refatoração de `MainActivity`.
17. Acessibilidade e externalização de strings.
18. Funcionalidades extras (perfis, música, fade, legendas, cast, etc.).
19. CI e documentação.

---

## 8. Notas de validação pendente

- Executar os 12 testes Android em dispositivo real.
- Validar áudio/foco/noisy/resíduo em box real.
- Validar HEIC/AVIF/RAW/Live Photos com ficheiros reais.
- Validar banner, foco e acessibilidade em launcher de TV.
- Validar cadeia de atualização com keystore dedicada.
- Confirmar compilação de `VideoPairPlayback` e ausência de método duplicado.

---

# AnÃ¡lise adicional (segunda vaga multi-agente)

DomÃ­nios analisados nesta vaga: seguranÃ§a/privacidade, backup/persistÃªncia, armazenamento/pesquisa, acessibilidade, testes/qualidade e arquitetura/modularidade.

---

## A. SeguranÃ§a e privacidade

### A.1 Problemas / riscos
1. Release assinada com chave de debug (`app/build.gradle`).
2. PermissÃ£o ampla `MANAGE_EXTERNAL_STORAGE` (exposiÃ§Ã£o de privacidade/compliance).
3. `RawPreviewProvider` nÃ£o canonicaliza/valida o caminho de origem.
4. ComparaÃ§Ã£o de fronteira no navegador de armazenamento nÃ£o Ã© segura contra symlinks/canonicalizaÃ§Ã£o.
5. ExportaÃ§Ã£o SAF pode truncar documento existente em falha parcial.
6. `AppSettings` carrega `roots` sem validaÃ§Ã£o.
7. Flag `requestLegacyExternalStorage` morta com targetSdk 36.
8. DiagnÃ³stico armazena caminhos completos localmente.
9. Allow-list de redirecionamentos Ã© apenas por host.

### A.2 OtimizaÃ§Ãµes
- Usar keystore dedicada para release.
- Canonicalizar caminhos em `RawPreviewProvider` e `StorageController`.
- Validar `roots` ao carregar `AppSettings`.
- Tornar exportaÃ§Ã£o SAF mais atÃ³mica quando o fornecedor suportar.
- Documentar justificaÃ§Ã£o da permissÃ£o ampla.

### A.3 Melhorias
- Adicionar testes de seguranÃ§a para `RawPreviewProvider`, `StorageController`, `AppSettings` e `FolderSource`.
- Manter `FolderSource`, `SettingsBackup`, `GrantRetention` e verificaÃ§Ã£o de atualizaÃ§Ãµes como baseline de regressÃ£o.

---

## B. Backup e persistÃªncia

### B.1 Problemas / bugs
1. `AppSettings.seconds` nÃ£o Ã© validado/clampado no construtor; `snapshot()` pode lanÃ§ar `IllegalArgumentException`.
2. `roots` nÃ£o sÃ£o deduplicados nem validados ao carregar.
3. `save()` faz duas transaÃ§Ãµes `SharedPreferences` separadas.
4. MigraÃ§Ã£o de filtro (`filterRevision < 1`) sÃ³ Ã© persistida na prÃ³xima alteraÃ§Ã£o.
5. `cachedCollection` nÃ£o Ã© limpo ao restaurar backup.
6. `CollectionIndex.save()` com >50k entradas devolve `true` mas invalida o Ã­ndice silenciosamente.
7. `PhotoMetadata.markDirty()` pode substituir um cabeÃ§alho completo por um resultado capture-only; `saveMetadata()` usa `CONFLICT_REPLACE` e pode zerar `ratio`.
8. `reconcileGrants()` corre na UI thread.
9. `LibraryScanner.scan()` pode escapar exceÃ§Ã£o e deixar `scanning=true`.
10. `read()` pode entrar em loop com streams que retornam `0`.

### B.2 OtimizaÃ§Ãµes
- Clampar `seconds` ao conjunto permitido.
- Sanitizar/deduplicar `roots`.
- Unificar `save()` numa Ãºnica transaÃ§Ã£o.
- Persistir migraÃ§Ã£o de filtro imediatamente.
- Limpar `cachedCollection` no restore.
- Corrigir tratamento >50k (falha ou resultado distinto + limpar metadata).
- Fazer `saveMetadata()` preservar `ratio` quando o novo valor Ã© `<= 0`.
- Mover `reconcileGrants()` para worker.
- Wrap de todo o bloco SAF por raiz em try/catch.
- Guardar leituras zero em `read()`.

### B.3 Melhorias
- Distinguir â€œsem Ã­ndiceâ€ de â€œroots incompatÃ­veisâ€ em `load()`.
- Documentar invalidaÃ§Ã£o de metadata por fuso horÃ¡rio.
- Cobrir captura-only e grandes coleÃ§Ãµes com testes.

---

## C. Armazenamento e pesquisa

### C.1 Problemas / riscos
1. `LibraryScanner` nÃ£o protege `Uri.parse`/`getTreeDocumentId`/builders.
2. `LocalFolders.scan()` aborta toda a subÃ¡rvore se `toRealPath()` falhar.
3. `SessionRecovery.inside()` pode tratar `"/"` como raiz vazia e remover tudo.
4. Paths decodificados/codificados podem nÃ£o coincidir em `SessionRecovery`.
5. `StorageWatcher` usa `getPath()` com decodificaÃ§Ã£o potencialmente inconsistente.
6. `StorageLocations` deriva raiz de volume por heurÃ­stica de 4 pais.
7. `CancellableFolders`/`LocalFolders.children` materializam diretÃ³rios inteiros antes de cancelar.
8. `FolderSource` aceita tree id vazio e tem inconsistÃªncia de esquema.
9. `CollectionIndex` invalida-se silenciosamente acima de 50k.
10. RecuperaÃ§Ã£o de volume nÃ£o remove roots SAF de volume removido.

### C.2 OtimizaÃ§Ãµes
- Wrap completo do processamento SAF por raiz.
- Converter falhas de diretÃ³rio em `SKIP_SUBTREE`.
- Guardar raiz vazia em `SessionRecovery`.
- Normalizar/decodificar paths de forma consistente.
- Validar legibilidade/canonicalizaÃ§Ã£o em `StorageLocations`.
- Usar `DirectoryStream` para cancelamento mais cedo e menor memÃ³ria.
- Tighten validaÃ§Ã£o de tree id.
- Tornar comportamento de roots SAF documentado/diagnosticado.

### C.3 Melhorias
- Adicionar testes para `LibraryScanner`, `StorageLocations`, `StorageWatcher` e `SessionRecovery` (raiz `/`, paths codificados).
- Testes de Ã¡rvores grandes e symlinks em `LocalFolders`.

---

## D. Acessibilidade

### D.1 Problemas / lacunas
1. Nenhuma chamada a `contentDescription` no cÃ³digo da app.
2. BotÃµes com sÃ­mbolos podem ser lidos de forma confusa.
3. SuperfÃ­cies de leitor sem descriÃ§Ã£o.
4. Imagens decorativas da cobertura podem ser anunciadas.
5. `EditText` de caminho manual sem label/hint.
6. `ListView` do navegador sem descriÃ§Ã£o.
7. Sem live regions/anÃºncios para `status`, `caption` e progresso.
8. Alturas fixas podem cortar com texto grande.
9. BotÃ£o desativado com contraste abaixo de 4.5:1.
10. Scrim da legenda pode perder contraste sobre imagens claras.
11. `configChanges` nÃ£o inclui mudanÃ§a de escala de fonte.
12. Sem suporte explÃ­cito a legendas/captions do sistema.

### D.2 OtimizaÃ§Ãµes
- Adicionar `contentDescription` a leitores, botÃµes simbÃ³licos, input e lista.
- Marcar imagens da cobertura como decorativas.
- Adicionar live regions a `status`/`caption`.
- Substituir alpha desativado por cor desativada.
- Tornar scrim mais sÃ³lido ou adicionar sombra.
- Substituir alturas fixas por `wrap_content`/mÃ­nimos.
- Adicionar tÃ­tulos a diÃ¡logos `message()` e hint ao input manual.
- Tornar comportamento D-pad explÃ­cito com controlos visÃ­veis.

### D.3 Melhorias
- Preservar/restaurar estado em mudanÃ§as de configuraÃ§Ã£o.
- Suporte a tracks de legendas e preferÃªncias do sistema.
- Validar com TalkBack e escala de fonte 2.0x.

---

## E. Testes e qualidade

### E.1 Problemas / lacunas
1. 41 testes Android preparados mas nÃ£o executados.
2. `MainActivity` Ã© monÃ³lito e difÃ­cil de testar.
3. `CollectionIndex.get()` Ã© singleton global.
4. Executores/handlers criados internamente.
5. Sem CI no repositÃ³rio.
6. 8 avisos de lint persistentes.
7. Avisos de Gradle/AGP obsoletos.
8. `MediaEntry.supportedMime` pode retornar MIME inesperado sem ponto.
9. `StorageWatcher` mapeia eject/bad-removal como unmounted (aceitÃ¡vel, mas nÃ£o testado).
10. Android tests usam `Thread.sleep` e timeouts fixos (flakiness).

### E.2 OtimizaÃ§Ãµes
- Adicionar testes JVM para `BufferingDeadline`, `FilterPreview`, `FolderSource`, `MediaEntry`, `AppSettings`, `CollectionIndex`, `PhotoMetadata`, `UpdatePackageVerifier`, `StorageLocations`, `RawPreviewProvider`, `ContentDetails`.
- Extrair estado de apresentaÃ§Ã£o testÃ¡vel de `MainActivity`.
- Injetar executores/handlers ou doubles de teste.
- Expor acessores `@VisibleForTesting` em vez de reflection.
- Criar workflow CI com compile/test/lint (sem assemble/install).
- Executar testes Android em emulador/perfil TV e arquivar XML.
- Resolver ou suprimir avisos de lint com justificaÃ§Ã£o.

### E.3 Melhorias
- Refatorar `MainActivity` para separar scan, apresentaÃ§Ã£o, info e UI.
- Reduzir dependÃªncia de singleton em testes.
- Documentar cobertura e evidÃªncia dos testes Android.

---

## F. Arquitetura e modularidade

### F.1 Problemas / dÃ©bito
1. `MainActivity` (â‰ˆ1068 linhas) Ã© view host, scanner, motor de reproduÃ§Ã£o, state machine e lifecycle owner.
2. DuplicaÃ§Ã£o de orquestraÃ§Ã£o de dois leitores entre `MainActivity` e `DreamPlayback`.
3. Quase nÃ£o hÃ¡ interfaces; classes concretas e `final`.
4. ConstruÃ§Ã£o manual de dependÃªncias em `onCreate`.
5. `CollectionIndex.get()` singleton global.
6. Estado espalhado por ~30 campos mutÃ¡veis e vÃ¡rios contadores de geraÃ§Ã£o.
7. NÃºmeros mÃ¡gicos espalhados (timeouts, delays, limites).
8. `message()` duplicado entre controladores.
9. `releasePlayer()` com lÃ³gica condicional de `controls`.
10. MÃºltiplos executores independentes sem ownership claro.

### F.2 OtimizaÃ§Ãµes
- Extrair `HomeViewController`, `CollectionScanCoordinator`, `PresentationController`, `ContentInfoController`.
- Criar `DualPlayerPlaybackEngine` partilhado com `PlaybackHost`.
- Introduzir interfaces: `SettingsRepository`, `CollectionStore`, `DiagnosticsSink`, `PlayerFactory`, `Scheduler`, `StorageNavigator`, `MediaMetadataReader`.
- Introduzir `AppContainer` para DI.
- Extrair objetos de estado: `ScanState`, `PlaybackState`, `PlaybackSnapshot`, `PresentationState`.
- Mover transiÃ§Ãµes para classes puras testÃ¡veis.
- Centralizar lifecycle e cancelamento.
- Extrair `ViewFactory` e `MessagePresenter`.
- Nomear constantes mÃ¡gicas.
- Padronizar erros/diagnÃ³sticos.

### F.3 Melhorias
- Usar XML/ViewBinding ou classe `HomeView`.
- Roadmap faseado: extraÃ§Ã£o de estado â†’ motor partilhado â†’ interfaces â†’ DI â†’ lifecycle â†’ UI.
- Preservar testes puros e contratos existentes.
- Manter validaÃ§Ã£o sem packaging.

---

## G. ConsolidaÃ§Ã£o adicional (novos itens)

### G.1 Novos problemas
30. PermissÃ£o ampla de armazenamento e keystore de debug enfraquecem privacidade/supply chain.
31. ExportaÃ§Ã£o SAF pode truncar documento existente.
32. `AppSettings` nÃ£o valida `seconds`/`roots`.
33. PersistÃªncia fragmentada de settings.
34. `CollectionIndex` >50k invalida silenciosamente.
35. Metadata capture-only pode sobrescrever cabeÃ§alhos.
36. Scanning SAF pode ficar preso.
37. `SessionRecovery` com raiz `/`.
38. Paths codificados/decodificados inconsistentes.
39. Acessibilidade sem metadata/anÃºncios.
40. Contraste desativado abaixo de AA.
41. Alturas fixas cortam texto grande.
42. 41 testes Android nÃ£o executados.
43. `MainActivity` monÃ³lito e nÃ£o testÃ¡vel.
44. DuplicaÃ§Ã£o de motor de reproduÃ§Ã£o.

### G.2 Novas otimizaÃ§Ãµes
- Canonicalizar paths em providers e browser.
- Unificar transaÃ§Ã£o de settings.
- Persistir migraÃ§Ã£o de filtro imediatamente.
- Corrigir >50k e metadata upsert.
- Wrap de scanning SAF.
- Guard de raiz `/`.
- Normalizar paths de volume.
- Adicionar contentDescription/live regions.
- Corrigir contraste e alturas.
- CI e execuÃ§Ã£o de testes Android.
- ExtraÃ§Ã£o de estado e motor partilhado.

### G.3 Novas melhorias
- Testes de seguranÃ§a e persistÃªncia.
- DocumentaÃ§Ã£o de permissÃ£o e onboarding.
- Suporte a legendas/captions.
- ViewBinding/XML para home.
- Constantes nomeadas e padronizaÃ§Ã£o de erros.

### G.4 Novas inovaÃ§Ãµes / funcionalidades extras
- Perfis de apresentaÃ§Ã£o.
- MÃºsica de fundo.
- TransiÃ§Ãµes fade.
- Favoritos/Ã¡lbuns/tags/pesquisa.
- Temporizador de suspensÃ£o.
- Legendas.
- Cast/segundo ecrÃ£.
- Backup cloud.
- DeteÃ§Ã£o de duplicados.
- EstatÃ­sticas.
- AtualizaÃ§Ã£o automÃ¡tica opcional.
- ExportaÃ§Ã£o de diagnÃ³stico.

### G.5 Nova organizaÃ§Ã£o
- Extrair controladores de `MainActivity`.
- Motor partilhado para Activity e Dream.
- Interfaces e DI container.
- Objetos de estado e transiÃ§Ãµes puras.
- Lifecycle centralizado.
- UI separada e constantes nomeadas.

---

## H. Prioridade atualizada

### P1 (corrigir primeiro)
1. Keystore dedicada para release.
2. Guardas de rÃ¡cio em `fit()`.
3. Preservar posiÃ§Ã£o em drop de par RIGHT.
4. Retorno cedo em `videoEnded`.
5. Wrap de scanning SAF.
6. Guard em `SessionRecovery`.
7. Reciclagem de bitmaps da cobertura.
8. Modo de repetiÃ§Ã£o por fase.
9. Noisy handling no protetor.
10. ValidaÃ§Ã£o de `AppSettings.seconds`/`roots`.
11. Unificar transaÃ§Ã£o de settings.
12. Corrigir >50k e metadata upsert.

### P2 (robustez)
13. Inicializar `AudioAttributes` do companion.
14. ForÃ§ar volumes a zero em transiÃ§Ãµes.
15. Gating HEIC/AVIF por API.
16. Fallback Motion Photo.
17. Onboarding inicial.
18. Limitar reagendamentos.
19. PaginaÃ§Ã£o/limite de Ã­ndice.
20. Canonicalizar paths.
21. Persistir migraÃ§Ã£o de filtro.
22. Limpar `cachedCollection` no restore.
23. ContentDescription/live regions.
24. Corrigir contraste e alturas.
25. CI e execuÃ§Ã£o de testes Android.

### P3 (evoluÃ§Ã£o)
26. RefatoraÃ§Ã£o de `MainActivity`.
27. Motor partilhado Activity/Dream.
28. Interfaces e DI.
29. Objetos de estado/transiÃ§Ãµes puras.
30. Lifecycle centralizado.
31. UI separada e constantes.
32. Acessibilidade avanÃ§ada.
33. Funcionalidades extras.
34. DocumentaÃ§Ã£o e evidÃªncia.
---

# AnÃ¡lise adicional (terceira vaga multi-agente)

DomÃ­nios analisados nesta vaga: rede/atualizaÃ§Ãµes, protetor de ecrÃ£/dream, metadados EXIF/captura, memÃ³ria/performance, UI/visual e modelo de dados/persistÃªncia.

---

## I. Rede e atualizaÃ§Ãµes

### I.1 Problemas / riscos
1. `update.apk` obsoleto pode permanecer apÃ³s falha de verificaÃ§Ã£o.
2. Redirecionamentos da API nÃ£o sÃ£o tratados.
3. Cancelamento pode surgir como `IOException` em vez de `CancellationException`.
4. `Files.move(..., ATOMIC_MOVE)` pode nÃ£o ser suportado em alguns sistemas.
5. Campo `progress` nÃ£o Ã© `volatile`.
6. Callback de permissÃ£o nÃ£o recupera APK em cache apÃ³s perda de estado.
7. Deadline total de 10 minutos pode abortar downloads grandes em ligaÃ§Ãµes lentas.
8. Read timeout de 20s pode ser agressivo.
9. Sem retoma de download interrompido.
10. Allow-list de host Ã© ampla para `github.com`.
11. `UpdatePackageVerifier.installed()` usa `minSdk=26` enganador.
12. `archive.applicationInfo.minSdkVersion` pode ser 0 em arquivos malformados.

### I.2 OtimizaÃ§Ãµes
- Apagar `update.apk` no inÃ­cio do download ou em falha de verificaÃ§Ã£o.
- Permitir redirecionamentos HTTPS na API.
- Tratar cancelamento em `failed()`.
- Fallback de move normal se atomic move nÃ£o for suportado.
- Tornar `progress` volatile.
- Persistir flag de instalaÃ§Ã£o pendente.
- Substituir deadline total por timeout de inatividade.
- Aumentar read timeout ou tornÃ¡-lo adaptativo.
- Suporte a retoma com `Range`.
- Tighten URL validation ao path esperado.
- Rejeitar `minSdk <= 0`.

### I.3 Melhorias
- `setUseCaches(false)` para evitar respostas stale.
- fsync/flush antes do move.
- Limpar artefactos no arranque do controlador.
- AÃ§Ã£o de retry-install apÃ³s download bem-sucedido mas verificaÃ§Ã£o falhada.
- Auto-resume/restaurar instalaÃ§Ã£o pendente apÃ³s process death.
- Adicionar testes de redirect, 404, cancelamento e limpeza.
- Logs/auditoria de release/digest/redirect final.

### I.4 InovaÃ§Ãµes
- `PackageInstaller` session API.
- Download em background com notificaÃ§Ã£o/progresso.
- Downloads retomÃ¡veis por chunks.
- Certificate pinning/CT.
- VerificaÃ§Ã£o pÃ³s-instalaÃ§Ã£o.
- Rollout faseado/gating por rede.

---

## J. Protetor de ecrÃ£ / Dream

### J.1 Problemas / riscos
1. Perda de foco de Ã¡udio pode parar permanentemente o dream.
2. `RESTART_LEFT`/`RESTART_RIGHT` sÃ£o ignorados no dream.
3. `failed()` nÃ£o verifica estado fechado/token.
4. `changing` nÃ£o Ã© exception-safe.
5. `stop()` pode ser chamado duas vezes e incrementar generation.
6. Apenas `RuntimeException` Ã© capturada na preparaÃ§Ã£o.
7. `worker.shutdownNow()` pode interromper scans longos.
8. Settings sÃ£o snapshotted uma vez no inÃ­cio do dream.
9. Becoming-noisy nÃ£o recupera foco.
10. `pending` pode crescer com refreshes repetidos.
11. Path nulo do watcher nÃ£o remove volume, mas refresh corre.
12. Sem overrides especÃ­ficos do dream.

### J.2 OtimizaÃ§Ãµes
- Repor `focusAllowed` em resume/ganho de foco.
- Tratar restarts no `ended()`.
- Guardar `failed()` com token/closed.
- Usar try/finally em `changing`.
- Tornar `stop()` idempotente.
- Capturar `Exception`/`Throwable` na preparaÃ§Ã£o.
- Garantir cancelamento cooperativo.
- Documentar snapshot de settings.
- Testar unplug/replug e unmount durante par.

### J.3 Melhorias
- Adicionar testes de foco/noisy.
- Cobertura fÃ­sica de unmount durante par de vÃ­deo.
- Refresh periÃ³dico/opcional por settings.
- Indicador de progresso no dream.

---

## K. Metadados EXIF / captura / Motion Photos

### K.1 Problemas / riscos
1. Capture-only pode sobrescrever cabeÃ§alho completo no dirty/index.
2. EXIF dimension override sem guard `> 0`.
3. Capture date com `captured=0` nÃ£o Ã© re-lida.
4. Motion Photo falha quando tamanho total Ã© desconhecido.
5. Embedded video geometry pode falhar em Motion Photos grandes.
6. Motion entries nÃ£o sÃ£o cacheadas.
7. `CaptureDates.video` Ã© restrito demais.
8. RAW preview orientation pode espelhar em orientaÃ§Ãµes 5/7.
9. `captureCache` nÃ£o Ã© populado a partir do Ã­ndice.
10. `ContentDetails` nÃ£o mostra horas em duraÃ§Ãµes â‰¥ 60 min.
11. Flush limpa dirty mesmo se SQLite falhar.

### K.2 OtimizaÃ§Ãµes
- Merge capture-only sem apagar ratio positivo.
- Guard de dimensÃµes EXIF `> 0`.
- Degradar graciosamente Motion Photo sem tamanho.
- Cache para Motion Photos.
- Expandir parsing de datas de vÃ­deo.
- Rever ordem de transformaÃ§Ã£o RAW.
- Popular captureCache a partir do Ã­ndice.
- Formatar duraÃ§Ã£o com horas.
- SÃ³ limpar dirty em sucesso.

### K.3 Melhorias
- Testar Motion Photo geometry em ficheiros reais grandes.
- Validar orientaÃ§Ã£o RAW em dispositivos.
- Documentar fallback por versÃ£o.

---

## L. MemÃ³ria e performance

### L.1 Problemas / bugs
1. `CollectionIndex` pode lanÃ§ar NPE no `finally` se DB nÃ£o abrir.
2. `PresentationCover` nÃ£o recicla bitmaps ao limpar.
3. `MainActivity` retÃ©m estado apÃ³s `endPresentation()`.
4. `PhotoMetadata.invalidate()` descarta dirty sem flush.
5. Native quality ignora cap de arquitetura em 64-bit.
6. `process64Bit`/`maxMemory` avaliados em runtime.
7. `PresentationCover` nÃ£o reutiliza bitmaps.
8. `CollectionIndex.save()` per-row inserts.
9. `PhotoMetadata` mantÃ©m maps com chaves grandes.
10. Motion metadata nÃ£o cacheada.
11. `LocalFolders.scan()` `toRealPath()` caro.
12. SAF nÃ£o limita tamanho atÃ© save.
13. `RawPreviewProvider` eviction pode manter cache acima do limite.
14. Sem invalidaÃ§Ã£o de cache RAW por qualidade.
15. Backups serializam com preparaÃ§Ã£o.
16. `PhotoMetadata` nÃ£o Ã© thread-safe.
17. Arquitetura nÃ£o cacheada.
18. 32-bit nÃ£o testado em dispositivos reais.
19. `StorageWatcher` pode capturar callback.
20. `CollectionIndex` singleton nunca fecha.
21. Dream pode acumular pending slides.

### L.2 OtimizaÃ§Ãµes
- Guard `db != null` no `finally`.
- Reciclar drawables/bitmaps.
- Limpar campos apÃ³s apresentaÃ§Ã£o.
- Flush antes de invalidate.
- Cap de native quality em 64-bit.
- Cachear arquitetura/memÃ³ria.
- Reutilizar bitmaps na cobertura.
- Bulk insert SQLite.
- Compactar chaves de cache.
- Cachear motion metadata.
- Cachear paths canÃ³nicos.
- Cap early de scan.
- Evict mesmo target em RAW cache.
- Executor dedicado para backups.
- Documentar thread-safety.
- Cache de arquitetura.
- Usar memory class do dispositivo.
- Garantir stop em destroy.
- Reutilizar lista preparada no dream.

### L.3 Melhorias
- Testar memÃ³ria em 32/64-bit real.
- Reduzir GC em sessÃµes longas.
- Documentar limites de cache.

---

## M. UI / visual

### M.1 Problemas / lacunas
1. Home nÃ£o adapta a texto grande/TVs estreitas.
2. Margens de overscan pequenas.
3. Legenda pequena, no topo e pode cobrir conteÃºdo.
4. DiÃ¡logos com alturas fixas frÃ¡geis.
5. Foco pouco nativo (sem escala/elevaÃ§Ã£o).
6. Tipografia hardcoded.
7. Home densa e pouco informativa.
8. Overlay de apresentaÃ§Ã£o sem indicador de lado ativo.
9. Dream com feedback mÃ­nimo.
10. Sem ajuda de comandos on-screen.
11. Sem temas/contraste opcional.

### M.2 OtimizaÃ§Ãµes
- Altura wrap_content com mÃ­nimo.
- Inicial focus em playButton quando disponÃ­vel.
- Margens safe-area consistentes.
- Legenda maior, bottom, com scrim gradiente.
- Lista de browser com altura limitada por percentagem.
- Input manual com tipo URI.
- DiagnÃ³stico em lista scrollÃ¡vel.
- Foco com contraste e animaÃ§Ã£o.
- Estilos em resources.
- Card de estado na home.
- Indicador compacto de now playing.
- Overlay de ajuda remota.
- Indicador de lado ativo em pares.
- Progresso no dream.

### M.3 InovaÃ§Ãµes
- Dashboard adaptativo.
- Mini-mapa de apresentaÃ§Ã£o.
- Painel de info nÃ£o modal.
- Temas de galeria/alto contraste.
- Posicionamento de legenda ciente de conteÃºdo.
- Overlay de ajuda.
- Preview de coleÃ§Ã£o paginada.

---

## N. Modelo de dados / persistÃªncia

### N.1 Problemas / riscos
1. `asMotionVideo()` perde `previewUri`.
2. `MediaEntry` sem equals/hashCode.
3. `supportedMime` edge cases e aceitaÃ§Ã£o ampla de `video/*`.
4. `CollectionIndex` >50k invalida silenciosamente.
5. `load()` sem ORDER BY e roots sensÃ­veis a ordem.
6. Metadata upsert pode zerar ratio.
7. Sem guard de finite ratio.
8. MigraÃ§Ã£o limitada a schema 3.
9. `FolderSource` percent-encoding traversal.
10. `display()` pode lanÃ§ar em valores malformados.
11. `AppSettings.seconds` nÃ£o validado.
12. `roots` nÃ£o sanitizados.
13. `save()` nÃ£o atÃ³mico.
14. MigraÃ§Ã£o de filtro nÃ£o persistida.
15. Cache nÃ£o limpo no restore.
16. `PhotoMetadata` capture-only clobber.
17. Scan nÃ£o limitado antes de 50k.

### N.2 OtimizaÃ§Ãµes
- Carregar previewUri em motion.
- Definir igualdade por valor ou documentar.
- Tighten MIMEs.
- Corrigir >50k e ratio.
- ORDER BY e roots normalizados.
- Guard finite.
- Documentar migraÃ§Ãµes.
- Decodificar/normalizar paths.
- Validar seconds/roots.
- Save atÃ³mico.
- Persistir migraÃ§Ã£o.
- Limpar cache no restore.
- Merge capture-only.
- Cap early de scan.

### N.3 Melhorias
- Testes de >50k, capture-only, seconds/roots, percent-encoding, byte-length, dotless names.

---

## O. ConsolidaÃ§Ã£o da terceira vaga

### O.1 Novos problemas
45. `update.apk` obsoleto pode persistir.
46. Redirecionamentos API nÃ£o tratados.
47. Cancelamento como IOException.
48. ATOMIC_MOVE pode falhar.
49. `progress` nÃ£o volatile.
50. Callback de permissÃ£o nÃ£o recupera APK.
51. Deadline total agressivo.
52. Read timeout agressivo.
53. Sem retoma.
54. Allow-list ampla.
55. minSdk enganador.
56. minSdk 0 em arquivo malformado.
57. Foco de Ã¡udio pode parar dream.
58. Restarts ignorados no dream.
59. `failed()` sem guard.
60. `changing` nÃ£o exception-safe.
61. `stop()` duplo.
62. Apenas RuntimeException capturada.
63. shutdownNow pode interromper.
64. Settings snapshot Ãºnico.
65. Noisy nÃ£o recupera.
66. Pending pode crescer.
67. Path nulo no watcher.
68. Sem overrides dream.
69. Capture-only clobber.
70. EXIF dimensÃ£o sem guard.
71. captured=0 sticky.
72. Motion Photo sem tamanho falha.
73. Embedded geometry pode falhar.
74. Motion nÃ£o cacheada.
75. CaptureDates restrito.
76. RAW orientation pode espelhar.
77. captureCache nÃ£o populado.
78. ContentDetails sem horas.
79. Flush limpa em falha.
80. NPE CollectionIndex finally.
81. Cover nÃ£o recicla.
82. MainActivity retÃ©m estado.
83. invalidate sem flush.
84. Native quality ignora cap.
85. process64Bit/maxMemory runtime.
86. Cover sem reuse.
87. save() per-row.
88. PhotoMetadata chaves grandes.
89. Motion metadata nÃ£o cacheada.
90. toRealPath caro.
91. SAF sem cap.
92. RAW eviction acima limite.
93. Sem invalidaÃ§Ã£o RAW por qualidade.
94. Backups serializam com preparaÃ§Ã£o.
95. PhotoMetadata nÃ£o thread-safe.
96. Arquitetura nÃ£o cacheada.
97. 32-bit nÃ£o testado.
98. StorageWatcher captura callback.
99. CollectionIndex singleton nÃ£o fecha.
100. Dream acumula pending.
101. Home nÃ£o adapta.
102. Overscan pequeno.
103. Legenda pequena/topo.
104. DiÃ¡logos alturas fixas.
105. Foco pouco nativo.
106. Tipografia hardcoded.
107. Home pouco informativa.
108. Overlay sem lado ativo.
109. Dream feedback mÃ­nimo.
110. Sem ajuda on-screen.
111. Sem temas.
112. asMotionVideo perde preview.
113. MediaEntry sem equals/hashCode.
114. supportedMime edge cases.
115. >50k silencioso.
116. load sem ORDER BY e roots sensÃ­veis.
117. Metadata upsert zero.
118. Sem guard finite.
119. MigraÃ§Ã£o limitada.
120. FolderSource percent-encoding.
121. display() pode lanÃ§ar.
122. seconds nÃ£o validado.
123. roots nÃ£o sanitizados.
124. save nÃ£o atÃ³mico.
125. MigraÃ§Ã£o filtro nÃ£o persistida.
126. Cache nÃ£o limpo no restore.
127. Capture-only clobber.
128. Scan nÃ£o limitado.

### O.2 Novas otimizaÃ§Ãµes
- Apagar stale update.apk.
- Redirects API.
- Cancelamento em failed().
- Fallback move.
- progress volatile.
- Persistir install pending.
- Timeout inatividade.
- Read timeout adaptativo.
- Retoma.
- Tighten URL.
- Rejeitar minSdk 0.
- Repor focusAllowed.
- Tratar restarts.
- Guard failed().
- try/finally changing.
- stop idempotente.
- Catch Exception/Throwable.
- Cancelamento cooperativo.
- Documentar snapshot.
- Testar unplug/unmount.
- Merge capture-only.
- Guard EXIF dimensÃµes.
- Refresh captured=0.
- Motion Photo sem tamanho.
- Cache Motion geometry.
- Cache Motion metadata.
- Expandir CaptureDates.
- Rever RAW orientation.
- Popular captureCache.
- Horas em duraÃ§Ã£o.
- Flush only success.
- Guard db != null.
- Reciclar cover.
- Limpar estado.
- Flush before invalidate.
- Cap native 64-bit.
- Cache arch/memory.
- Reuse bitmaps.
- Bulk insert.
- Compactar chaves.
- Cache motion metadata.
- Cache canonical paths.
- Cap early scan.
- Evict target.
- InvalidaÃ§Ã£o RAW por qualidade.
- Executor backups.
- Documentar thread-safety.
- Cache arch.
- Memory class.
- Garantir stop destroy.
- Reuse prepared list.
- Altura wrap_content.
- Focus inicial playButton.
- Safe-area margins.
- Legenda bottom/scrim.
- Browser height percentual.
- Input URI.
- DiagnÃ³stico lista.
- Foco nativo.
- Estilos resources.
- Card de estado.
- Indicador now playing.
- Overlay ajuda.
- Lado ativo.
- Progresso dream.
- Temas.
- Carregar previewUri motion.
- Definir equals/hashCode.
- Tighten MIMEs.
- Corrigir >50k.
- ORDER BY e roots normalizados.
- Guard finite.
- Documentar migraÃ§Ãµes.
- Decodificar paths.
- Validar seconds/roots.
- Save atÃ³mico.
- Persistir migraÃ§Ã£o.
- Limpar cache restore.
- Merge capture-only.
- Cap early scan.

### O.3 Novas melhorias
- Testes de rede/atualizaÃ§Ã£o.
- Logs/auditoria.
- PackageInstaller.
- Download background.
- Downloads retomÃ¡veis.
- Pinning/CT.
- VerificaÃ§Ã£o pÃ³s-instalaÃ§Ã£o.
- Rollout faseado.
- Testes foco/noisy.
- Cobertura fÃ­sica.
- Refresh por settings.
- Indicador progresso.
- Testes Motion Photo.
- Validar RAW orientation.
- Documentar fallback.
- Testar memÃ³ria real.
- Reduzir GC.
- Documentar limites.
- ValidaÃ§Ã£o UI em dispositivos.
- Overlay ajuda.
- Testes de persistÃªncia.
- DocumentaÃ§Ã£o.

### O.4 Novas inovaÃ§Ãµes
- Perfis.
- MÃºsica.
- Fade.
- Favoritos/Ã¡lbuns/tags/pesquisa.
- Temporizador.
- Legendas.
- Cast.
- Backup cloud.
- Duplicados.
- EstatÃ­sticas.
- AtualizaÃ§Ã£o automÃ¡tica.
- ExportaÃ§Ã£o diagnÃ³stico.
- Dashboard adaptativo.
- Mini-mapa.
- Painel info nÃ£o modal.
- Temas galeria/alto contraste.
- Posicionamento legenda ciente conteÃºdo.
- Overlay ajuda.
- Preview paginado.

### O.5 Nova organizaÃ§Ã£o
- Extrair controladores.
- Motor partilhado.
- Interfaces.
- DI.
- Estado/transiÃ§Ãµes.
- Lifecycle.
- UI separada.
- Constantes.
- DocumentaÃ§Ã£o.

---

## P. Prioridade atualizada (terceira vaga)

### P1
1. Keystore dedicada.
2. Guardas rÃ¡cio fit().
3. Preservar posiÃ§Ã£o drop par.
4. Retorno cedo videoEnded.
5. Wrap scanning SAF.
6. Guard SessionRecovery.
7. Reciclar bitmaps.
8. Repeat mode por fase.
9. Noisy protetor.
10. Validar AppSettings.
11. Save atÃ³mico.
12. >50k/metadata.
13. Apagar stale update.apk.
14. Guard db finally.
15. Limpar estado apÃ³s apresentaÃ§Ã£o.
16. Flush before invalidate.
17. Cap native 64-bit.
18. Wrap scanning completo.
19. Guard raiz `/`.
20. Normalizar paths.
21. Merge capture-only.
22. Guard EXIF dimensÃµes.
23. ContentDescription/live regions.
24. Contraste/alturas.

### P2
25. AudioAttributes companion.
26. Volumes zero transiÃ§Ãµes.
27. Gating HEIC/AVIF.
28. Fallback Motion Photo.
29. Onboarding.
30. Limitar reagendamentos.
31. PaginaÃ§Ã£o/limite Ã­ndice.
32. Canonicalizar paths.
33. Persistir migraÃ§Ã£o filtro.
34. Limpar cachedCollection restore.
35. Redirects API.
36. Cancelamento em failed().
37. Fallback move.
38. progress volatile.
39. Persistir install pending.
40. Timeout inatividade.
41. Read timeout adaptativo.
42. Retoma download.
43. Tighten URL.
44. Rejeitar minSdk 0.
45. Repor focusAllowed.
46. Tratar restarts.
47. Guard failed().
48. try/finally changing.
49. stop idempotente.
50. Catch Exception/Throwable.
51. Cancelamento cooperativo.
52. Documentar snapshot.
53. Testar unplug/unmount.
54. Refresh captured=0.
55. Motion Photo sem tamanho.
56. Cache Motion geometry.
57. Cache Motion metadata.
58. Expandir CaptureDates.
59. Rever RAW orientation.
60. Popular captureCache.
61. Horas duraÃ§Ã£o.
62. Flush only success.
63. Cache arch/memory.
64. Reuse bitmaps.
65. Bulk insert.
66. Compactar chaves.
67. Executor backups.
68. Documentar thread-safety.
69. Memory class.
70. Garantir stop destroy.
71. Reuse prepared list.
72. Altura wrap_content.
73. Focus inicial.
74. Safe-area margins.
75. Legenda bottom/scrim.
76. Browser height percentual.
77. Input URI.
78. DiagnÃ³stico lista.
79. Foco nativo.
80. Estilos resources.
81. Card estado.
82. Indicador now playing.
83. Overlay ajuda.
84. Lado ativo.
85. Progresso dream.
86. Temas.
87. Carregar previewUri motion.
88. Equals/hashCode.
89. Tighten MIMEs.
90. ORDER BY/roots normalizados.
91. Guard finite.
92. Documentar migraÃ§Ãµes.
93. Decodificar paths.
94. Validar seconds/roots.
95. Save atÃ³mico.
96. Persistir migraÃ§Ã£o.
97. Limpar cache restore.
98. Merge capture-only.
99. Cap early scan.

### P3
100. RefatoraÃ§Ã£o MainActivity.
101. Motor partilhado.
102. Interfaces/DI.
103. Estado/transiÃ§Ãµes.
104. Lifecycle centralizado.
105. UI separada/constantes.
106. Acessibilidade avanÃ§ada.
107. Funcionalidades extras.
108. DocumentaÃ§Ã£o/evidÃªncia.
109. PackageInstaller.
110. Download background.
111. Downloads retomÃ¡veis.
112. Pinning/CT.
113. VerificaÃ§Ã£o pÃ³s-instalaÃ§Ã£o.
114. Rollout faseado.
115. Testes foco/noisy.
116. Cobertura fÃ­sica.
117. Refresh settings.
118. Testes Motion Photo.
119. Validar RAW orientation.
120. Testar memÃ³ria real.
121. Reduzir GC.
122. Documentar limites.
123. ValidaÃ§Ã£o UI dispositivos.
124. Testes persistÃªncia.
125. DocumentaÃ§Ã£o.
