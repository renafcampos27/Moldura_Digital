# MolduraTV

App de álbum multimédia para Android TV, Google TV e boxes Android. Fotografias e vídeos na mesma apresentação, com navegação pelo comando. Nome provisório. Versão atual: **1.11.0** (`versionCode 33`).

## Utilização

1. Abrir o projeto no Android Studio, gerar o APK e instalá-lo em Android 8.0 ou superior.
2. Abrir **MolduraTV** no menu de aplicações.
3. Em **Pastas → Permissões de ficheiros → Autorizar / gerir**, autorizar o acesso aos ficheiros partilhados para ler o armazenamento interno e os discos. As pastas da própria app não exigem essa autorização.
4. Escolher **Adicionar pasta**, navegar dentro da própria MolduraTV até à pasta pretendida e escolher **Usar esta pasta**. Repetir para juntar várias origens. As subpastas são incluídas.
5. Em **Opções da apresentação**, escolher o tempo e o número de fotografias por ecrã, os vídeos, a ordem e a repetição, os filtros e a informação no ecrã.
6. Escolher **Iniciar apresentação**.

Por predefinição, cada fotografia dura 60 segundos. Os vídeos mantêm a duração original e o som. A coleção repete. A app apenas lê os conteúdos; retirar uma pasta da coleção não apaga ficheiros.

## Fotografias e vídeos lado a lado

As fotografias e os vídeos têm opções separadas.

**Opções da apresentação → Fotografias → Fotografias por ecrã:**

- **Automático** (predefinido): duas quando são seguidas e ficam com bom tamanho. As 16:9 aparecem sozinhas.
- **Sempre uma**.
- **Duas, com 16:9 e 4:3 uma de cada vez**: só as verticais e quadradas aparecem lado a lado.
- **Duas, com 16:9 uma de cada vez**: as verticais, quadradas e 4:3 aparecem lado a lado.
- **Sempre duas**: qualquer formato, incluindo 16:9. Fica sozinha apenas a última de um total ímpar, ou uma fotografia cujas dimensões não se conseguem ler.

**Opções da apresentação → Vídeos → Vídeos verticais:** Automático, Um de cada vez ou Dois lado a lado. Os vídeos horizontais aparecem sempre sozinhos.

Não se misturam fotografias com vídeos. A orientação EXIF das fotografias e a rotação dos vídeos são consideradas quando os metadados estão disponíveis.

Nas opções de fotografias que começam por **Duas** e em **Sempre duas**, a app procura a fotografia seguinte que serve para o par, mesmo que haja vídeos ou outras fotografias pelo meio. Por isso, a ordem pode mudar ligeiramente. Os parágrafos seguintes descrevem o modo **Automático** e os vídeos.

Nas ordens **Nome** e **Data**, os pares usam elementos consecutivos, preservando a sequência. Na ordem **Aleatória**, a app procura um formato semelhante entre os próximos elementos do mesmo tipo (até 12 candidatos), sem atravessar uma mudança entre foto/vídeo. A ordem aleatória continua a variar entre sessões e nenhum elemento é duplicado ou descartado por esse agrupamento.

Os dois conteúdos são apresentados inteiros, encostados e sem separador. Partilham a mesma altura; cada largura respeita a proporção original. Podem sobrar faixas pretas nas margens exteriores: preencher todo o ecrã nem sempre é possível sem cortar ou deformar. O modo inteligente nunca aplica corte às fotografias nem aos vídeos verticais identificados, mesmo que o preenchimento com corte esteja ligado para vídeos horizontais/modo clássico.

Ao abrir um vídeo, a app confirma as dimensões e proporção dos píxeis comunicadas pelo leitor. Corrige a geometria uma vez quando ambos os lados estão identificados e mantém-na durante as duas fases de som. Se o leitor identificar um vídeo horizontal onde os metadados indicavam retrato, o par passa a elementos individuais.

Nas mudanças de apresentação SDR, a app tenta conservar uma imagem temporária da apresentação anterior até a seguinte estar visível. A cópia tem resolução limitada e não abre leitores adicionais. Se a cópia falhar, a troca continua normalmente; não é prometida ausência total de ecrãs pretos em todos os equipamentos. Vídeos identificados como HDR e fotografias identificadas como gamut alargado/gainmap não são convertidos para essa imagem SDR temporária. O fundo permanece preto, sem efeito desfocado.

O par de fotografias usa **um único intervalo**: com 60 segundos definidos, ambas ficam visíveis durante 60 segundos. O intervalo das fotografias não corta vídeos.

