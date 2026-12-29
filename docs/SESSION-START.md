# Arranque, ordem e protetor — 1.4.0

## O que mudou

| Área | Antes | Depois |
|---|---|---|
| Arranque | Lia as medidas da coleção toda antes da primeira imagem | Mostra as primeiras e lê o resto por trás |
| Ordem aleatória | Uma sequência, repetida em todas as voltas | Baralha outra vez em cada volta, na app e no protetor |
| Ordem por data | Só mais antigas primeiro | Também mais recentes primeiro, por modificação e por captura |
| Enquadramento | Dentro de Vídeos | Em Opções da apresentação, com indicação do que abrange |
| Protetor de ecrã | Refazia a disposição do ecrã em todos os fotogramas | Só quando o tamanho ou o lugar mudam |

## Como funciona

- `PhotoSlides.Arranger` decide um ecrã de cada vez e só pede os ficheiros de que esse ecrã depende. O resultado é igual ao da coleção preparada inteira.
- `SessionPreparer.Session` trabalha em passos de cerca de 300 ms. Entre passos, a mesma tarefa de fundo lê datas e detalhes. As entregas vão crescendo, para a lista do leitor não ser refeita a cada passo.
- Enquanto prepara, a barra mostra "A preparar a coleção…". Chegar ao fim do que está pronto espera pelo seguinte: não termina nem volta ao início.
- `CollectionOrder.round` baralha cada volta. Os pares mantêm-se juntos e o último ecrã de uma volta nunca é o primeiro da seguinte.
- As ordens 4 e 5 entram no esquema 11 dos backups; esquemas anteriores com esses valores são recusados.

## Medições

Na JVM do PC, com a atividade e o leitor reais (Robolectric, fora do projeto), 3000 fotografias, "Automático" e o mesmo teste no código da 1.3.0 e no da 1.4.0:

| Arranque até à primeira imagem | 1.3.0 | 1.4.0 |
|---|---|---|
| Primeira vez | 8,1 s | 2,6 s |
| Vezes seguintes | 0,6 a 0,8 s | 0,6 s |

Protetor com uma fotografia parada: 506 420 passagens de disposição em 3799 s simulados (cerca de 133 por segundo) com o comportamento antigo; 2 no total com a correção.

Também simulados: fim da parte pronta, 12 ficheiros estragados no início, todos estragados, sair e voltar durante a preparação, pesquisa que termina a meio, retomar na fotografia 2001 e quatro voltas aleatórias, com e sem pares.

## Limites

- As ordens por captura precisam de ler todas as datas antes de começar. A primeira vez continua a demorar.
- "Continuar onde parou" só abre quando a preparação chega a esse conteúdo.
- Se um disco for ligado ou retirado durante a preparação, o resto entra depois da nova pesquisa.
- Nada foi medido numa box. Os tempos do PC servem para comparar, não para prever.

### Por validar na box

1. Primeira apresentação com muitas fotografias: começa depressa e a barra acaba por mostrar o total?
2. Vídeos nos primeiros minutos, enquanto prepara: correm sem soluços?
3. Ordem aleatória com repetição: a segunda volta é diferente?
4. Protetor de ecrã: fotografias, pares e vídeos continuam bem colocados?
