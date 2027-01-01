[English](architecture.md)

# sf-route-pathing: desenho do sistema

Situação: as fases 1 e 2 e os passos 3.1 a 3.3 da fase 3 estão implementados e rodam com o mapa do Ceará; o resto é proposta.

## 1. O que o sistema faz

![Tela de planejamento com a rota, a distância e o tempo](images/pt/planner.jpg)

Você informa dois ou mais pontos na Terra (cada um com latitude e longitude, os dois números que localizam um lugar) e
um tipo de veículo. O sistema devolve o caminho pelas ruas, passando pelos pontos **na ordem informada**, com a
distância e o tempo de cada trecho e do total, e mostra esse caminho em um mapa.

- Veículos: carro, moto e caminhão.
- Região inicial: o estado do Ceará.
- No futuro: melhorar as velocidades e restrições das vias com gravações reais de GPS.

Fica fora, por enquanto: escolher a melhor ordem das paradas, matriz de distâncias (todas as distâncias entre uma lista
de pontos) e trânsito em tempo real.

## 2. Palavras usadas neste documento

| Palavra | Significado |
|---|---|
| OpenStreetMap (OSM) | Mapa do mundo aberto e mantido por voluntários |
| Grafo | O mapa em forma de rede: cruzamentos ligados por trechos de rua |
| GraphHopper | Biblioteca de código que calcula caminhos sobre um grafo feito a partir do OSM |
| Solver | Uma forma de calcular a rota. O sistema aceita várias |
| API | Endereços que outros programas chamam para usar o sistema |
| Docker Compose | Ferramenta que sobe todos os programas do sistema com um comando |

## 3. Visão geral

```text
 OSM (Nordeste) ──► sf-maps ──► grafo do Ceará (guardado em disco)
                                        │
 navegador / outros programas ──► sf-route-pathing ──► PostgreSQL + PostGIS
                                        │
                                   métricas e logs ──► Grafana
```

| Serviço no Docker Compose | Papel |
|---|---|
| `sf-maps` | Gera o grafo, se ele ainda não existe, e termina. Não responde rotas |
| `sf-route-pathing` | API e interface web. Carrega o grafo e calcula as rotas |
| `db` | PostgreSQL, o banco de dados, com PostGIS, a extensão que entende coordenadas |
| `routing-db` | PostgreSQL separado, com PostGIS e pgRouting, só para o solver pgRouting (perfil separado, fase 5) |
| `redis` | Banco em memória, usado só quando a fila escolhida é Redis Streams (perfil separado) |
| Observabilidade | Grafana (telas), Loki (logs, os registros do que aconteceu), Prometheus (métricas, números medidos ao longo do tempo), Tempo (rastros, o caminho de cada chamada por dentro do sistema) e Alloy (coleta e entrega tudo isso) |

A observabilidade fica em um perfil separado do Compose, para poder subir o sistema sem ela.

## 4. Organização do código

A arquitetura é hexagonal: as regras do negócio ficam no centro e não conhecem banco, web nem GraphHopper. Elas
declaram o que precisam em interfaces (chamadas de *ports*), e os módulos de fora as implementam.

| Módulo | Papel | Pode depender de |
|---|---|---|
| `route-core` | Regras do negócio, modelos, ports e a interface `Solver` | Kotlin e coroutines |
| `route-repository` | Gravação e leitura no banco | `route-core` |
| `route-queue:postgres-queue` | Entrega os pedidos assíncronos aos trabalhadores. Pode ser trocado (seção 7) | `route-core` |
| `route-queue:redis-queue` | A mesma entrega, usando Redis Streams | `route-core` |
| `route-graph` | Configuração do grafo: veículos e informações guardadas por trecho | GraphHopper |
| `route-solvers:graphhopper-solver` | Calcula a rota pelas ruas | `route-core`, `route-graph` |
| `route-solvers:haversine-solver` | Distância em linha reta sobre a Terra e velocidade média. Serve de comparação | `route-core` |
| `route-solvers:pgrouting-solver` | Calcula a rota dentro do banco de rotas e preenche as tabelas dele | `route-core`, `route-graph` |
| `route-maps` | Programa que gera o grafo (serviço `sf-maps`) | `route-graph`, `pgrouting-solver` |
| `route-app` | API, trabalhadores, configuração | todos, menos `route-maps` |
| `web/` | Interface em Vue 3 com Leaflet (biblioteca de mapas para o navegador), entregue pelo próprio `route-app` | a API |

