[English](README.md)

# sf-route-pathing

[![CI](https://github.com/samuelfreitasdev/sf-route-pathing/actions/workflows/ci.yml/badge.svg)](https://github.com/samuelfreitasdev/sf-route-pathing/actions/workflows/ci.yml)

Calcula o caminho, o tempo e a distância entre pontos na Terra, usando vários solvers (formas de calcular), e mostra o
caminho em um mapa. Começa pelo Ceará, para carro, moto e caminhão.

**Situação:** as fases 1 a 6 funcionam com o mapa real do Ceará em uma máquina: interface web, API (pedidos diretos e em
segundo plano), histórico de rotas, chave de acesso, e métricas, logs e rastros. Aprender velocidades com gravações foi
medido só com trajetos simulados. O [app de iPhone](ios/README.pt-BR.md) foi testado só no simulador.

- [Desenho do sistema](docs/architecture.pt-BR.md)
- [Plano de trabalho](docs/plan.pt-BR.md)
- [Ideias esperando decisão](docs/ideas.pt-BR.md)

## O sistema em funcionamento

Marcar paradas, calcular, comparar dois solvers e trocar de carro para caminhão (que escolhe outras ruas):

![Animação: paradas marcadas no mapa, rota calculada, depois a rota de caminhão](docs/images/pt/route.gif)

Desviar de uma zona a evitar:

![Animação: a rota muda para contornar a zona marcada em vermelho](docs/images/pt/zones.gif)

Os três temas:

![Animação: o mesmo mapa nos temas Neon, Claro e Estrada](docs/images/pt/themes.gif)

O app de gravação para iPhone:

<img src="docs/images/pt/app.gif" width="300" alt="Animação do app: lista de trajetos, gravação, trajeto gravado e veículo">

| Trajetos | Gravando | Trajeto gravado | Veículo |
|---|---|---|---|
| <img src="docs/images/pt/app-trips.jpg" width="200" alt="Trajetos"> | <img src="docs/images/pt/app-recording.jpg" width="200" alt="Gravando"> | <img src="docs/images/pt/app-trip.jpg" width="200" alt="Trajeto gravado"> | <img src="docs/images/pt/app-vehicle.jpg" width="200" alt="Veículo"> |

As imagens usam só dados inventados: trajetos do simulador e posições simuladas no iPhone de teste.

## Execução

São necessários o [Docker](https://docs.docker.com/get-docker/) (roda os programas em caixas isoladas, chamadas
contêineres), o `make` (executa os comandos abaixo) e o [mise](https://mise.jdx.dev) (instala as ferramentas Java). Para
alterar a interface web também é preciso o [Node.js](https://nodejs.org) 24 ou mais novo.

Crie a configuração local, com senhas e chaves aleatórias, em um arquivo chamado `.env`:

```bash
make setup
```

Suba tudo. Na primeira vez ele baixa o mapa (cerca de 450 MB) e gera o grafo (o mapa transformado em uma rede de ruas),
o que leva alguns minutos:

```bash
make up-all
```

Abra <http://localhost:8080>. A página pede a chave de acesso uma vez: ela está no arquivo `.env`, depois de `local:` em
`ROUTE_API_KEYS`. Clique no mapa para adicionar paradas, ou use um dos exemplos.

**Temas:** a lista no topo do painel troca o visual entre Neon, Claro e Estrada. O Estrada usa cores sóbrias e mostra o
resultado como um itinerário, com o horário previsto em cada parada para quem sai no momento do cálculo.

**Gravações de GPS:** na aba "Gravações", importe um arquivo GPX (o formato que a maioria dos apps de trilha exporta) ou
o JSON do projeto. O sistema descobre por quais ruas o trajeto passou e mostra as posições lidas sobre o caminho. Sem
gravações suas à mão, o [simulador](simulator/README.pt-BR.md) inventa algumas: `make simulate`.

**Velocidades aprendidas:** na mesma aba, "Aprender com as gravações" calcula a velocidade de cada trecho de rua já
percorrido e passa a usá-la nas rotas; "Desfazer" volta atrás. Um trecho precisa de pelo menos duas passagens. Na aba
"Planejar", o campo "Saída" escolhe o horário, que muda o resultado nos picos.

**Zonas a evitar:** em "Desenhar zona a evitar", marque no mapa os cantos de uma região (uma *geofence*, ou cerca
virtual) e clique no primeiro canto para fechar. A rota é recalculada sem passar por ela. As zonas ficam guardadas no
navegador e podem ser desligadas ou apagadas.

| Endereço | O que é |
|---|---|
| <http://localhost:8080> | A interface web e a API |
| <http://localhost:3000> | Grafana, os painéis (usuário `admin`, senha no `.env`) |
| <http://localhost:9090> | Prometheus, que coleta os números e confere os alertas |

**Testes de carga:** `make perf` mede quanto o sistema aguenta e se nada se perde quando ele cai, numa cópia separada
([o que é testado](backend/tests/route-performance/README.pt-BR.md)).

**Dois solvers lado a lado:** `make up-pgrouting` sobe tudo e mais o solver pgRouting, que calcula dentro de um banco de
dados. Marque os dois em "Solvers para comparar", ou rode `make compare`.

`make up` sobe sem os painéis, `make up-redis` usa Redis Streams como fila dos pedidos em segundo plano, e `make down`
para tudo mantendo os dados. `make help` lista todos os comandos.

Dados do mapa © colaboradores do [OpenStreetMap](https://www.openstreetmap.org/copyright).

## Contribuição e licença

Veja [como contribuir](CONTRIBUTING.pt-BR.md), o [código de conduta](CODE_OF_CONDUCT.pt-BR.md) e a
[política de segurança](SECURITY.pt-BR.md). O código está sob a [licença Apache 2.0](LICENSE); o [NOTICE](NOTICE) trata
dos dados do mapa e das imagens.