**Vídeos em duas fases, com som de um de cada vez:** primeiro, o da esquerda passa integralmente com som enquanto o da direita passa sem som e repete se necessário. Quando o da esquerda termina, o da direita **recomeça do início, agora com som**, e passa integralmente. Durante essa segunda fase, o da esquerda passa em repetição sem som. Quando o da direita termina a sua vez com som, a app avança para a apresentação seguinte. Assim, cada vídeo tem uma reprodução completa com som, independentemente das durações ou das repetições anteriores sem som.

O reinício da pré-visualização sem som não reinicia nem pausa o vídeo com som. A duração do par corresponde às duas reproduções com som, mais o tempo de preparação necessário. **Desligar som** silencia ambos, mantendo as duas fases. Pausa e avanço pelo comando atuam sobre o par. Nos pares de vídeos, os controlos apresentam pausa/retoma e navegação, sem uma barra de procura única para dois tempos diferentes.

Elementos sem par ou sem dimensões conhecidas aparecem individualmente; vídeos horizontais/quadrados continuam individuais. As opções **Sempre uma** e **Um de cada vez** apresentam um elemento por vez. Ao sair da app, ambos os leitores são libertados; ao regressar, as duas posições e a vez de reprodução com som são recuperadas com a apresentação pausada.

Se uma das fotografias de um par falhar, a outra continua sozinha. Se falhar a reprodução de dois vídeos em simultâneo, a sessão passa a tentar os dois individualmente, preservando a sua ordem. A capacidade de reproduzir dois vídeos ao mesmo tempo, sobretudo 4K/HDR, precisa de confirmação na box. Os originais não são alterados nem convertidos numa montagem. Os testes Android preparados foram apenas compilados; não foram executados nesta versão.

**Comando:** os controlos começam ocultos. OK ou cima/baixo abre uma barra no fundo do ecrã; a imagem encolhe para caber por cima e nunca fica tapada. A barra tem Anterior, Pausa/Continuar, Seguinte e Informação e, quando há um só vídeo no ecrã, −10 s, +10 s e o tempo. Mantém-se aberta ao mudar de elemento e fecha após 5 segundos sem utilização; em pausa fica aberta. Com a barra fechada, esquerda/direita muda de elemento sem mostrar nada; Reproduzir/Pausa controla a reprodução. Voltar fecha os controlos visíveis; com estes ocultos, regressa à coleção. Os botões físicos de volume controlam o volume do Android/TV. O ecrã mantém-se ligado durante a apresentação. Ao sair para outra app, o leitor liberta os recursos; ao regressar, a sequência fica pausada na posição anterior, com a barra aberta em Continuar. Após o processo ser encerrado pelo sistema, a app reabre na coleção.

## Origens e limites atuais

- USB, disco externo e armazenamento interno: navegador incluído na MolduraTV, sem depender de gestores de ficheiros nem do seletor Android. São apresentados os volumes montados, as pastas da própria app e a opção de introduzir um caminho absoluto.
- **Pastas → Permissões de ficheiros** mostra o estado de leitura/escrita, abre a autorização de todos os ficheiros no Android 11+ e pede permissões de armazenamento no Android 8–10. Inclui acesso às definições da app se for necessário gerir uma autorização recusada.
- As áreas privadas de outras apps e certas pastas do sistema continuam protegidas pelo Android. As pastas próprias da MolduraTV são apresentadas diretamente, incluindo a pasta externa dentro de `Android/data/pt.molduratv/files`, quando o volume está disponível. Ficheiros nessas pastas são removidos ao desinstalar a app.
- Rede/NAS: **Pastas → Adicionar pasta de rede ou outra app**, quando existir um seletor/fornecedor compatível. Instalar um gestor de ficheiros não garante esse suporte. **Esta versão não tem cliente SMB/WebDAV próprio**, nem descoberta de NAS. Uma pasta de rede montada como diretório e acessível pelo Android também pode ser indicada por caminho.
- Várias pastas são agregadas. Entradas com o mesmo URI são deduplicadas; fornecedores diferentes podem atribuir URIs diferentes ao mesmo ficheiro físico.
- A coleção é verificada ao abrir/regressar à app e após eventos de montagem/remoção de volumes; também pode ser atualizada em **Pastas → Atualizar coleção**. Pastas sem acesso produzem um aviso e não impedem a leitura das restantes.
- A ordem pode usar nome, pasta, modificação, aleatória ou **data de captura**; as datas podem começar pelas mais antigas ou pelas mais recentes. Captura usa metadados EXIF/vídeo e recorre à modificação quando não há data válida. A ordem aleatória é baralhada outra vez em cada repetição.
- Ficheiros que falham são retirados da sessão. Após 30 segundos em buffering ativo, tenta-se o seguinte. Se todos falharem, a app regressa à coleção.
- JPEG, HEIC/HEIF, PNG, WebP, BMP, AVIF e os contentores de vídeo comuns são candidatos à reprodução. A extensão reconhecida não garante descodificação.
- 4K/1080p/720p/480p, codecs, áudio e HDR dependem do dispositivo, versão Android, ficheiro e ecrã. Não existe conversão/transcodificação nesta versão. HEIC e HDR precisam de validação real; AVIF exige suporte do sistema.
- Os conteúdos são processados pelo Media3; não há filtros artificiais para aumentar resolução nem promessa de HDR em equipamento SDR.