Base técnica: Kotlin 2.5.0, JDK 25, Spring Boot 4.2.1, coroutines 1.11.0, GraphHopper 11.1, Gradle com catálogo de
versões, jOOQ e R2DBC para o banco, Flyway para mudanças nas tabelas. Coroutines são o recurso do Kotlin para esperar
respostas sem prender uma linha de execução.

### Pastas do monorepo

*Monorepo* é um único repositório com todos os projetos: servidor, interface, app de celular e infraestrutura. Os módulos
da tabela acima ficam assim:

```text
sf-route-pathing/
├── backend/                  # servidor Kotlin, com o build Gradle
│   ├── services/             # programas que rodam
│   │   ├── route-app/
│   │   └── route-maps/
│   ├── libs/                 # código usado pelos serviços
│   │   ├── route-core/
│   │   ├── route-repository/
│   │   ├── route-graph/
│   │   ├── route-queue/      # postgres-queue, redis-queue
│   │   └── route-solvers/    # graphhopper, haversine, pgrouting
│   └── buildSrc/  gradle/  settings.gradle.kts
├── web/                      # interface Vue
├── ios/                      # app de gravação (futuro)
├── simulator/                # gerador de trajetos simulados
├── infra/
│   ├── maps/                 # scripts que geram o mapa
│   └── observability/        # alloy, loki, prometheus, tempo, grafana
├── docs/
└── compose.yaml              # sobe tudo (passo 1.8)
```

Cada projeto tem a sua pasta e o seu build; a raiz não tem nada de Gradle.

Mapas, grafos e gravações de GPS **não entram no git**: ficam em volumes do Docker ou em uma pasta `data/` ignorada. Os
testes usam dados pequenos e inventados.

### Código assíncrono

Todo o código do servidor usa coroutines: funções `suspend` (que podem pausar e continuar depois) e `Flow` (sequência de
valores que chegam aos poucos). Banco e rede usam bibliotecas que não bloqueiam. Há duas exceções, que ficam isoladas:

- O GraphHopper calcula de forma direta, ocupando a linha de execução até terminar. Ele roda em um grupo próprio e
  limitado, e pode ser cancelado (abaixo).
- O Flyway muda as tabelas de forma bloqueante, uma vez, ao iniciar.

#### Cancelar um cálculo em andamento

O Java não permite matar uma linha de execução à força. O que se faz é pedir que ela pare (*interromper*), e o código
precisa olhar esse pedido. Pelo código do GraphHopper 11.1, o cálculo de rota não olha, então cancelar a coroutine não
basta. A solução tem duas partes:

1. O cálculo roda dentro de `runInterruptible`, que transforma o cancelamento da coroutine em interrupção.
2. O GraphHopper chama uma função de peso (quanto custa cada trecho) o tempo todo e permite substituí-la
   (`createWeightingFactory`). A nossa confere se houve interrupção e, se houve, encerra o cálculo.

A linha de execução fica livre para o próximo pedido. Como garantia, cada cálculo também tem um prazo máximo (opção
`timeout_ms` do GraphHopper). Isso ainda precisa ser provado com um teste na fase 1, e não vale para o modo com atalhos
CH, que não usa essa função durante o cálculo.

## 5. Geração e cache do grafo

Gerar o grafo é demorado, por isso só acontece quando algo que o afeta muda. Um script executado pelo `sf-maps` faz:

1. Baixa o mapa do Nordeste do Geofabrik (site que publica recortes do OSM, cerca de 450 MB). Se o arquivo já está no
   disco, não baixa de novo.
2. Recorta o Ceará com a ferramenta `osmium`, usando o limite do estado que vem no próprio arquivo.
3. Calcula uma **chave**: um resumo do arquivo do mapa, da versão do GraphHopper, da configuração de `route-graph` e da
   versão dos ajustes de velocidade.
