# Menus e janelas mais claros — 1.8.0

## O que mudou

Medido na JVM do PC, com a atividade real a 1920×1080 (Robolectric, fora do projeto).

| Situação | 1.7.0 | 1.8.0 |
|---|---|---|
| Foco num botão das janelas, como Informação | Contraste de 1,0 a 1,1:1: não se via qual estava escolhido | 6,4:1, com contorno, também nas listas |
| Menu da ordem | 7 linhas, «Aleatória» cortada no fundo | 5 linhas, todas à vista, e «Começar por» à parte |
| Procura nas pastas de 30 em 30 min, com ficheiros excluídos por filtros | Preparava a coleção inteira em todas | Só na primeira |
| Ordem aleatória, Anterior logo após uma nova volta | Mostrou a fotografia acabada de ver em 1 de 6 | 6 de 6 |
| Box desligada da corrente a meio de um vídeo | Perdia o instante | Fica guardado de minuto a minuto |

## Ecrãs

- **Início**: sem pastas, mostra só o que fazer a seguir, sem a linha de zeros. O tempo aparece como nos menus: «1 minuto por fotografia».
- **Ordem e repetição**: «Ordem da coleção» escolhe o critério e «Começar por» escolhe entre mais antigas e mais recentes. As escolhas e os backups anteriores mantêm-se; o esquema continua a ser o 13.
- **Informação**: mostra a pasta do ficheiro, quando o endereço a revela, e os números com vírgula.
- **Janelas do Android**: usam as cores da app, definidas em `styles.xml` (`AppDialog`) e `drawable/dialog_focus.xml`.

## Verificado e sem problema

A memória não cresce com as mudanças de conteúdo: 160 mudanças de pares não deixaram nenhum objeto da app ou do leitor por libertar. O que cresceu pertence aos registos do simulador.

## Por validar na box

1. O foco nas janelas vê-se bem a partir do sofá?
2. Desligar a box da corrente a meio de um vídeo longo: continua perto do mesmo instante?
