# Estabilidade, prévia e qualidade — 0.12.0

Versão 0.12.0, versionCode 13. Esta entrega estabiliza a apresentação e acrescenta prévia dos filtros e três opções de qualidade. Não altera os ficheiros originais.

## Utilização

Em **Opções da apresentação → Filtros de reprodução → Prévia dos conteúdos selecionados**, consultar quantos elementos ficam selecionados e quantos são excluídos por tipo, formato ou geometria. A prévia usa as opções atuais e apresenta uma amostra dos nomes, sem iniciar os leitores nem formar pares. Também está disponível no menu dos filtros. Seleções vazias ou combinações contraditórias produzem um aviso.

A contagem distingue ficheiros encontrados de componentes candidatos depois da associação Live Photos e expansão Motion Photos. Uma fotografia com vídeo incorporado pode originar dois componentes. Geometria desconhecida só é contada quando é necessária para o filtro. Durante uma pesquisa, o resultado é provisório. A prévia não confirma descodificação, áudio ou HDR. O cancelamento é cooperativo: uma operação bloqueada no fornecedor pode demorar a terminar.

Em **Opções da apresentação → Fotografias → Qualidade das fotografias**, escolher:

- **Automático**: mantém os limites seguros anteriores e equilibra qualidade e memória.
- **Económico**: limita o lado solicitado a 1536 píxeis, ou menos se o orçamento de memória o exigir.
- **Qualidade nativa quando possível**: em processos de 64 bits permite pedidos maiores, limitados pelo ecrã, memória e teto de 8192 píxeis. Em processos de 32 bits mantém o orçamento seguro do modo Automático.

O nome da terceira opção não garante reprodução píxel a píxel: a imagem de origem, o descodificador, a amostragem e a memória disponível continuam a limitar a saída. Fotografias RAW continuam a usar apenas o JPEG incorporado. A cache de pré-visualizações distingue a qualidade escolhida e respeita o ecrã do equipamento. INFO mostra as dimensões da imagem efetivamente descodificada quando disponíveis.

## Correções incluídas

- Cada leitor tem um prazo de buffering independente. Atualizar um leitor não reinicia o prazo do outro; pausa e mudança de conteúdo reiniciam a contagem apropriada.
- Erros atrasados de um conteúdo não atuam sobre o seguinte. A recuperação de pares respeita a fase com som e evita repetir o lado já ouvido.
- O protetor conserva a reprodução corrente quando recebe novidades, acrescenta elementos sem reiniciar o atual e respeita a opção de não repetir mesmo após falhas.
- Remover ou trocar um disco durante a preparação invalida resultados antigos. Uma seleção sem elementos devolve a app ao estado pronto.
- INFO pausa a apresentação e recupera a intenção anterior ao fechar; falhas de leitura também libertam esse estado. Voltar fecha primeiro os controlos visíveis.
- Diagnóstico partilhado entre atividade e protetor, sem sobrescrever registos recentes. O backup valida e codifica os dados antes de abrir o destino para escrita; autorizações de pastas são reconciliadas de forma conservadora.
- A pesquisa de pastas verifica cancelamento entre operações. Não é garantida interrupção imediata de chamadas nativas bloqueadas.
- Filtros por tipo/formato antecedem leituras mais pesadas. Ordenar pela captura de RAW não exige gerar a miniatura. Componentes Live Photos mantêm-se no mesmo bloco lógico ao ordenar.
- Geometria de vídeo considera rotação e proporção dos píxeis antes da reprodução, com leitura de cabeçalhos limitada a 4 MiB e orçamento cooperativo de um segundo; se necessário, recorre aos metadados do Android. Subintervalos de ficheiros respeitam início e comprimento. Não usa descodificadores para este probe.
- Índice SQLite v3 inclui o fuso horário e invalida cabeçalhos antigos. Leituras canceladas não ficam guardadas como metadados completos.

## Persistência e validação

Backups esquema 8 guardam também a qualidade das fotografias e aceitam esquemas 1–7; versões anteriores importam em Automático. O índice e a cache permanecem privados, fora do backup.

116 testes JVM aprovados, compilação da app e dos testes Android, lint debug/release, R8 e otimização dos recursos aprovados. Doze testes Android adicionais foram preparados e compilados, incluindo geometria anamórfica, subintervalos de ficheiros, RAW/captura, fuso, diagnóstico, backup, controlos e prévia. Não foram executados; o teste INFO existente foi reforçado.

Continuam pendentes na box: comando, duas fases audíveis, USB/permissões, fornecedores reais, HEIC/RAW/Live Photos originais, HDR/codecs, qualidade/memória em 32 e 64 bits, protetor nativo e sessões longas. Não foi gerado nenhum APK.

Pares por ocasião, horários e perfis nomeados ficam para outro lote; não fazem parte desta versão. A preparação progressiva e a nova sequência em cada volta aleatória chegaram na 1.4.0: ver [SESSION-START.md](SESSION-START.md).