4. Se já existe um grafo com essa chave, termina na hora.
5. Se não existe, gera o grafo em uma pasta temporária e, só ao final com sucesso, renomeia para a pasta da chave. Uma
   geração interrompida nunca é confundida com um grafo pronto.

Tudo fica em um volume do Docker (um disco que sobrevive quando os programas são desligados). O `sf-route-pathing` só
inicia depois que o `sf-maps` termina com sucesso. Para buscar um mapa mais novo, roda-se o script pedindo atualização.

Limitação: com o recorte apenas do Ceará, um caminho que sairia do estado e voltaria não é encontrado.

## 6. Cálculo de rotas

### A interface `Solver`

Cada solver tem um nome, diz quais veículos atende e recebe o pedido (pontos e veículo). Devolve distância em metros,
duração em segundos, o desenho do caminho e os valores de cada trecho. Os solvers são descobertos automaticamente
(`ServiceLoader`, recurso do Java), como no sf-location-geocoder. Um pedido pode citar mais de um solver para comparar
os resultados.

### Veículos

Cada veículo é um *perfil* do GraphHopper: um conjunto de regras sobre por onde ele passa e a que velocidade. Carro,
moto e caminhão entram desde o início.

**Medidas.** O pedido de rota pode informar altura, largura e peso (`size`: `heightMeters`, `widthMeters`,
`weightTons`), e as ruas com limite menor ficam de fora. Os limites são aplicados a cada pedido, não fixados no grafo, e
por isso servem de um furgão a uma carreta. Caminhão sem medidas é tratado como grande: 4 m de altura, 3 m de largura e
18 t. Carro sem medidas não tem limite, e moto não usa medidas. O arquivo de um trajeto pode declarar o veículo
(`vehicle`: `type` e as medidas), e isso vale mais que o veículo escolhido na importação. Ao ajustar um trajeto às ruas,
nenhum limite é aplicado: o veículo de fato passou por ali.

Tudo depende de o limite estar anotado no OpenStreetMap. No Ceará isso é raro: de 840.802 trechos de rua, 3.065 têm
limite de altura, 3.750 de largura e 7 de peso. Uma rota sem aviso não garante que o veículo passa. Comprimento, peso por
eixo e carga perigosa não são considerados.

### Solver pgRouting

O pgRouting é uma extensão do PostgreSQL que calcula caminhos sobre tabelas. Ele é um dos solvers, com um **banco
separado** (`routing-db`), em outro servidor PostgreSQL, para que o cálculo de rotas não dispute recursos com os dados do
sistema. É opcional: `make up-pgrouting` liga os dois.

```text
 sf-maps ──► grafo do GraphHopper ──► tabelas no routing-db
 sf-route-pathing ──► pgrouting-solver ──► consulta SQL no routing-db ──► rota
```

- **Importação:** o `sf-maps` escreve no `routing-db` as ruas do grafo que acabou de gerar: cada trecho com o tempo e o
  *custo* (o número que a busca tenta minimizar) em cada sentido, por veículo, e as conversões proibidas. O mesmo grafo
  não é escrito duas vezes.
- **Por que não o `osm2pgrouting`:** essa ferramenta, prevista antes, não importa conversões proibidas nem guarda, nas
  tabelas padrão, o que diz quem pode passar (inclusive altura e peso de caminhões). Partindo do grafo, os dois solvers
  enxergam o mesmo mapa. Em troca, comparar os dois não serve para achar erros de leitura do mapa.
- **Consulta:** o ponto é levado à rua mais próxima, mesmo no meio do quarteirão, e a função `pgr_trsp_withPoints` acha o
  caminho respeitando as conversões proibidas. A busca olha primeiro a área ao redor dos pontos e, se não achar, o mapa
  todo.
- **Zonas a evitar:** as ruas que tocam a zona ficam fora da consulta.
- **Velocidades aprendidas:** continuam guardadas no banco `db`; o solver as copia para o `routing-db`, e valem já na
  consulta seguinte. O `routing-db` pode ser apagado e preenchido outra vez sem perder nada.
- **Conexões:** o solver mantém no máximo 4 conexões abertas com o `routing-db`, então no máximo 4 buscas rodam nele ao
  mesmo tempo. `ROUTE_ROUTING_DB_CONNECTIONS` muda esse número; acima do tanto de rotas que o servidor calcula de uma vez
  (uma por processador), ele não faz efeito.