## Live Photos, RAW, captura, informação e protetor — 0.12.1

- **Live Photos:** em Opções da apresentação, associar JPEG/HEIC/HEIF e MOV com o mesmo nome-base e pasta. Escolher fotografia, vídeo, ambos juntos ou ficheiros independentes. Casos ambíguos e fornecedores com IDs opacos ficam separados. A predefinição é fotografia e vídeo juntos.
- **RAW:** tenta a pré-visualização JPEG incorporada em DNG, NEF/NRW, ARW, CR2, ORF, RW2, PEF, SRW e RAF. Não revela dados do sensor nem altera originais. Cache privada limitada; sem pré-visualização compatível, aplica o tratamento de falhas. Incluído nos filtros.
- **Vídeo:** pesquisa/filtros incluem MPEG/MPG/MPE/VOB/MOD, FLV, F4V, M2T/TOD e 3G2. Contentor reconhecido não garante codecs compatíveis. Sem menus DVD, codecs adicionais ou transcodificação.
- **Informação:** INFO/Menu no comando, ou botão Informação nos controlos, mostra detalhes de cada lado: formato, tamanho, dimensões, datas e dados de vídeo/áudio disponíveis no leitor.
- **Ordem pela captura:** Opções da apresentação → Ordem e repetição → Ordem da coleção → Data de captura; usa EXIF/vídeo, com alternativa pela modificação. Metadados sem fuso usam a hora local da box.
- **Protetor de ecrã Android TV:** serviço nativo incluído e habilitado por predefinição. No ecrã inicial, abrir Protetor de ecrã Android TV → Abrir definições e selecionar MolduraTV. A app não pode substituir silenciosamente a escolha do sistema. Usa as pastas/opções da app, apresenta os conteúdos inteiros e termina ao usar o comando. Disponibilidade e início automático dependem do firmware.

Instruções e limites em [Live Photos, RAW e protetor de ecrã](docs/LIVE-RAW-DREAM.md). Testes de equipamento continuam pendentes.

## Filtros de reprodução — 0.10.0

Em **Opções da apresentação → Filtros de reprodução**, definir regras independentes para **Fotografias** e **Vídeos**. Permite incluir/excluir cada tipo e combinar várias orientações, proporções e formatos de ficheiro. Exemplo: fotografias apenas em 4:3/3:4 juntamente com vídeos apenas verticais. Dentro de cada lista basta corresponder a uma escolha; entre listas é necessário cumprir todas. Os filtros são aplicados antes dos pares, também a origens recuperadas, sem alterar os originais. As opções ficam guardadas nos backups esquema 6; backups anteriores importam sem filtros.

Inclui **Todos / Nenhum**, **Ver seleção atual** e reposição de todos os conteúdos. Se nada corresponder, a app avisa antes de abrir o leitor. A contagem da coleção mantém o total encontrado nas pastas. Dimensões desconhecidas e outras proporções têm opções próprias. Detalhes, exemplos e limites em [Filtros de reprodução](docs/PLAYBACK-FILTERS.md).

## Memória, índice, diagnóstico e Motion Photos — 0.9.0

