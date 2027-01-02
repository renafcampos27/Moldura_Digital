# Nitidez e rede — 1.10.0

## O que mudou

Medido na JVM do PC com o leitor real (Robolectric, fora do projeto), num ecrã de 1920×1080. A percentagem compara os pontos da fotografia lida com os que o ecrã mostra; abaixo de 100%, a imagem é esticada.

| Box com 192 MB para a app, «Automático» | 1.9.0 | 1.10.0 |
|---|---|---|
| Telemóvel, 4000×3000 | 69% | 100% |
| Telemóvel ou compacta, 4608×2592 | 60% | 100% |
| Compacta, 3648×2736 | 63% | 100% |
| Reflex, 5184×3456 | 80% | 100% |
| Reflex, 6000×4000 | 93% | 100% |

| Outras medições | 1.9.0 | 1.10.0 |
|---|---|---|
| Com 128 MB: 6000×4000 | 46% | 93% |
| Com 128 MB: 5184×3456 | 80% | 80% |
| Ao mudar com o comando, cópia da fotografia que sai | 960×540, 14 ms na linha principal | A própria fotografia, 0,9 ms |
| 300 fotografias de rede, pedidos para preparar a apresentação | 300 a 600 | 0 |

Os tempos servem para comparar, não para prever a box.

## Porquê

- **Nitidez**: os ficheiros só podem ser reduzidos para metade, um quarto, um oitavo. A conta anterior usava um limite único, como se todas as fotografias fossem quadradas e gastassem 8 bytes por ponto. Por pouco que passassem dele, caíam para metade. Agora cada fotografia é vista antes: proporção, bytes por ponto e rotação. O limite de memória é o mesmo em 64 bits. Em 32 bits passa a ser dito em memória, 32 MB, em vez de 2048 pontos de lado, que gastavam o mesmo.
- **Memória usada**: uma fotografia nítida ocupa mais, por exemplo 11 MB em vez de 3 MB a 4000×3000, sempre dentro do limite. Se a box ficar lenta ou o Diagnóstico falar de falta de memória, **Qualidade das fotografias → Económico** volta a usar imagens pequenas.
- **RAW**: a pré-visualização usa a mesma conta, mas não foi ensaiada com ficheiros RAW.
- **Rede**: a data e o tamanho de cada ficheiro vinham da procura nas pastas e eram perguntados outra vez, um a um. Agora só se pergunta quando a apresentação começa antes de a procura acabar. Nos ficheiros locais continua a confirmar-se, porque é imediato.

## Por validar na box

1. As fotografias veem-se mais nítidas do que na versão anterior?
2. Com pares e fotografias grandes, a apresentação continua fluida ao fim de uma hora?
3. Uma coleção grande numa pasta de rede começa mais depressa?
