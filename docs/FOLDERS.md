# Pastas — 1.9.0

## O que mudou

Medido na JVM do PC, com a atividade e o leitor reais (Robolectric, fora do projeto). A pasta de rede é simulada.

| Situação | 1.8.0 | 1.9.0 |
|---|---|---|
| Ver só um álbum | Era preciso desligar pastas ou adicioná-lo à parte | «Ver uma pasta», no ecrã inicial |
| 8 de 14 ficheiros apagados no PC durante a apresentação | 8 avisos de erro na volta seguinte | Nenhum |
| Fotografia nova no protetor de ecrã | Ficava no fim em todas as voltas | No seu lugar a partir da volta seguinte |
| Voltar, ao escolher uma pasta | Fechava tudo | Sobe um nível e fica na pasta de onde veio |
| Pasta de rede ainda adormecida | Índice apagado, «Uma pasta não respondeu.» e nenhuma nova tentativa | Índice mantido, nome da pasta à vista e novas tentativas |
| Pasta de rede que responde «a carregar» | Dada como vazia | A app espera pela resposta |

## Como funciona

- **Ver uma pasta**: lista as pastas com conteúdos, as subpastas e quantos conteúdos têm. Vale só para essa apresentação: não altera as opções, o protetor nem o ponto guardado em «Continuar onde parou». Uma pasta que só contém outra não aparece, porque mostrariam o mesmo. Fornecedores que não revelam as pastas não entram na lista.
- **Ficheiros apagados**: saem da sessão quando a app volta a ver as pastas, de 30 em 30 minutos. O que está no ecrã sai da lista quando passar ao seguinte. Só acontece se todas as pastas responderem. Uma pasta que responda vazia não conta como apagada, porque alguns fornecedores de rede respondem assim quando estão adormecidos.
- **Pasta sem resposta**: a app volta a tentar ao fim de 1, 2, 4, 8 e 16 minutos, no ecrã inicial, na apresentação e no protetor. Com um menu aberto, espera. Nos discos não é preciso: o Android avisa quando voltam.
- **Pasta «a carregar»**: a espera é de 15 segundos no máximo, para toda a procura.

## Por validar na box

1. Com a pasta de rede desligada ao abrir a app: aparece o nome da pasta e a coleção volta sozinha depois de a ligar?
2. «Ver uma pasta» mostra os álbuns da pasta de rede?
3. Ao escolher uma pasta, Voltar sobe um nível?
4. Apagar fotografias no PC durante a apresentação: meia hora depois, deixam de aparecer sem avisos?
