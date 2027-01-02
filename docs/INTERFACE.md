# Interface — 1.1.0

## Menus

```text
Ecrã inicial
├── Iniciar apresentação
├── Ver uma pasta
├── Adicionar pasta
├── Opções da apresentação
│   ├── Fotografias: tempo, fotografias por ecrã, qualidade, Motion Photos, Live Photos
│   ├── Vídeos: som, vídeos verticais, 4K/HDR/Dolby Vision
│   ├── Ordem e repetição: ordem, começar por, repetir, parar sozinha, continuar onde parou
│   ├── Filtros de reprodução: fotografias, vídeos, prévia, seleção atual, repor
│   ├── Enquadramento (aqui desde a 1.4.0; antes em Vídeos)
│   ├── Informação no ecrã
│   └── Música de fundo (1.4.0)
├── Pastas: adicionar, adicionar da rede, pastas na apresentação, retirar, conteúdos escondidos, atualizar, permissões, rever acesso
├── Protetor de ecrã
└── Backups e manutenção: guardar, restaurar, rede, atualizações, diagnóstico
```

Todos os menus usam o mesmo painel lateral (`MenuPanel`). Os do ecrã inicial estão em `HomeMenus` desde a 1.5.1. Cada linha mostra o valor atual, as listas abrem na opção escolhida e Voltar regressa ao nível anterior. Cores, foco e texto estão em `TvStyle`. As confirmações e as listas de seleção múltipla continuam a usar os diálogos do Android.

## Controlos da apresentação

`PresentationBar` ocupa 108 dp no fundo do ecrã (92 até à 1.5.0): o nome e a posição numa linha, os botões noutra. Enquanto está aberta, a área da imagem (`stage`) encolhe na mesma medida, por isso nada fica tapado; ao fechar, a imagem volta ao tamanho total. O enquadramento dos pares é recalculado para a área disponível.

- OK, cima ou baixo abre a barra com o foco em Pausa. Voltar fecha a barra; Voltar outra vez termina a apresentação.
- Anterior e Seguinte mantêm a barra aberta. Fecha após 5 segundos sem utilização, ou mais tarde se a acessibilidade do Android o pedir. Desde a 1.4.0, em pausa fica aberta e, com Música de fundo ligada, tem o botão Música: ver [BACKGROUND-MUSIC.md](BACKGROUND-MUSIC.md).
- Quando há um só vídeo no ecrã, mostra o tempo, o progresso e os botões −10 s e +10 s. Num par não, porque cada vídeo tem a sua duração. As teclas de avanço e recuo rápido fazem o mesmo. Mantidos premidos, continuam a avançar em passos cada vez maiores (1.6.0).
- Com a barra fechada, ← e → e as teclas multimédia atuam sem mostrar nada por cima da imagem. A exceção, desde a 1.6.0, é a tecla de pausa: abre a barra, para a imagem parada não parecer um bloqueio.

## Fotografias por ecrã

| Opção | Aparecem sozinhas |
|---|---|
| Automático | 16:9, pares que ficariam pequenos e fotografias sem par seguido |
| Sempre uma | Todas |
| Duas, com 16:9 e 4:3 uma de cada vez | Todas as horizontais (proporção acima de 1,1) |
| Duas, com 16:9 uma de cada vez | 16:9 e mais largas |
| Sempre duas | Só a última de um total ímpar, ou com dimensões ilegíveis |

Nas três últimas opções, a app procura o par mais à frente, passando por cima de vídeos e de fotografias que não servem. Nas duas opções intermédias, procura até 24 fotografias à frente; em Sempre duas não há limite. Se uma fotografia do par falhar durante a apresentação, a outra continua sozinha.

O protetor de ecrã usa a mesma escolha. Quem atualiza mantém o comportamento anterior: Automático continua Automático, Individual passa a Sempre uma e Dois lado a lado passa a Duas, com 16:9 uma de cada vez.

## Backups

Esquema 10, com `photosPerScreen`. Os esquemas 1 a 9 continuam a ser aceites. Versões anteriores da app não abrem backups do esquema 10. A 1.4.0 passou ao esquema 11.

## Verificação

Os ecrãs foram desenhados na JVM com Robolectric a 1920×1080, com a atividade real e quatro fotografias: menus, barra, pausa, avanço, Voltar e percurso do foco. As imagens estão em `docs/evidence/1.1.0/`. O Robolectric foi usado fora do projeto e não ficou como dependência.

Por validar na box: mudança de tamanho de vídeos, 4K/HDR e pares de vídeos ao abrir a barra; leitura à distância; comando real; TalkBack.

## Percorrer a coleção — 1.11.0

Medido com 3000 fotografias, com a tecla premida a repetir 20 vezes por segundo, como num comando:

| Manter → premido | 1.10.3 | 1.11.0 |
|---|---|---|
| No primeiro segundo e meio | Cerca de 19 por segundo | 4 por segundo, para acertar |
| Ao fim de 5 segundos | 92 conteúdos | 355 conteúdos |
| Atravessar 3000 | Mais de 2 minutos e meio | Cerca de 20 segundos, calculado |
| Posição à vista | Não | Número, total e pasta |
| Chegar ao fim com «Repetir coleção» desligado | Encerrava a apresentação | Espera no último |

O passo cresce com o tamanho da coleção. Um toque continua a mudar um conteúdo, e no fim da coleção repete ou termina como antes. As teclas ⏮ e ⏭ do comando funcionam da mesma forma.

Por validar na box: o ritmo é confortável com o teu comando? Alguns comandos repetem a tecla mais devagar.
