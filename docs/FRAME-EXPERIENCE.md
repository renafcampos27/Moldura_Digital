# Experiência de moldura — 0.13.0

## Funções novas

**Continuar onde parou.** Guarda o último conteúdo apresentado e retoma nele, na app e no protetor. Uma apresentação concluída sem repetição recomeça do início. Se o ficheiro já não existir, começa no primeiro. Não se aplica à ordem aleatória. Retoma o conteúdo, não o segundo exato do vídeo.

**Informação no ecrã.** Relógio, data de captura ou ambos, no canto inferior direito, com um pequeno desvio de posição entre conteúdos. Num par, a data só aparece quando é conhecida nos dois lados. No protetor, a data pode aparecer com atraso enquanto a pesquisa inicial decorre.

## Correções

| Problema | Comportamento atual |
|---|---|
| Fotografias no lixo do Android (`.trashed-*`), miniaturas, ficheiros `._*` do macOS e pastas de sistema entravam na coleção | Ignorados. Uma pasta oculta escolhida diretamente continua a ser lida |
| Um erro de leitura numa subpasta interrompia a pesquisa dessa origem | A subpasta gera um aviso e a pesquisa continua |
| Fotografias e sessões sem som pediam o foco de áudio e paravam a música de outras apps | Só os vídeos com som pedem o foco |
| No protetor, a perda do foco de áudio congelava a imagem | Continua sem som até o protetor terminar |
| Vídeo sem descodificador tocava só o som, com ecrã preto ou com a imagem anterior | Passa ao seguinte e indica o formato no Diagnóstico. A falta de descodificador de áudio também é registada |
| O protetor só começava depois de pesquisar tudo | Começa com a coleção guardada e acrescenta o que encontrar |
| Mudanças de modo HDMI, densidade ou HDR do ecrã podiam recriar a atividade e terminar a apresentação | Declaradas no manifesto e tratadas sem recriação |
| A verificação das pastas mudava o foco do comando para Iniciar | O foco mantém-se no botão em uso |
| No emparelhamento aleatório, as dimensões do mesmo ficheiro eram pedidas várias vezes | Uma leitura por ficheiro em cada emparelhamento |
| O APK descarregado ficava na cache depois de instalado ou recusado | Eliminado no arranque seguinte ou na recusa |

A verificação de atualizações pede também `GET_SIGNATURES` ao ler o APK, por precaução para o Android 9. A regra não mudou: a assinatura tem de ser igual à da app instalada.

O Diagnóstico regista falhas inesperadas (tipo e local no código, sem mensagens nem caminhos) e, no Android 11 ou superior, encerramentos por falta de memória, falta de resposta ou falha nativa. Nada é enviado para fora do equipamento.

## Backups

Esquema 9, com `resumePosition` e `screenInformation`. Os esquemas 1 a 8 continuam a ser aceites e mantêm o comportamento anterior: sem retoma e sem informação no ecrã. Versões anteriores da app não abrem backups do esquema 9.

## Por validar no equipamento

- Música de outra app durante fotografias, vídeos com som e protetor.
- Vídeo com codec não suportado, individual e em par.
- Desligar e ligar HDMI/AVR ou mudar entre SDR e HDR durante a apresentação.
- Arranque do protetor com uma coleção grande e com um disco desligado.
- Data no ecrã com ficheiros reais; legibilidade do relógio sobre imagens claras.
- Atualização pelo GitHub no Android 9.
