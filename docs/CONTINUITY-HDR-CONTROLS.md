# Continuidade, controlos centrais e vídeo HDR — 0.12.3

Versão 0.12.3, versionCode 16. Backups continuam no esquema 8, sem novas opções de persistência.

## Repetição e transições

Na apresentação principal, a prévia da esquerda durante o turno audível da direita usa REPEAT_MODE_ONE e não pausa ao fim do elemento. O evento de repetição não reconstrói o acompanhante nem reinicia a fase. A direita continua a recomeçar do início uma vez com som depois de a esquerda completar o seu turno. O par termina depois do turno completo da direita. O protetor já usava repetição nativa dos leitores.

Quando toda a coleção preparada é individual, a atividade permite avanço nativo do leitor sem pausa no fim de cada elemento; se a repetição estiver ligada, usa REPEAT_MODE_ALL. Um ciclo com apenas um elemento não reconstrói a apresentação em cada volta. Se chegarem conteúdos recuperados, a repetição da coleção é suspensa na fronteira para os inserir sem perder a sequência. As coleções com pares mantêm controlo da fronteira para respeitar as duas fases completas com som.

As vistas conservam conteúdo durante a reposição do leitor. A navegação manual continua a usar a cobertura SDR reduzida, quando possível. Não se captura vídeo HDR/Dolby Vision para uma imagem SDR de transição, para evitar apresentar cores incorretas. Não se acrescentaram terceiros leitores, pré-carregamento de vídeos completos nem cache de vídeo em disco.

Estas mudanças retiram pausas e reinícios impostos pela aplicação em caminhos concretos. Não garantem loops sem intervalo em qualquer ficheiro: keyframes, timestamps, áudio, codec, armazenamento e reconfiguração entre formatos ainda podem introduzir atraso. Passar entre pares pode continuar a exigir preparar o segundo leitor. O protetor continua a reconstruir leitores entre elementos; não recebe a política de playlist nativa da atividade nesta versão.

## Controlos

**Substituído na 1.1.0 pela barra descrita em [INTERFACE.md](INTERFACE.md).** Na 0.12.3, o painel ficava centrado no ecrã, limitado a 680 dp de largura e ajustado a ecrãs menores. O botão Informação acompanha a zona central. Controlos, legenda e Informação ficam ocultos ao iniciar e ao mudar de elemento, incluindo por avanço/retrocesso. Clique explícito com rato/toque ou OK/cima/baixo no comando mostra o painel. Depois de quatro segundos sem utilização volta a ocultar-se. As teclas multimédia funcionam ocultas.

## 4K, HDR e Dolby Vision

Em Opções da apresentação → Vídeos → 4K, HDR e Dolby Vision, consultar a resolução de saída atual, os tipos HDR anunciados pelo ecrã e a presença anunciada de descodificadores HEVC/Dolby Vision. A opção mantém-se acessível num ecrã SDR; é informativa, não um interruptor que cria compatibilidade de hardware.

A atividade passa a pedir uma janela com capacidade HDR, como já fazia o protetor. Mantém SurfaceView para saída de vídeo e não força redução de resolução, eliminação de HDR ou transcodificação. INFO identifica Dolby Vision quando o formato/codec o anuncia e distingue-o de prova de saída HDR.

Os lados do par não têm de partilhar resolução, codec ou gama dinâmica. A aplicação permite HDR + SDR, 4K + 1080p e Dolby Vision + outro formato. O funcionamento depende de perfis suportados, número de descodificadores simultâneos, capacidade total, composição gráfica do Android, ligação HDMI e ecrã. Não é possível garantir todos esses pares em todas as boxes.

Num ecrã SDR não existe apresentação HDR real. A reprodução de um original HDR/Dolby Vision pode funcionar por conversão do sistema ou camada compatível quando suportada; certos perfis podem falhar ou ter cores incorretas. Não se implementou tone mapping próprio. Um ecrã de menor resolução também não mostra 4K nativo, embora possa reproduzir a origem reduzida pelo sistema.

Fontes primárias:

- https://developer.android.com/media/media3/exoplayer/supported-formats
- https://developer.android.com/media/media3/ui/surface
- https://source.android.com/docs/core/display/hdr
- https://professionalsupport.dolby.com/s/article/supplemental-codecs-exoplayer-media3

## Validação e limites

Dois novos testes JVM cobrem a política de fronteiras entre individuais/pares. Dois novos testes Android cobrem controlos centrais/ocultação na navegação e acesso à informação de compatibilidade/SurfaceView. O teste existente de duas fases verifica agora repetição nativa e ausência de pausa no leitor da esquerda durante o turno direito. Testes Android compilados, não executados.

A confirmação de fluidez e HDR misto exige equipamento e originais reais; testes JVM/compilação/R8 não medem intervalo entre frames, cores ou sincronismo audiovisual. Nenhum APK gerado. Resultados automáticos atuais em BUILD-RESULTS.txt.
