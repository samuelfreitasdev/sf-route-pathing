# Notas para o artigo no Medium

Material de trabalho, só em português: é a exceção à regra dos dois idiomas. O artigo final ainda não foi escrito.
Registre cada entrada com data, o que aconteceu, por quê, e números **medidos** (nunca estimados). Sem segredos, sem
coordenadas reais de pessoas e sem dados de terceiros.

## Ideia do artigo

Construir um motor de rotas com arquitetura hexagonal, vários solvers e um mapa aberto, começando pelo Ceará.

## Decisões e motivos

- **2026-12-21 — O GraphHopper como biblioteca dentro do app.** O `sf-maps` só gera o grafo. Facilita criar solvers
  próprios e, no futuro, ajustar velocidades.
- **2026-12-21 — Trocar o grafo em vez de alterá-lo em memória** para começar; a alternativa (ajustar em memória a
  partir do PostGIS) fica para um protótipo. O GraphHopper não lê do PostGIS por conta própria.
- **2026-12-21 — Fila atrás de um port**, com PostgreSQL como padrão e Redis Streams como segunda implementação.
- **2026-12-21 — pgRouting como um dos solvers**, em banco separado.
- **2026-12-21 — Dados simulados não aproximam o mapa da realidade:** só devolvem o que o simulador pôs neles. Servem
  para testar o algoritmo.
- **2026-12-22 — Cada projeto em sua pasta, raiz sem Gradle.**

- **2026-12-22 — Rotas guardadas com PostGIS e jOOQ sem geração de código**, com as tabelas declaradas à mão.
- **2026-12-22 — A tabela do pedido é a verdade; a fila só leva identificadores.** Uma rotina devolve à fila o que se
  perdeu, e o mesmo conjunto de testes vale para PostgreSQL e Redis.
- **2026-12-22 — Interface servida pelo próprio app**, para ter um só endereço e nenhuma configuração de CORS.
- **2026-12-22 — Alloy lê um arquivo de log**, em vez de acessar o Docker, que daria a ele controle da máquina.

- **2026-12-22 — Zonas a evitar por pedido**, com um modelo personalizado do GraphHopper (prioridade zero dentro do
  polígono). Só funciona porque o grafo não usa atalhos (CH). O passeio de exemplo em Fortaleza foi de 16,7 km e 23 min
  para 18,8 km e 26 min com uma zona.
- **2026-12-22 — Recusar em vez de ignorar:** um solver que não sabe evitar zonas devolve erro.
- **2026-12-22 — Ícones próprios em SVG**, sem biblioteca, e tema escuro como padrão.

- **2026-12-22 — Fugir do visual genérico.** Degradê, vidro fosco, brilho e números coloridos fazem a tela parecer
  gerada. O tema "Estrada" usa uma cor de destaque, superfícies sólidas, IBM Plex Sans e um itinerário vertical. Entrou
  como opção, para comparar com os anteriores.

- **2026-12-22 — Fase 3: gravações.** O próprio GraphHopper carregado em memória faz o encaixe, sem um segundo grafo.
  A fila de encaixe é a própria tabela, com `FOR UPDATE SKIP LOCKED`. O simulador é um script Python sem dependências.

## Problemas e como foram resolvidos

- **2026-12-22 — Cancelar a coroutine não para o GraphHopper.** O cálculo de rota não olha o sinal de interrupção
  (conferido no código da versão 11.1). Solução: `runInterruptible` mais uma função de peso que confere a interrupção,
  ligada por `createWeightingFactory`.
- **2026-12-22 — Teste que passava sem testar.** Interromper a thread antes de `runBlocking` faz o próprio
  `runBlocking` falhar, sem chegar ao solver. O teste passou a chamar o GraphHopper diretamente.
- **2026-12-22 — Mapas minúsculos somem.** O GraphHopper descarta redes pequenas; o mapa de teste usa
  `minNetworkSize = 0`.
- **2026-12-22 — Dois `.jar` na pasta.** O `.jar` simples era pego no lugar do executável. Foi desligado.