- **Limites:** não há o custo extra de fazer o retorno; um prazo de 30 segundos vale dentro do próprio banco; a imagem do
  pgRouting não existe para Apple Silicon e roda emulada.

### Zonas a evitar

![Rota contornando uma zona a evitar](images/pt/zones.gif)

Quem pede a rota pode mandar regiões que ela não deve atravessar (*geofences*, ou cercas virtuais), no campo `avoid`:
uma lista de polígonos, cada um dado pelos seus cantos. São até 10 zonas, de 3 a 50 cantos cada.

```json
"avoid": [[{"latitude": -3.757, "longitude": -38.522}, {"latitude": -3.757, "longitude": -38.498},
           {"latitude": -3.773, "longitude": -38.498}]]
```

- No GraphHopper, toda rua que toca a zona recebe prioridade zero **só naquele pedido**, sem gerar o grafo de novo.
- A linha reta não sabe desviar. Em vez de ignorar a zona em silêncio, o pedido é recusado (`422`).
- Polígono com lados que se cruzam, ou parada dentro de uma zona, também resulta em `422`.
- As zonas são gravadas junto com a rota e o pedido, para o histórico mostrar em que condições ela foi calculada.

## 7. API: chamadas síncronas e assíncronas

**Síncrona:** quem chama espera a resposta na mesma chamada. **Assíncrona:** quem chama recebe um número de protocolo e
busca o resultado depois.

### Versão

A versão aparece no endereço: `/api/v1/...`. Acrescentar um campo opcional não muda a versão. Remover, renomear ou mudar
o significado de algo cria `/api/v2`, e a anterior continua funcionando por um prazo anunciado.

### Padrões de HTTP e JSON

HTTP é o protocolo das chamadas na web, e JSON é o formato de texto dos dados.

- **Métodos:** `GET` consulta, `POST` cria ou calcula, `DELETE` cancela ou apaga.
- **Respostas:** `200` certo, `201` criado, `202` aceito para depois, `400` pedido mal formado, `401` sem identificação,
  `404` não existe, `413` pedido grande demais, `422` dados sem sentido (como um ponto fora do mapa), `429` muitos pedidos
  e `503` sistema indisponível.
- **Erros:** sempre no formato *Problem Details* (padrão RFC 9457), com o tipo do erro, um título e uma explicação.
- **Nomes:** em inglês, no estilo `camelCase`, com a unidade no nome (`distanceMeters`, `durationSeconds`).
- **Datas:** padrão ISO 8601, no horário universal (UTC), como `2026-12-22T14:30:00Z`.
- **Desenho do caminho:** GeoJSON, o formato comum para mapas. Nele a ordem é longitude e depois latitude.
- **Contrato:** a API é descrita em OpenAPI, um arquivo que lista chamadas e campos, e um teste avisa se ela mudar sem
  querer.

### Chave de acesso

Desde a fase 1, toda chamada em `/api/v1` exige uma chave, enviada no cabeçalho `X-API-Key`. Sem ela, a resposta é
`401`. Cada origem tem a sua chave, que pode ser revogada, e os limites de uso são contados por chave.

- Hoje as chaves vêm da configuração e o app guarda na memória só o *hash* (um resumo que não permite recuperar a
  chave). Guardá-las no banco, para criar e revogar sem reiniciar, ficou em [ideias](ideas.pt-BR.md).
- Chaves nunca vão para o git nem para os logs.
- Se o sistema for exposto na internet, é obrigatório usar HTTPS (a conexão cifrada), senão a chave viaja legível.
- Os endereços de métricas ficam em uma porta interna, fora da internet.

### Chamadas

| Chamada | O que faz |
|---|---|
| `POST /api/v1/routes` | Calcula, grava e devolve a rota na hora |
| `GET /api/v1/routes` | Histórico das suas rotas, da mais nova para a mais antiga |
| `GET /api/v1/routes/{id}` | Uma rota gravada |
| `POST /api/v1/route-jobs` | Aceita o pedido e devolve `202 Accepted` com o identificador |
| `GET /api/v1/route-jobs/{id}` | Situação e, quando pronto, resultado |
| `GET /api/v1/route-jobs/{id}/events` | Avisa mudanças de situação assim que acontecem (SSE, envio contínuo do servidor) |
| `DELETE /api/v1/route-jobs/{id}` | Cancela um pedido ainda não concluído |
| `GET /api/v1/solvers` | Lista solvers e veículos |

