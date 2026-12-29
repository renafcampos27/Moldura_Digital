# Música de fundo e pausa visível — 1.4.0

## Música de outra app

**Opções da apresentação → Música de fundo**. Desligada por omissão: quem atualiza mantém o comportamento anterior.

| | Desligada | Ligada |
|---|---|---|
| Fotografias e vídeos sem som | A música de outra app continua | Igual |
| Vídeo com som | A MolduraTV fica com o som de vez; a música não volta | Pede o som só durante o vídeo; a música pausa |
| Fotografia a seguir ao vídeo | — | Devolve o som; a app de música retoma |
| Controlos | — | Botão **Música**: pausa ou continuar, seguinte, anterior |

Vale para a apresentação e para o protetor de ecrã. No protetor não há botão, porque o primeiro toque no comando termina-o.

A playlist escolhe-se na app de música ou no telemóvel (por exemplo, Spotify Connect para a box). A MolduraTV não liga à conta de nenhum serviço.

### Como funciona

`SoundTurn` pede ao Android o foco de áudio temporário (`AUDIOFOCUS_GAIN_TRANSIENT`) quando começa um vídeo com som e devolve-o quando o elemento seguinte não se ouve. O Media3 só sabe pedir o foco permanente, por isso com a opção ligada os leitores deixam de o gerir.

- Interrupção breve (anúncio, assistente): o vídeo espera e continua sozinho.
- Outra app fica com o som de vez: a apresentação pausa com os controlos à vista; o protetor continua sem som, como antes.
- O botão Música envia as teclas multimédia do Android (`dispatchMediaKeyEvent`). Não precisa de permissões.

### Limites

- Retomar a música depende de a outra app cumprir a regra do Android para perdas temporárias de som. O Spotify não foi testado numa box.
- É preciso que a app de música continue a tocar com a MolduraTV no ecrã. Depende da box.
- Um vídeo sem pista de som também pausa a música enquanto dura, se o som dos vídeos estiver ligado.
- Carregar em Continuar no painel Música durante um vídeo com som passa o som para a música e pausa a apresentação.
- Sem acesso às notificações, a MolduraTV não sabe o nome da música nem se está a tocar.

## Pausa visível

| Antes | Agora |
|---|---|
| Em pausa, a barra fechava ao fim de 5 segundos e ficava uma imagem parada sem explicação | A barra fica aberta, com "Em pausa" e o foco em Continuar |
| Ao regressar de outra app, a apresentação voltava pausada e sem controlos | Volta pausada, com a barra aberta em Continuar |
| Uma pausa causada por outra app ou pela saída de som não se via | Abre a barra |

Voltar continua a fechar a barra. A reproduzir, a barra fecha após 5 segundos como antes.

## Backups

Esquema 11, com `backgroundMusic`. Os esquemas 1 a 10 continuam a ser aceites e ficam com a opção desligada. Versões anteriores da app não abrem backups do esquema 11.

## Verificação

Sete testes JVM novos (`BackgroundMusicTest`): pedir e devolver o som uma só vez, espera breve, perda definitiva, pedido recusado, avisos atrasados e o esquema 11.

Simulação com a atividade real, o leitor real e um AVI com som, em Robolectric fora do projeto (não ficou como dependência). Medido antes e depois:

| Cenário | Antes | Depois |
|---|---|---|
| Vídeo com som, opção desligada | Foco permanente | Igual |
| Vídeo com som, opção ligada | — | Foco temporário, mantido durante o vídeo |
| Fotografia seguinte | — | Foco devolvido, apresentação a correr |
| Interrupção breve e regresso | — | Espera e continua |
| Outra app fica com o som | — | Pausa, barra aberta, foco em Continuar; Continuar volta a pedir o som |
| Em pausa, 7 s depois | Barra fechada | Barra aberta |
| Regresso à app | Pausada, barra fechada | Pausada, barra aberta em Continuar |
| Botão Música | — | Teclas enviadas: pausa, seguinte, anterior |
| Protetor de ecrã, opção ligada | — | Foco temporário no vídeo, devolvido na fotografia |

Ecrãs em `docs/evidence/1.4.0/`.

### Por validar na box

1. Spotify a tocar na box (enviado do telemóvel), MolduraTV com fotografias: a música continua?
2. Opção ligada, chega um vídeo com som: a música pausa e volta na fotografia seguinte?
3. Botão Música: pausa, seguinte e anterior atuam no Spotify?
4. O mesmo no protetor de ecrã.
5. Pausar, esperar e regressar de outra app: a barra fica aberta em Continuar?
