# Revisão de desempenho — 16/11/2026

Âmbito: carregamento simultâneo de dois vídeos, CPU/RAM/cache e HEVC de iPhone com imagem atrasada perante áudio normal. Revisão da versão local 0.12.1; sem alteração de código, geração de APK ou medição de reprodução física.

## O que foi possível confirmar

A consulta de dispositivos por ADB devolveu uma lista vazia. Não existe nesta sessão uma box ligada para medir CPU, RAM, frames perdidos, descodificador efetivo ou atraso audiovisual. Também não foi fornecido um original HEVC afetado. Não é possível afirmar que a lentidão persiste, desapareceu, ou resulta de um codec específico.

No código atual:

- MediaPlayers.create usa dois ExoPlayers independentes nos pares e o LoadControl padrão do Media3 1.11.1, sem política global de memória para a soma dos leitores.
- Na atividade, updateCompanion prepara o segundo leitor e suspende o principal enquanto o acompanhante carrega. No protetor, open prepara os dois leitores na mesma abertura. O custo de dois leitores existe também quando só um lado tem som.
- O lado silencioso usa volume zero e continua a reproduzir. Não existe desativação explícita da pista de áudio desse lado; volume zero não é evidência de ausência de descodificação de áudio.
- Os vídeos silenciosos repetem; a passagem para o turno direito reinicia ambos. Esses seeks/reinícios podem acrescentar trabalho de leitura e descodificação. Os turnos completos com som são um requisito do utilizador.
- O fallback atual responde a erros e buffering de 30 segundos. Não existe observação de frames perdidos ou da capacidade simultânea dos descodificadores para reagir a vídeo que continua a tocar mas se arrasta.
- Não existe instrumentação AnalyticsListener para registar descodificador escolhido, descartes, tempos de preparação ou mudanças de formatos. Diagnósticos atuais não chegam para atribuir a causa do atraso audiovisual.
- Não existe cache de vídeo SimpleCache/CacheDataSource. A cache RAW privada de 96 MiB destina-se a JPEGs incorporados e não acelera a descodificação HEVC.

## Limites dos buffers

Atualização de 1.10.1: medido e corrigido em [SHARPNESS.md](SHARPNESS.md), secção Leitura antecipada.

Foi inspecionado o código-fonte da dependência 1.11.1 efetivamente instalada. DefaultLoadControl distingue reprodução local: mínimo de um segundo, máximo de 50 segundos e alvo em bytes por pistas/localidade. Não se deve multiplicar cegamente o alvo de streaming por dois e apresentá-lo como RAM medida ou permanentemente alocada. Fornecedores content:// podem ter características diferentes de um ficheiro local; há ainda buffers dos codecs, superfícies e alocações fora do heap Java.

## Melhorias concretas a avaliar

1. Instrumentar primeiro: tempos de preparação/primeiro frame por leitor, codec efetivo e aceleração, dimensões/fps/bitrate/perfil/cor, frames perdidos por janela e estado de buffering. Medir Java e memória nativa/PSS, CPU e leituras durante a mesma amostra.
2. Definir um orçamento conjunto de buffers, dependente da memória e do número de leitores. Manter políticas distintas para ficheiro local e fornecedor remoto; evitar aumentar buffers para tentar curar falta de capacidade de descodificação.
3. Permitir adaptação a sobrecarga persistente: reduzir a prévia silenciosa ou passar os vídeos por completar a individuais, preservando os turnos completos com som e a sequência. Requer decisão e testes de comportamento; não está implementado.
4. Avaliar desativar a pista de áudio do leitor silencioso, reativando-a antes do turno audível. Medir o custo da reconfiguração e a continuidade; não basta adicionar setVolume(0), que já existe.
5. Avaliar preparar o acompanhante depois do primeiro estar pronto, sem introduzir bloqueio circular de arranque. Medir se reduz picos; a preparação escalonada não elimina o custo sustentado de dois vídeos.
6. Não acrescentar por defeito cache em disco para vídeos locais/USB. Pode duplicar leitura/escrita e ocupar armazenamento sem ajudar o codec. Cache para fornecedores remotos exige limites de tamanho, política de expulsão e invalidação.

## HEVC de iPhone: diagnóstico necessário

Imagem atrasada com áudio normal é compatível com falta de capacidade de descodificação, mas também exige excluir problemas de timestamps/intercalação, fps variável, HDR/Dolby Vision e leitura lenta. Sem ficheiro e métricas isto é uma hipótese, não um diagnóstico. A referência oficial Media3 aponta bitrate/resolução acima da capacidade do equipamento como uma das causas de stuttering.

Teste mínimo no equipamento:

- Reproduzir o original HEVC sozinho e depois no par que revela o problema, mantendo origem e opções iguais.
- Comparar original no armazenamento interno e na origem habitual, para separar leitura de descodificação.
- Registar modelo/Android da box, codec efetivo e aceleração, resolução/fps/perfil/cor, frames perdidos, CPU e PSS. Comparar com H.264 e HEVC SDR/HDR conhecidos, sem modificar o original do utilizador.
- Distinguir atraso constante de atraso crescente. Um offset de áudio não corrige vídeo que perde continuamente a cadência.

Referências primárias:

- https://developer.android.com/media/media3/exoplayer/troubleshooting
- https://developer.android.com/reference/androidx/media3/exoplayer/DefaultLoadControl
- Dependência local media3-exoplayer 1.11.1, DefaultLoadControl.java e DefaultRenderersFactory.java.

Conclusão: foram identificadas lacunas concretas de observação e gestão conjunta dos leitores. Não se confirmou lentidão nem dessincronização em execução nesta verificação. Nenhum código de reprodução, opção, dependência ou APK foi alterado.


## Verificação aprofundada — CPU, RAM e caches

Pedido direto do utilizador em 16/11/2026. Releitura do código em disco, sem implementar alterações de reprodução. A consulta ADB voltou a não listar dispositivos.

| Prioridade | Constatação no código | Melhoria proposta | Limite da conclusão |
| --- | --- | --- | --- |
| Alta | MediaPlayers usa buffers padrão independentes, sem orçamento combinado | Política conjunta de buffers para um/dois leitores, incluindo espaço para codecs, imagens e superfícies | Sem medição de PSS não há valor ideal em MiB confirmado |
| Alta | Volume zero no leitor silencioso; nenhum bloqueio explícito da pista de áudio | Avaliar desativar a pista de áudio durante a prévia e preparar a reativação antes da fase audível | Pode exigir reconfiguração e causar atraso; medir antes de ativar |
| Alta | Não existem métricas de descarte de frames e decoder efetivo | Diagnóstico leve por janelas, sem registo por frame, para distinguir falta de dados de descodificação insuficiente | Ausência de erro não demonstra reprodução fluida |
| Média | PhotoMetadata apaga o mapa inteiro ao atingir 4096 entradas | Substituir por cache limitada com expulsão LRU e separar resultados de versões/fusos | SQLite continua a permitir reaproveitamento; não é sempre uma releitura integral do vídeo |
| Média | PhotoMetadata.currentVersion antecede cada acesso à cache | Reutilizar versão verificada durante uma única preparação, com invalidação por geração/origem e nova verificação nas operações seguintes | Não remover verificação de tamanho/data de forma permanente |
| Média | RAW retém JPEG comprimido até 16 MiB e pode coexistir bitmap original com rodado | Orçamento para o pico completo; gerar apenas na dimensão necessária e evitar cópias quando a transformação é identidade | 96 MiB é limite em disco, não a RAM total da operação |
| Média | Chave RAW inclui qualidade mas não dimensão-alvo/ecrã | Incluir a dimensão efetiva na chave ou validar dimensões do ficheiro em cache | Um cache hit atual pode reutilizar uma prévia gerada para outra dimensão de saída |
| Média | Cada nova prévia RAW lista e ordena todos os JPEGs da cache | Expulsão com contagem/limiar e manutenção amortizada, conservando o limite e recuperação após reinício | O ganho depende do número de prévias e velocidade do armazenamento |
| Média | SessionPreparer cria listas intermédias para originais, grupos, seleção e elementos finais | Reduzir coleções redundantes e dimensionar listas, preservando associação Live/Motion e ordem | São sobretudo referências/objetos; não são cópias dos vídeos completos |
| Baixa a média | saveMetadata executa limpeza global do índice a cada lote guardado | Avaliar limpezas menos frequentes/por contagem, mantendo o limite de registos | Medir custo SQLite antes de introduzir contadores complexos |

### O que já protege os recursos

ImageBudget limita a dimensão das imagens e conserva limites inferiores em processos de 32 bits. A extração RAW tem amostragem e liberta os bitmaps de trabalho num bloco finally. A transição PresentationCover usa capturas reduzidas, até 960×540 por lado, sem leitor adicional. O trabalho de pesquisa/metadados está fora da interface. Estas proteções devem manter-se.

Não foi encontrado um crescimento ilimitado confirmado das caches de metadados nem uma fuga de memória demonstrada. Existem picos potenciais e políticas que podem ser mais eficientes. Libertar vistas não equivale necessariamente a libertação imediata de memória nativa/GPU; isto precisa do perfilador.

### Plano de implementação recomendado

Primeiro: métricas leves de reprodução e memória; LRU dos metadados; reaproveitamento de verificações dentro de cada preparação; correção da identidade/dimensão da cache RAW. Estas alterações visam manter o comportamento de reprodução atual.

Depois: orçamento conjunto de buffers e preparação escalonada, validados com vídeos locais e fontes remotas. Não aumentar indiscriminadamente buffers: isso não aumenta a capacidade de descodificação HEVC.

Por último: avaliar desativação de áudio da prévia e eventual modo de proteção contra sobrecarga. Reduzir fps da prévia, congelar o outro lado ou passar a reprodução individual alteram o comportamento pedido de dois vídeos simultâneos, e devem ser opções explícitas ou uma política acordada.

Cache adicional de vídeos locais/USB não é prioridade. Não recomendar limpeza automática da cache em cada arranque nem chamadas System.gc(): o primeiro destrói trabalho reutilizável e o segundo não é uma política de orçamento de memória.

### Fontes primárias adicionais

- https://developer.android.com/topic/performance/graphics/cache-bitmap
- https://developer.android.com/topic/performance/memory/manage-app-memory
- https://developer.android.com/media/media3/exoplayer/customization

Nenhuma estimativa percentual de ganho foi produzida; nenhum benchmark, teste de reprodução ou teste de RAM na box foi executado nesta revisão. Código e dependências permanecem sem alterações neste pedido.