Situações de um pedido: `QUEUED` (na fila), `RUNNING` (calculando), `DONE` (pronto), `FAILED` (falhou) e `CANCELLED`
(cancelado).

### Contrapressão (*backpressure*)

É o sistema recusar ou segurar trabalho quando está cheio, em vez de aceitar tudo e travar.

- **Síncrona:** há um número máximo de cálculos ao mesmo tempo. Passou disso, o pedido espera por um tempo curto e, se
  não houver vaga, recebe `429 Too Many Requests` com o cabeçalho `Retry-After` (em quantos segundos tentar de novo).
- **Assíncrona:** cada trabalhador (parte do programa que executa pedidos) só pega
  um novo quando está livre. A fila tem tamanho máximo; cheia, novos pedidos recebem `429`.
- **Separação:** síncronos e assíncronos têm limites próprios, para um não tomar todas as vagas do outro.
- **Abandono:** o trabalhador renova um prazo enquanto calcula. Se o programa cair, o prazo vence e o pedido volta à
  fila, até um número máximo de tentativas.

A contrapressão vale para a API inteira:

| Situação | Resposta |
|---|---|
| Um cliente chama demais | `429` com `Retry-After` |
| Sistema cheio (cálculos, fila ou recebimento de posições) | `429` com `Retry-After` |
| Corpo grande demais ou pontos demais em um pedido | `413` |
| Algo essencial fora do ar, como o banco | `503` com `Retry-After` |
| Quem acompanha por SSE lê devagar | Recebe a situação mais recente e pula as intermediárias |

Nada é acumulado em memória sem limite.

### A fila como componente que pode ser trocado

Sim. A fila fica atrás de um port em `route-core`, e cada tecnologia é um módulo próprio, escolhido por configuração
(`route.queue.type=postgres`).

```kotlin
interface RouteJobQueue {
    suspend fun publish(jobId: RouteJobId)
    fun consume(): Flow<Delivery>   // Delivery: o identificador, mais confirmar() ou devolver()
}
```

Para a troca funcionar, a fila faz pouco: **só entrega identificadores**. O resto não muda de uma tecnologia para outra:

- O pedido e sua situação ficam na tabela `route_job`, que é sempre a fonte da verdade.
- O tamanho máximo da fila (contagem de pedidos `QUEUED`), o prazo do trabalhador e o número de tentativas são regras de
  `route-core`.
- Uma fila pode entregar o mesmo identificador mais de uma vez. Antes de calcular, o trabalhador muda o pedido de
  `QUEUED` para `RUNNING` em uma única operação no banco; só quem consegue a mudança calcula.
- Se o pedido foi gravado mas o aviso à fila se perdeu, uma rotina periódica publica de novo os `QUEUED` antigos.

Um mesmo conjunto de testes vale para todas as implementações. Há também uma fila em memória, usada nos testes.

| Alternativa | A favor | Contra |
|---|---|---|
| PostgreSQL | Nenhum serviço a mais; simples de inspecionar | Os trabalhadores consultam o banco de tempos em tempos; fila e dados disputam o mesmo banco |
| RabbitMQ | Feito para filas de tarefas: confirmação, limite por trabalhador e prioridade | Um serviço a mais para operar |
| NATS JetStream | Leve, guarda as mensagens em disco e o trabalhador pede quando está livre | Menos comum no ecossistema Spring |
| Valkey ou Redis Streams | Rápido; serve também como cache | O que sobrevive a uma queda depende da configuração de gravação em disco |
| Kafka | Volume muito alto e releitura do histórico, útil para receber posições de GPS | Pesado e pouco prático para tarefas confirmadas uma a uma |
| Hazelcast com Camel | Já usado no sf-location-geocoder | Fila em memória: não perder pedidos exige configuração extra |