- **2026-12-22 — PostgreSQL já ocupava a porta 5432.** Outro projeto rodava na máquina; o banco passou a usar a 5434.
- **2026-12-22 — Imagem do PostGIS sem versão para ARM.** Roda emulada no Mac.
- **2026-12-22 — O navegador não envia a chave em `EventSource`.** A interface lê os eventos com `fetch`.
- **2026-12-22 — Mensagem de erro do banco podia citar coordenadas.** O log passou a registrar só o tipo da falha.
- **2026-12-22 — Teste de métricas dependia da ordem.** Métricas de pedidos só existem depois do primeiro pedido.
- **2026-12-22 — Edição automática estragou o Makefile.** Um trecho procurado aparecia dentro de outro
  (`up: .env` dentro de `setup: .env`). O arquivo foi reescrito e conferido com `make help`.

- **2026-12-22 — O mapa sumia ao desenhar.** Uma classe condicional no elemento do Leaflet fazia o Vue apagar as classes
  que o Leaflet tinha colocado. A classe passou para um elemento em volta. Os testes não pegariam: só a tela.
- **2026-12-22 — Tema próprio do daisyUI sem as variáveis de tamanho** espremia o botão de liga/desliga.

- **2026-12-22 — O encaixe passava no mapa inventado e falhava no real.** Com o erro de posição padrão (10 m), em quatro
  trajetos simulados um falhou e dois saíram com 2,6 e 5 vezes a distância certa. Com 30 m, um lote novo de quatro saiu
  com a distância da rota de origem. No primeiro lote, um ainda ficou 1,4 km maior (14,1 contra 12,7 km).

## Fase 4: aprender velocidades

- **Decisão:** aplicar os ajustes na função de peso, com o grafo intacto, em vez de gerar outro grafo ou alterar o que está
  em memória. Publicar leva menos de 200 ms, desfazer é imediato e dá para ter velocidades por faixa de horário.
- **Problema:** o simulador fazia a velocidade de um trecho depender da média da rota, então o mesmo trecho mudava de um
  trajeto para outro e não havia o que aprender. Passou a depender só do trecho.
- **Problema:** com 500 trajetos, o erro no pico quase não caía (50,6% para 41,5%), por haver poucas passagens nesse
  horário. Usar no pico o medido fora dele, quando não há dado próprio, levou a 29,5%.
- **Problema:** um trajeto que começa em cima do cruzamento perdia o primeiro trecho.

## Fase 5: pgRouting

- **Decisão:** encher o banco a partir do grafo do GraphHopper, não com o `osm2pgrouting`, que não traz conversões
  proibidas nem restrições de caminhão. Saiu também de graça a cópia das velocidades aprendidas.
- **Decisão:** `pgr_trsp_withPoints`, que aceita começar no meio da rua e respeita conversões proibidas.
- **Problema:** com mais testes, a suíte passou a esbarrar no limite de 20 pedidos por segundo por origem.

## Fase 6: app iOS

- **Decisão:** a lógica (arquivo, armazenamento, filtro) num pacote Swift testável no Mac, sem simulador; o projeto do
  Xcode é gerado, não versionado.
- **Decisão:** um arquivo de exemplo comum aos testes do app e do servidor garante que um lê o que o outro escreve.
- **Decisão:** localização só "durante o uso"; a gravação segue em segundo plano com o indicador do sistema visível.
- No simulador, com percurso inventado: 76 posições em 2 min 34 s (1,7 km), sendo cerca de 100 s com o app fora da tela;
  todas chegaram na importação.

## Visual do app e do site

- O app foi revisto pelas diretrizes de interface da Apple: a gravação virou uma tela própria, com tempo, distância e
  velocidade; apagar sempre pergunta; texto grande empilha os números.
- **Decisão:** o app não tem seletor de tema; segue o claro/escuro do sistema, como a Apple recomenda, usando os temas
  Claro e Neon do site.
- **Decisão:** cantos de 0,5 rem (caixas) e 0,375 rem (botões) no site e, nos mesmos valores, no app. Botões e janelas
  desenhados pelo próprio iOS continuam como o sistema os desenha.

