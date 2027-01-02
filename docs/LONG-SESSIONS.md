# Apresentações longas — 1.6.0

Uma moldura pode ficar ligada dias seguidos. Estas regras valem para a app e, onde indicado, para o protetor de ecrã.

## O que mudou

Medido na JVM do PC, com a atividade e o leitor reais (Robolectric, fora do projeto).

| Situação | 1.5.1 | 1.6.0 |
|---|---|---|
| Fotografia nova numa pasta, com a apresentação aberta | Nunca aparecia (6 voltas) | Entra na procura seguinte, até 30 min depois |
| Metade dos ficheiros ausente e de volta | Perdidos até sair da apresentação | Voltam na procura feita 1 min depois da falha |
| Todos os ficheiros ausentes, sem aviso do Android | 30 fotografias retiradas em 10 s; ficava no início | Espera e recomeça sozinha |
| Pausa com a tecla do comando | Imagem parada, sem nada no ecrã | Mostra a barra até continuar |
| Tecla Pausa mantida premida | Alternava a cada repetição | Conta uma vez |
| Pausa esquecida durante 10 h | Ecrã sempre ligado | O Android pode apagar o ecrã ou abrir o protetor |
| +10 s mantido premido 3 s, vídeo de 1 h | Avançava 10 s, só ao largar | Avança 220 s |
| Sair de um vídeo de 1 h aos 40 min | Recomeçava do zero | Continua aos 40 min |

## Regras

- **Procura nas pastas**: de 30 em 30 minutos, na app e no protetor. Os conteúdos novos entram no fim da volta em curso. Na ordem aleatória são baralhados na volta seguinte; nas outras ordens, desde a 1.7.0, passam para o seu lugar na volta seguinte. No protetor também, desde a 1.9.0.
- **Ficheiro inacessível**: sai da sessão e a app volta a procurar ao fim de 1 minuto. Se houver mais falhas, espera 2, 4, 8 minutos, até 30. À terceira falha do mesmo ficheiro, desiste dele até ligar ou desligar um disco ou reiniciar a apresentação.
- **Ficheiro estragado ou sem descodificador**: não volta a ser tentado nessa sessão. Um que não responda em 30 s conta como inacessível desde a 1.7.0.
- **Tudo inacessível**: a app fica no ecrã inicial, com o ecrã ligado, e procura uma vez por minuto durante meia hora. Recomeça sozinha quando os conteúdos voltarem. Usar o comando cancela a espera.
- **Continuar um vídeo**: só com «Continuar onde parou» ligado, fora da ordem aleatória e para um vídeo sozinho no ecrã. É preciso ter visto pelo menos 30 s e faltarem pelo menos 30 s. O instante é guardado ao sair da apresentação ou da app. Desde a 1.8.0 também é guardado de minuto a minuto, para o caso de a box ser desligada da corrente.
- **Avançar com o botão premido**: passos de 10 s; ao fim de 2 s, 30 s; ao fim de 5 s, 60 s. No máximo 4 por segundo e nunca mais de 1/20 da duração, com mínimo de 10 s.
- **Índice**: uma coleção igual já não é gravada outra vez (5000 ficheiros: 0 linhas em vez de cerca de 10 000), para a procura regular não gastar a memória da box.

`SessionHealth` decide o que volta a ser tentado e quando; `SeekPace` decide os passos do avanço.

## Por validar na box

1. Copiar uma fotografia para uma pasta de rede com a apresentação aberta e esperar 30 minutos.
2. Desligar a rede ou o NAS e voltar a ligar: a apresentação recomeça? Alguns fornecedores ficam sem responder em vez de dar erro; nesse caso cada ficheiro demora 30 s a ser dado como ausente.
3. Deixar em pausa e ver se a box entra no protetor ou apaga o ecrã. Depende das definições do Android.
4. Manter +10 s premido num vídeo grande: a imagem acompanha?

## Protetor sem trabalho repetido — 1.10.3

De 30 em 30 minutos, o protetor voltava a preparar a coleção inteira, mesmo sem nada de novo. Agora só vê as pastas. Medido na JVM do PC com 3000 fotografias: cerca de 800 ms de processador por procura passam a cerca de 220 ms. Numa box, o valor absoluto será maior.

Continua a preparar tudo quando há ficheiros novos, alterados, apagados ou que estavam inacessíveis, e quando um disco entra ou sai.