- Fotografias grandes são descodificadas com um limite adaptado à resolução, à memória disponível para a app e ao processo de 32/64 bits. Desde a 1.10.0, a conta é feita foto a foto, e nas boxes comuns passam a ter a nitidez toda do ecrã. Em boxes com pouca memória, a resolução apresentada pode ser reduzida para limitar o tamanho do bitmap. Os originais e os vídeos não são convertidos.
- Um índice privado guarda a última coleção e metadados com data/tamanho conhecidos. Permite começar a apresentação da coleção anterior enquanto a app verifica as pastas. A informação guardada é provisória: a verificação atualiza a coleção e os conteúdos indisponíveis continuam sujeitos ao tratamento de falhas.
- **Backups e manutenção → Diagnóstico** apresenta as últimas falhas e eventos de armazenamento. Permite **Limpar histórico** e **Reconstruir índice**, sem apagar fotografias, vídeos ou pastas selecionadas.
- A remoção de um volume local retira os seus elementos da sessão e tenta continuar nas outras origens. Ao voltar a ligar o disco, novos elementos encontrados podem entrar nas próximas apresentações, sem interromper a vez de reprodução com som do par atual. Depende dos eventos enviados pelo Android; fornecedores de documentos/rede podem exigir atualização manual.
- Em **Opções da apresentação → Fotografias → Motion Photos**, escolher **Fotografia** (predefinido), **Movimento** ou **Fotografia e movimento**. Reconhece metadados XMP de determinadas fotografias com vídeo incorporado; a reprodução depende do Media3 e do sistema. Para fotografia e MOV separados, existe agora a opção Live Photos, com associação pelo mesmo nome-base na mesma pasta.

Detalhes e limites em [Multimédia e recuperação](docs/MEDIA-AND-RECOVERY.md). O backup inclui as opções, mas não inclui o índice nem o histórico de diagnóstico.

## Guardar e restaurar backups

No ecrã inicial, abrir **Backups e manutenção**:

- **Guardar backup**: navegar no armazenamento da própria app e escolher a pasta de destino do ficheiro `MolduraTV-backup-AAAAmmdd-HHmmss.json`. Inclui a seleção de pastas, o tempo das fotografias, a ordem, o modo inteligente, o enquadramento, o som, a repetição, os filtros e os modos Motion Photos/Live Photos. As fotografias e os vídeos não são copiados. Um backup existente com o mesmo nome é preservado.
- **Restaurar backup**: escolher um ficheiro, rever o resumo e confirmar **Restaurar**. A seleção de pastas e as opções atuais são substituídas. **Cancelar** mantém a configuração anterior. Ficheiros inválidos são recusados antes de alterar a configuração.
- **Rever acesso às pastas** (no menu **Pastas**): escolher uma pasta e voltar a associá-la a uma localização; pastas locais usam o navegador incluído e pastas de documentos usam o seletor Android.
- **Guardar na rede ou noutra app** e **Restaurar da rede ou de outra app**: exportação/importação opcional através do seletor Android, quando este existir.

O backup contém as referências das pastas; as autorizações de acesso são geridas pelo Android e não são transferidas no ficheiro. Depois de reinstalar a app, mudar de box ou mudar uma pasta, pode ser necessário autorizá-la novamente. Uma pasta marcada como **Autorizada** tem uma autorização guardada, mas o disco/rede ainda precisa de estar disponível. Cancelar a autorização preserva a seleção anterior.

O ficheiro JSON pode ser guardado numa pasta gravável escolhida no navegador, incluindo pen, disco ou armazenamento interno. Para o conservar após desinstalar a app, escolher uma localização fora das pastas próprias da MolduraTV. Desde o esquema 7, guarda também a opção Live Photos, filtros e Motion Photos. Importa os esquemas 1 a 6; os anteriores ao 6 usam filtros livres e os anteriores ao 7 mantêm Live Photos independentes, usando Fotografia para Motion Photos quando essa opção não existe: uma opção inteligente anteriormente desligada passa a Individual; quando ligada, passa a Automático. Admite até 512 pastas e limita a leitura a 1 MiB. O acesso de escrita depende também de o disco estar montado para escrita.

## Organização

```text
app/src/main/java/pt/molduratv/  Interface, definições, pesquisa e coleção
app/src/main/res/               Tema e identidade visual TV
app/src/test/                   Testes das regras da coleção
docs/                          Plano, arquitetura e validação
scripts/                       Validar sem gerar APK; utilitários manuais
releases/                      Artefactos históricos das primeiras versões
```

## Atualizar a aplicação pelo GitHub