## Medidas do veículo

- **Problema:** o caminhão da biblioteca já vinha com "3 m de largura, 4 m de altura e 18 t" gravados no grafo, e um
  pedido só consegue restringir mais, nunca liberar. Um caminhão pequeno ficaria bloqueado.
- **Solução:** tirar os limites do grafo e aplicá-los a cada pedido, com os mesmos valores como padrão.
- No Ceará: 3.065 trechos com limite de altura, 3.750 de largura e 7 de peso, em 840.802. Num caso, um caminhão de 2,4 m
  faz 1,6 km, e o caminhão padrão precisa de 74 km. GraphHopper e pgRouting deram as mesmas distâncias nos casos testados.
- O celular não mede o veículo: a pessoa declara no app, e o arquivo leva a informação.

## Carga e confiabilidade

- **Decisão:** um gerador de carga próprio, pequeno, no módulo `tests/route-performance` (sem ferramenta nova), com ritmo
  fixo de chegada: um teste que espera cada resposta desacelera junto com o servidor e esconde o problema.
- **Decisão:** roda numa cópia separada (banco vazio, mesmo grafo), para não encher o histórico nem esbarrar no limite.
- Em um computador com 8 CPUs no Docker, com o ambiente de desenvolvimento ligado ao mesmo tempo: até 200/s o p95 fica
  perto de 35 ms; a 400/s sobe para 156 ms sem recusas; a 800/s responde cerca de 445/s e recusa o resto com 429, sem
  nenhum erro 5xx. No pico (400/s por 10 s), 81 recusas em 4.000 e volta ao normal.
- 5 minutos a 20/s: 6.000 pedidos, nenhum erro, p95 de 36 para 34 ms.
- Fila: 900 tarefas em 10 s. Matando o servidor com 124 pendentes, todas terminaram 35 s depois.
- **Problema:** a primeira versão do teste de recuperação passava quase sem testar (só 1 tarefa pendente). Agora ele
  falha se não sobrar trabalho quando o servidor morre.

- **Fila em Redis:** mesmos resultados da fila no PostgreSQL (400/s sem recusas, p95 138 ms; 274 tarefas pendentes na
  queda, todas terminadas em 35 s).
- **pgRouting:** p95 de 276 ms a 20/s; sustenta 25/s e satura perto de 30/s, recusando o excesso com 429, sem erros.
  900 tarefas em 63 s; 860 pendentes na queda, todas terminadas em 66 s. Suspeita não verificada para o teto: o solver
  abre no máximo 4 conexões com o banco de rotas.
- **Conexões do pgRouting (2026-12-31):** a suspeita se confirmou. Com o número agora configurável
  (`ROUTE_ROUTING_DB_CONNECTIONS`), o teste de carga foi repetido no mesmo computador de 8 CPUs, calmo, duas vezes para
  cada valor. Rotas atendidas por segundo nos degraus de 50/s e 100/s: 29 a 31 com 4 conexões, 43 a 44 com 8 e 42 a 44
  com 16. A 20/s nada muda (p95 de 280 ms). Acima de 8 não há ganho, porque o servidor calcula no máximo uma rota por
  processador de cada vez. Uma segunda execução com 8 saiu pior (36 a 39/s) e teve recusas já a 25/s; foi tratada como
  interferência e não entrou na faixa. O padrão continua 4.
- **O mesmo com a fila em Redis:** 29 a 31 rotas por segundo com 4 conexões, 34 a 45 com 8 e 43 a 44 com 16, duas
  execuções cada (a mais baixa com 8 foi a primeira; a segunda deu 43 a 45). Matando o servidor com cerca de 860 tarefas
  pendentes, as 900 terminaram em todas as execuções, de 66 a 73 s depois de reiniciar.
- **Cuidado ao medir:** com outras compilações rodando no mesmo computador (carga acima de 20), duas execuções iguais
  deram 24/s e 15/s. Aquelas medidas foram descartadas.

## Imagens da documentação