Decisão: **PostgreSQL é o padrão** e **Redis Streams é a segunda implementação**, também para aprender a tecnologia. A
troca é feita com `route.queue.type=redis` e o perfil do Compose que sobe o Redis. Todos os limites são configuráveis e
viram métricas no Grafana.

Na implementação com Redis Streams (um *stream* é uma lista de mensagens em que só se acrescenta no fim):

- Publicar acrescenta o identificador ao stream (`XADD`).
- Os trabalhadores formam um *grupo de consumidores*, que divide as mensagens entre eles. Cada um pede uma nova
  (`XREADGROUP`) só quando está livre.
- Confirmar marca a mensagem como tratada (`XACK`) e a apaga (`XDEL`).
- Devolver publica o identificador de novo e confirma a mensagem antiga.
- Mensagem entregue a um trabalhador que caiu é assumida por outro (`XAUTOCLAIM`).
- O Redis grava em disco (`appendonly yes`). Se algo se perder mesmo assim, a rotina que publica de novo os `QUEUED`
  antigos recupera o pedido, porque ele continua no PostgreSQL.

Trocar a fila com pedidos esperando não os perde: a mesma rotina os publica na fila nova.

## 8. Dados guardados

| Tabela | Conteúdo |
|---|---|
| `route_job` | Pedido, situação, tentativas e prazo do trabalhador |
| `route_plan` | Rota planejada: pontos, veículo, solver, distância, duração, desenho e chave do grafo usado |
| `route_queue` | Identificadores esperando, quando a fila é a do PostgreSQL |
| `track` | Uma gravação de GPS |
| `track_point` | Cada posição da gravação: coordenada, horário e, se houver, velocidade e precisão |
| `speed_observation` | Velocidade observada em um trecho de via, com sentido e horário |

Apagar uma gravação apaga também as posições e as velocidades observadas dela; ajustes já publicados continuam, pois só
guardam números por trecho. Cada origem só enxerga as próprias rotas e pedidos. As rotas guardam
coordenadas e hoje ficam sem prazo de validade; decidir esse prazo está em [ideias](ideas.pt-BR.md).

## 9. Melhoria das velocidades

1. **Receber gravações** por uma API, venham de onde vierem.
2. **Encaixar nas vias** (*map matching*): descobrir por qual rua cada sequência de posições passou. A biblioteca
   `graphhopper-map-matching` faz isso.
3. **Observar:** calcular a velocidade em cada trecho. O trecho é identificado pelos dados do OSM (via, segmento e
   sentido), porque o número interno do GraphHopper pode mudar a cada geração.
4. **Agregar:** juntar as observações por trecho, veículo e faixa de horário, ignorando valores absurdos e trechos com
   poucas amostras.
5. **Publicar:** criar uma nova versão dos ajustes. O app a aplica no grafo já carregado, sem gerar o mapa de novo e sem
   reiniciar (seção 11). Apagar a versão em uso traz a anterior de volta.
6. **Medir:** comparar o tempo previsto com o tempo real de viagens que **não** foram usadas no ajuste.

Fontes das gravações, em ordem:

1. **Simulador:** usa velocidades "verdadeiras" escondidas, e verificamos se a calibração as recupera. Testa o
   algoritmo, mas não deixa o mapa mais parecido com a realidade.
2. **Minhas próprias gravações**, feitas no celular. No começo, qualquer app que exporte GPX (formato comum de
   trajetos GPS) serve; um app iOS próprio pode vir depois.
3. **Dados da empresa de rastreamento**, talvez no futuro, se eu pedir e receber permissão.

Posições de pessoas e veículos são dados pessoais (no Brasil, sob a LGPD, a Lei Geral de Proteção de Dados). Mesmo as
próprias gravações revelam casa e rotina, por isso ficam fora do repositório de código. Antes de usar dados de uma
empresa: autorização por escrito, remoção do que identifica motorista, veículo e cliente e corte do início e do fim de
cada trajeto.

### Recebimento de coordenadas

Apps e serviços enviam gravações por endereços próprios. No começo eles fazem parte do `sf-route-pathing`; como as regras
ficam em `route-core`, podem virar um serviço separado se o volume exigir.