**Backups e manutenção → Procurar atualizações** procura uma Release estável em [renafcampos27/Moldura_Digital](https://github.com/renafcampos27/Moldura_Digital/releases). A pesquisa é iniciada pelo utilizador. Se existir uma versão superior, apresenta a versão e o tamanho, permite descarregar e abre o instalador do Android depois de verificar o ficheiro. O Android pode pedir autorização para instalar atualizações a partir da MolduraTV.

O atualizador verifica o SHA-256 indicado pelo GitHub, o tamanho, a identificação `pt.molduratv`, a versão, o `versionCode`, o Android mínimo e a mesma assinatura da aplicação instalada. A instalação exige confirmação no Android. As operações de rede têm limites de tempo e tamanho e podem ser canceladas.

O utilizador gera e assina cada APK no Android Studio e anexa-o manualmente a uma Release pública, com tag como `v0.4.1`. Não são gerados pacotes por scripts ou workflows deste projeto. Seguir o [guia de publicação e teste das atualizações](docs/GITHUB-UPDATES.md).

Se não houver Releases ou não existir um APK compatível, a app apresenta uma mensagem. A consulta ao endpoint `releases/latest` feita em 16/10/2026 devolveu HTTP 404: ainda não havia uma Release publicada na data desta implementação.

## Desenvolvimento

A variante **release** tem R8 ativo: remoção de código não utilizado, otimização e ofuscação, além de redução e otimização de recursos. A depuração fica desativada. A configuração usa `proguard-android-optimize.txt` e as regras das bibliotecas; não preserva indiscriminadamente pacotes inteiros. Ver [configuração e validação da release](docs/RELEASE.md).

Abrir esta pasta no Android Studio. Requisitos: JDK do Android Studio, Android SDK Platform 37 e Build Tools instalados. O projeto usa AGP 9.5.3, Gradle 9.9.4 e Media3 1.11.1, com versões fixas. `local.properties` contém apenas o caminho local do SDK e é ignorado pelo Git.

**O utilizador gera sempre os APKs no Android Studio.** O agente trabalha no código, documentação e validação sem empacotamento. Os APKs já existentes em `releases/` são históricos e não são atualizados por estes scripts.

No PowerShell, `./scripts/build.ps1` compila as classes, executa os testes unitários e a análise estática; não gera nem copia APKs. Para instalar manualmente um APK já gerado no Android Studio: `./scripts/install.ps1 -ApkPath 'caminho-do-apk'`. A instalação necessita de depuração autorizada no equipamento.

`./scripts/build.ps1 -Release` executa o R8, a otimização de recursos e a análise estática release, e verifica os testes unitários. Produz apenas os resultados intermédios e relatórios de otimização, sem gerar, assinar ou copiar APKs. Ao publicar uma versão gerada no Android Studio, conservar o `mapping.txt` dessa geração para interpretar relatórios de erros ofuscados.

Os testes de integração que exigem a geração de pacotes devem ser executados pelo utilizador no Android Studio. O utilitário `./scripts/test-device.ps1 -Serial emulator-5554` apenas executa os testes se a app e o respetivo pacote de testes já estiverem instalados; não gera nem instala pacotes. Os testes usam imagens e vídeo sintéticos e substituem temporariamente as opções da coleção, repondo-as no fim de cada teste.

Consultar [plano e arquitetura](docs/PLAN.md) e [validação](docs/VALIDATION.md) antes de considerar esta versão pronta para uso permanente.









## Atualização 0.12.1

Prévia dos filtros, qualidade das fotografias e correções de reprodução, armazenamento e metadados: [instruções e limites](docs/STABILITY-AND-QUALITY.md). Backups desta versão: esquema 8; índice privado: versão 3.


## Correção 0.12.1 — centragem dos pares

Fotografias e vídeos ficam centrados separadamente nas metades esquerda e direita, também no protetor. Cada lado preserva a sua proporção e cabe integralmente na respetiva metade; o espaço preto pode existir entre os conteúdos. Ângulos negativos ou equivalentes são normalizados no cálculo da geometria. INFO inclui a rotação indicada pelo vídeo. A investigação dos vídeos que aparecem deitados continua dependente de um original afetado; esta alteração não confirma a correção desse sintoma na box.


## Continuidade e HDR — 0.12.3

Repetição nativa da prévia esquerda e avanço nativo nas coleções inteiramente individuais. Nova opção informativa **4K, HDR e Dolby Vision (automático)**, disponível também em ecrãs SDR. Não garante descodificação/composição HDR em qualquer equipamento. [Funcionamento, testes e limites](docs/CONTINUITY-HDR-CONTROLS.md).


## Experiência de moldura — 0.13.0

- **Opções da apresentação → Ordem e repetição → Continuar onde parou**: retoma no último conteúdo apresentado, na app e no protetor. Ligado por predefinição; não se aplica à ordem aleatória.
- **Opções da apresentação → Informação no ecrã**: relógio, data de captura ou ambos. Desligada por predefinição.
- A pesquisa ignora o lixo do Android, miniaturas e pastas de sistema. As fotografias deixam de interromper a música de outras apps.

[Funcionamento, correções e limites](docs/FRAME-EXPERIENCE.md). Backups desta versão: esquema 9.


## Versão 1.0.0

Consolida as funcionalidades e correções da experiência de moldura na versão **1.0.0** (`versionCode 18`), mantendo backups no esquema 9 e índice privado na versão 3. Compilada com AGP 9.5.3 e Gradle 9.9.4.

## Interface — 1.1.0

Barra de controlos por baixo da imagem, escolha de uma ou duas fotografias por ecrã e menus organizados por categorias. [Funcionamento e limites](docs/INTERFACE.md).

## Vídeos de câmaras digitais antigas — 1.3.0

Reproduz AVI e MOV em Motion JPEG e MPG em MPEG-1, com o som que essas câmaras gravavam. A imagem e o som são descodificados pela própria app. [Formatos e limites](docs/OLD-CAMERAS.md).

## Música de fundo e pausa visível — 1.4.0

Com **Música de fundo** ligada, a música de outra app (por exemplo o Spotify) pausa nos vídeos com som e volta nas fotografias, e os controlos ganham o botão Música. Uma apresentação em pausa mantém a barra à vista. [Funcionamento e limites](docs/BACKGROUND-MUSIC.md). Backups desta versão: esquema 11.

A apresentação começa sem esperar pela coleção toda, a ordem aleatória muda em cada volta e as datas podem começar pelas mais recentes. [Medições e limites](docs/SESSION-START.md).

## Escolher o que passa e quando parar — 1.5.0

Ligar e desligar pastas sem as retirar da coleção, esconder um conteúdo a partir de **Informação** e terminar a apresentação após algumas horas sem usar o comando. [Regras e limites](docs/SELECTION.md).

Na 1.5.1, a barra de controlos tem uma linha inteira para o nome e o tempo, e esconder um conteúdo deixou de bloquear a app em coleções grandes.

## Dias seguidos ligada — 1.6.0

As fotografias novas entram na apresentação sem a reiniciar, uma pasta que falhe por instantes volta sozinha e um vídeo longo continua onde ficou. Em pausa, o ecrã pode descansar. [Regras, medições e limites](docs/LONG-SESSIONS.md).

## Ordem — 1.7.0

A ordem por nome põe `foto 2` antes de `foto 10`, e a ordem nova **Pasta** mostra um álbum de cada vez. [Regras e limites](docs/ORDER.md). Backups atuais: esquema 13.

## Percorrer a coleção — 1.11.0

Manter ← ou → premido percorre a coleção, devagar no início e depois mais depressa, com a posição e a pasta à vista. Ver [INTERFACE.md](docs/INTERFACE.md).

## Primeira leitura — 1.10.2

Cada fotografia nova é aberta uma só vez e, nas pastas de rede, as datas são lidas quatro de cada vez. Ver [SHARPNESS.md](docs/SHARPNESS.md).

## Leitura antecipada — 1.10.1

Os vídeos em pastas de rede ou pens lentas mantêm a reserva cheia, e o conteúdo seguinte começa a ser lido 10 segundos antes. Ver [SHARPNESS.md](docs/SHARPNESS.md).

## Nitidez e rede — 1.10.0

As fotografias são lidas com a resolução que o ecrã mostra sempre que a memória o permite, e as pastas de rede deixam de ser consultadas ficheiro a ficheiro antes da apresentação. Ver [SHARPNESS.md](docs/SHARPNESS.md).

## Pastas — 1.9.0

**Ver uma pasta**, no ecrã inicial, apresenta só um álbum, sem alterar as opções. Os ficheiros apagados saem da apresentação sem avisos de erro, e uma pasta de rede adormecida volta a ser tentada sozinha. Ver [FOLDERS.md](docs/FOLDERS.md).

## Menus e janelas — 1.8.0

O botão escolhido vê-se em todas as janelas, o menu da ordem cabe no ecrã e **Informação** mostra a pasta do ficheiro. [Medições e limites](docs/CLARITY.md).