- Capturadas sem ferramenta nova: o Chrome em modo sem janela, comandado por um roteiro em Node, e um programa pequeno em
  Swift para montar os GIFs. Só dados inventados, numa cópia separada do sistema. O roteiro não ficou no projeto.
- **Problemas vistos ao capturar:** (corrigido: o app agora ignora posições de antes do início) o app aceitava a posição antiga que o iPhone guarda ao começar a
  gravar (uma gravação de 2 minutos apareceu com 2h 41min). Também corrigidos: os exemplos tinham paradas em
  ruas que o caminhão padrão não alcança (três pontos do Centro, movidos de 44 a 310 m); e as mensagens de erro da API,
  escritas em inglês, agora são traduzidas pela interface.

## O que o repositório não tinha

- **Problema:** a regra `*.osm` do `.gitignore`, feita para não versionar mapas, escondeu também o mapa inventado dos
  testes (`grid.osm`): na máquina tudo passava, mas quem clonasse o projeto não rodaria os testes.
- **Solução:** exceção para os dados de teste, conferida numa cópia só com o que vai para o git. Depois, um CI no GitHub
  Actions passou a verificar uma cópia limpa a cada envio.
- **Problema na primeira execução do CI:** o prazo de 20 s de um teste de fila contava a subida do banco; numa máquina
  sem a imagem baixada, estourava. O banco agora é preparado antes de o relógio começar.

## Números medidos

**2026-12-22, Mac com processador Apple, Docker com 8 processadores e cerca de 8 GB.**

| O que | Medida |
|---|---|
| Mapa do Nordeste baixado | 447 MB em 5 min 32 s |
| Recorte do Ceará | 112 MB em 16 s |
| Grafo do Ceará (carro, moto, caminhão) | 88 MB em disco, gerado em menos de 25 s |
| Primeira subida completa (imagens, mapa, grafo) | 8 min 37 s |
| Partida do app | 3 a 4 s |
| Memória do app (`docker stats`) | 433 MiB na fase 1; 629 MiB com banco, fila e rastros |
| Memória de Grafana, Alloy, Loki, Tempo, banco, Prometheus | 350, 439, 184, 152, 87, 47 MiB |
| Rota de 492 km, resposta HTTP completa | 0,56 s e 0,64 s (duas medidas, sem aquecimento) |
| Mesmo trajeto curto em Fortaleza | carro 4,05 km e 284 s; moto 315 s; caminhão 6,41 km e 740 s |
| Interface web pronta para produção | 233 kB de JavaScript (76 kB comprimido) |

**2026-12-22, fase 4, 500 trajetos simulados de carro em Fortaleza (497 encaixados, 72.504 passagens, 18.742 trechos),
erro médio do tempo previsto em 100 rotas novas.**

| Passagens mínimas por trecho | Trechos ajustados | Erro fora do pico | Erro no pico |
|---|---|---|---|
| sem ajuste | 0 | 29,5% | 50,6% |
| 3 | 6.765 | 11,7% | 49,1% (sem usar o dado de fora do pico) |
| 2 | 10.010 | 9,7% | 47,3% (idem) |
| 1 | 18.742 | 6,8% | 41,5% (idem); 29,5% usando |

Tempo de resposta sem e com ajustes (mediana): 109 e 123 ms em Fortaleza; 550 e 715 ms de Fortaleza ao Cariri.

**2026-12-22, fase 5, Ceará, 20 rotas por veículo em Fortaleza e 4 viagens longas (`make compare`). pgRouting emulado
(amd64) no Apple Silicon.**

| Pedido | GraphHopper | pgRouting |
|---|---|---|
| Rota na cidade (mediana, carro, moto, caminhão) | 15 a 18 ms | 105 a 136 ms |
| Fortaleza ao Cariri | 582 ms | 1.190 ms |
| Fortaleza a Sobral, Quixadá, Aracati | 98 a 197 ms | 567 a 774 ms |

Distância, duração e ruas: iguais nos 64 pedidos. `routing-db`: 840.802 trechos, 343 MB, cerca de 446 MiB de memória.
