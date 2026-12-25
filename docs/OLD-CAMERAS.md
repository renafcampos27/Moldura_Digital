# Vídeos de câmaras digitais antigas — 1.3.0

## Imagem e som descodificados pela app

Não dependem dos codecs da box.

| Ficheiro | Imagem | Som |
|---|---|---|
| AVI | Motion JPEG | PCM de 8 e 16 bits, ADPCM IMA e Microsoft, µ-law, A-law, MP2 |
| MOV | Motion JPEG (`jpeg`, `mjpa`) | PCM de 8 e 16 bits, ADPCM IMA, Microsoft e QuickTime, µ-law, A-law |
| MPG | MPEG-1 | MP2 |

O mesmo som também é descodificado pela app quando acompanha outra imagem: MP2 em MPG e TS com MPEG-2, e µ-law, A-law, ADPCM ou PCM de 8 bits em MOV com MPEG-4 ou H.264.

Também ficam cobertos: imagens JPEG sem tabelas de Huffman, imagens repetidas em AVI, AVI sem índice por gravação interrompida (reproduz até onde existir, sem avançar nem recuar) e imagens danificadas, que são saltadas.

## Dependem da box

| Formato | Situação habitual |
|---|---|
| Imagem MPEG-4, H.264, H.263 e MPEG-2 | Presente na generalidade das boxes |
| Som AAC, MP3 e AMR | Presente na generalidade das boxes |
| Som AC-3 (Dolby), usado por câmaras de vídeo com disco, DVD ou AVCHD | Só em boxes com licença Dolby ou com televisão/amplificador que o aceite por HDMI |

Quando falta o descodificador do som, o vídeo passa sem som e o formato fica em Backups e manutenção → Diagnóstico.

## Sem suporte

- WMV e ASF; DV (câmaras de cassete), Cinepak, Indeo e Motion JPEG B.
- Partes de um AVI acima do primeiro segmento (cerca de 1 GB) em ficheiros OpenDML.

Um ficheiro com imagem não reconhecida é saltado e fica no Diagnóstico. WMV e ASF em pastas locais não entram na coleção. A solução é converter para MP4 (H.264).

## Verificação

Ficheiros gerados com FFmpeg e comparados com a descodificação do próprio FFmpeg:

| O quê | Resultado |
|---|---|
| Número de imagens e tempos (Motion JPEG e MPEG-1) | Iguais |
| Imagem MPEG-1, de 160×112 a 640×480 | PSNR mínimo de 47 dB (sem diferença visível) |
| PCM, ADPCM, µ-law e A-law | Iguais amostra a amostra |
| MP2, de 22 a 48 kHz, mono e estéreo | Diferença máxima de 1 em 32 768 |
| Som no leitor da app | Presente nos 20 ficheiros antigos testados |

Na atividade real, em Robolectric, MPG, AVI e fotografia passam seguidos, com fim e saltos corretos. `OldCameraTest` guarda 12 testes permanentes, incluindo milhares de ficheiros danificados ao acaso.

**Por validar na box:** ficheiros originais das câmaras, fluidez do Motion JPEG a 1280×720 e do MPEG-1 a 640×480, e som e imagem sincronizados em gravações longas.

## Origem do código

O MPEG-1 e o MP2 foram convertidos para Java a partir do [pl_mpeg](https://github.com/phoboslab/pl_mpeg), de Dominic Szablewski, com licença MIT, incluída na app em `assets/licenses/pl_mpeg.txt`. A escala das amostras MP2 foi corrigida segundo a norma.