| Chamada | O que faz |
|---|---|
| `POST /api/v1/tracks` | Abre uma gravação e devolve o identificador |
| `POST /api/v1/tracks/{id}/points` | Envia um lote de posições |
| `POST /api/v1/tracks/{id}/complete` | Encerra a gravação |
| `POST /api/v1/tracks/imports` | Importa um arquivo GPX (única entrada que não é JSON) |
| `DELETE /api/v1/tracks/{id}` | Apaga uma gravação e suas posições |

- Cada posição tem um número de ordem. Reenviar um lote não duplica nada, o que importa quando o celular perde o sinal.
- Como o resto da API, exige a chave de acesso (seção 7).
- Posições impossíveis (fora dos limites, saltos absurdos) são recusadas e contadas.

### Importação de arquivos

É o caminho do app iOS: ele guarda tudo no celular e exporta um arquivo, que é importado em
`POST /api/v1/tracks/imports` (por outro programa ou pela interface web).

- Formatos: GPX e um JSON próprio, com número de versão, que leva também velocidade e precisão de cada posição.
- A resposta é `202 Accepted`: o arquivo é processado depois, e a situação pode ser consultada.
- O relatório diz quantas posições foram aceitas e recusadas, e por quê.
- Importar o mesmo arquivo duas vezes não duplica nada, pois o sistema guarda um resumo de cada arquivo.
- Há um tamanho máximo de arquivo; acima dele, `413`.

### Como a gravação é tratada

![Gravação importada e encaixada nas ruas](images/pt/tracks.jpg)

- Uma posição recusada continua guardada, com o motivo: fora do mapa-múndi, precisão pior que 100 metros, velocidade ou
  salto impossível (mais de 70 metros por segundo).
- Depois de encerrada, a gravação espera na tabela `track` até ser encaixada nas vias, uma de cada vez. Situações:
  `OPEN` (recebendo), `COMPLETED` (esperando), `MATCHING` (encaixando), `MATCHED` (pronta) e `FAILED` (falhou).
- O encaixe admite erro de 30 metros em cada posição. Com os 10 metros que a biblioteca usa por padrão, ruas reais
  geravam voltas que não existiram.
- O resultado traz o caminho, os números das vias no OpenStreetMap, a distância e a parte das posições que ficou a até
  30 metros do caminho.
- Limites: 1000 posições por lote, 100 mil por gravação, arquivo de 5 MB.

### App iOS

<img src="images/pt/app.gif" width="300" alt="Animação do app de gravação">

| Trajetos | Gravando | Trajeto gravado | Veículo |
|---|---|---|---|
| <img src="images/pt/app-trips.jpg" width="200" alt="Trajetos"> | <img src="images/pt/app-recording.jpg" width="200" alt="Gravando"> | <img src="images/pt/app-trip.jpg" width="200" alt="Trajeto gravado"> | <img src="images/pt/app-vehicle.jpg" width="200" alt="Veículo"> |

Fica em `ios/` ([como usar](../ios/README.pt-BR.md)). Grava o trajeto, guarda tudo no celular e exporta o arquivo JSON do
projeto. Só grava quando a pessoa manda, continua com a tela bloqueada, pede a localização apenas "durante o uso" e não
precisa de internet para gravar. Os trajetos ficam fora do backup do iCloud. O app não envia nada sozinho ao servidor.

## 10. Fases

Os passos de cada fase estão no [plano de trabalho](plan.pt-BR.md).

| Fase | Entrega |
|---|---|
| 1 | Compose, geração do grafo com cache, rota síncrona com os dois solvers, chave de acesso e métricas básicas |
| 2 | Banco, pedidos assíncronos com contrapressão (fila em PostgreSQL e depois em Redis Streams), interface web, observabilidade completa |
| 3 | Recebimento de gravações, simulador e encaixe nas vias |
| 4 | Calibração, novas versões do grafo e restrições de vias |
| 5 | Solver pgRouting com banco separado e comparação com o GraphHopper |
| 6 | App iOS que grava e exporta arquivos |

## 11. Velocidades aprendidas sem gerar o grafo de novo

Decidimos aplicar os ajustes no momento do cálculo. O grafo não é alterado: para cada trecho com ajuste, o custo e o tempo
são corrigidos enquanto a rota é calculada. A outra opção era gerar um grafo novo a cada publicação.

