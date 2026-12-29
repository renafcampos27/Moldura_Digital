# Escolher o que passa e quando parar — 1.5.0

| Opção | Onde está | O que faz |
|---|---|---|
| Pastas na apresentação | Pastas | Liga e desliga cada pasta sem a retirar da coleção |
| Esconder da apresentação | Informação, durante a apresentação | Deixa de mostrar esse conteúdo; num par, pergunta qual |
| Conteúdos escondidos | Pastas | Volta a mostrar um ou todos |
| Parar sozinha | Opções da apresentação → Ordem e repetição | Termina após 1, 2, 4 ou 8 horas sem usar o comando. Por omissão, nunca |

Pastas desligadas e conteúdos escondidos valem também para o protetor de ecrã e para a prévia dos filtros. Os ficheiros nunca são apagados nem alterados. O ecrã inicial indica quantas pastas estão desligadas e quantos conteúdos estão escondidos.

## Regras

- Com uma pasta dentro de outra, decide a mais específica.
- Esconder uma Live Photo esconde a fotografia e o vídeo, exceto quando estão definidos como ficheiros independentes.
- Limite de 1000 conteúdos escondidos. O menu mostra os 50 mais recentes e tem "Mostrar todos outra vez".
- Um conteúdo escondido identifica-se pelo caminho: se o ficheiro mudar de nome ou de pasta, volta a aparecer.
- Mudar as pastas ligadas conta a partir da apresentação seguinte. Esconder tem efeito imediato.
- Parar sozinha: cada tecla recomeça a contagem, em pausa também conta e um vídeo a tocar chega ao fim. Depois, a app deixa de manter o ecrã ligado e a TV segue as suas definições de descanso. A app não desliga a TV.

## Como funciona

`Selection` é Java puro e guarda as duas listas. `MainActivity` e `MolduraDreamService` filtram a coleção com ela antes de preparar a sessão. `removeFromSession` retira conteúdos da apresentação aberta e serve também quando um disco é desligado. Backups no esquema 12; os anteriores continuam a ser lidos.

## Outras correções

- A janela de restaurar backup não mostrava a opção Música de fundo, embora a alterasse. Passa a mostrar.
- Ao abrir Informação, o foco vai para Fechar.
- Retirado código sem uso (`LocalFolders.children`, `PhotoSlides.modeName`).

## Verificação

Sete testes JVM novos (`SelectionTest`). Dez cenários simulados novos com a atividade e o leitor reais (Robolectric, fora do projeto): esconder uma fotografia, um lado do par e as duas; esconder durante a preparação; esconder tudo; pesquisa que termina entretanto; pastas ligadas e desligadas na app e no protetor; parar em pausa, a meio de um vídeo e com a app em segundo plano; restaurar backup.

### Por validar na box

1. Parar sozinha: depois de parar, a TV ou o protetor entram em descanso?
2. Esconder uma fotografia e confirmar que não volta, na app e no protetor.
3. Desligar uma pasta de rede e uma de USB.
