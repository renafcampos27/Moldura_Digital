# Ordem da coleção — 1.7.0

## O que mudou

Medido na JVM do PC (Robolectric, fora do projeto).

| Situação | 1.6.0 | 1.7.0 |
|---|---|---|
| Nomes com números | `foto 1`, `foto 10`, `foto 11`, `foto 2` | `foto 1`, `foto 2`, `foto 10`, `foto 11` |
| Nomes com acentos | `Álbum` depois de `Zoo` | `Álbum` antes de `foto` |
| Duas pastas de 50 com os mesmos nomes | Intercaladas: 99 mudanças de pasta | Ordem nova «Pasta»: 1 mudança |
| «Recentes primeiro», entra uma fotografia nova | Última em todas as voltas | Primeira a partir da volta seguinte |
| 300 fotografias sem data, arranques seguintes | Abria as 300 outra vez | Não abre nenhuma; se uma mudar, abre só essa |
| Primeira leitura das datas | Texto parado | Mostra quantas já leu: «475 de 1500» |
| Ficheiro que não respondeu em 30 s | Não voltava até reiniciar | Volta a ser tentado, até 3 vezes |

## Regras

- **Nome**: de A a Z, sem distinguir maiúsculas nem acentos, com os números por valor.
- **Pasta**: uma pasta de cada vez, com a mesma regra para os nomes das pastas. Uma pasta vem antes das suas subpastas. Alguns fornecedores de rede ou nuvem não revelam a pasta nos endereços; nesses, a ordem é a do nome.
- **Conteúdos novos**: entram no fim da volta em curso. Na volta seguinte ficam no lugar certo da ordem escolhida. No protetor de ecrã continuam no fim até ele reiniciar.
- **Datas**: um ficheiro lido sem data fica memorizado no índice privado até mudar. Um que não pôde ser aberto volta a ser lido.
- **Backups**: esquema 13, por causa da ordem «Pasta». Os anteriores continuam a abrir; versões antigas da app não abrem os novos.

`NameOrder` tem a comparação dos nomes e das pastas, sem dependências do Android. Ordenar 20 000 ficheiros demorou 0,2 a 0,5 s no PC, fora da interface.

## Por validar na box

1. Ordem «Pasta» com uma pasta de rede: os álbuns ficam seguidos?
2. Ordem por captura numa coleção grande: o contador avança, e o segundo arranque é rápido?