**Como funciona**

- O trecho é o pedaço de rua entre dois cruzamentos, num sentido. Ele é identificado pelo número da via no
  OpenStreetMap e pelas coordenadas das duas pontas.
- A velocidade de cada passagem vem do horário estimado em que o trajeto cruzou as duas pontas. Passagens parciais, com
  mais de 60 segundos sem leitura ou com velocidade absurda, são ignoradas.
- O dia tem três faixas, no horário do Ceará: pico da manhã (7h às 9h), pico da noite (17h às 19h) e o resto. O pedido
  de rota pode informar `departureTime` (o horário de saída); sem ele, vale o momento do cálculo.
- Vale a **mediana** (o valor do meio) das passagens de cada trecho, veículo e faixa. Trechos com menos passagens que o
  mínimo (2, por padrão) ficam como o mapa diz. Trecho sem dado de pico usa o do resto do dia.
- O ajuste fica limitado entre 0,2 e 1,5 vez a velocidade do mapa.
- Cada instância do app confere a cada 10 segundos se há versão nova. Uma rota em cálculo usa uma versão só.

| Chamada | O que faz |
|---|---|
| `POST /api/v1/calibrations?minSamples=2` | Calcula e publica uma nova versão; `422` se não há dados suficientes |
| `GET /api/v1/calibrations` | Lista as versões; a primeira é a que vale |
| `DELETE /api/v1/calibrations/{versão}` | Apaga uma versão |

Os ajustes mudam as rotas de todos, não só de quem publicou.

**Preço.** As rotas ficaram um pouco mais lentas no mapa do Ceará (mediana de 109 para 123 ms na cidade e de 550 para
715 ms de Fortaleza ao Cariri), porque a busca precisa considerar que há ruas mais rápidas que o mapa. Continuamos sem os
atalhos CH e LM do GraphHopper, que são calculados com as velocidades e não combinariam com os ajustes.

Restrições de conversão vindas do PostGIS são mais difíceis que velocidades e ficam para depois.

## 12. Métricas e painéis

Uma *métrica* é um número medido ao longo do tempo. **p95** é o valor que 95% dos casos não ultrapassam: p95 de 200 ms
quer dizer que 95 de cada 100 chamadas levaram até 200 milissegundos.

| Grupo | O que medir |
|---|---|
| Confiabilidade | Parte das chamadas com sucesso e com erro; pedidos que falharam, repetidos ou abandonados; disponibilidade |
| Desempenho | Tempo de resposta (p50, p95, p99) por chamada, solver e veículo; tempo na fila; tempo de cálculo; vagas ocupadas; recusas `429` |
| Uso | Chamadas por endereço, origem e veículo; pontos e quilômetros por rota |
| Dados recebidos | Posições aceitas e recusadas; atraso entre gravar e receber; parte encaixada nas vias |
| Mapa e calibração | Idade do mapa; tempo para gerar e carregar o grafo; diferença entre tempo previsto e real |
| Recursos | Processador, memória (incluindo a limpeza de memória do Java), conexões com o banco, disco |

Métricas não levam coordenadas nem identificação de pessoas. Metas (por exemplo, o p95 aceitável) são definidas depois
das primeiras medições.

### Painéis automáticos

![Painel do Grafana com pedidos, tempos de resposta e cálculos](images/dashboard.jpg)

Os painéis do Grafana são arquivos do projeto, guardados no git:

```text
infra/observability/grafana/
├── provisioning/     # diz ao Grafana onde estão as fontes de dados, painéis e alertas
└── dashboards/       # um arquivo JSON por painel: hoje, api e jobs (fila e logs)
```

Ao subir o Compose, o Grafana carrega tudo sozinho, sem cliques. Para mudar um painel, edita-se na tela, exporta-se o
JSON e grava-se no git. Um teste confere se as métricas citadas nos painéis existem.

## 13. Em aberto

- Quem poderá chamar a API: só você ou outras pessoas pela internet? Se for pela internet, faltam HTTPS e, talvez, contas de usuário.
- Tamanho das faixas de horário e mínimo de amostras por trecho: decidir com dados em mãos.
- Se, no futuro, vale pedir permissão para usar os dados da empresa.
