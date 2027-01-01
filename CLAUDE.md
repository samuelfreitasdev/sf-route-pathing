# CLAUDE.md

Guia para agentes de IA neste repositório. Leia também o [desenho do sistema](docs/architecture.pt-BR.md) e o
[plano de trabalho](docs/plan.pt-BR.md). Regras por assunto ficam em `.claude/rules/`; passo a passo de tarefas
repetidas, em `.claude/skills/`.

## O que é

**sf-route-pathing**: calcula o caminho, o tempo e a distância entre pontos na Terra, com vários solvers, e mostra o
caminho no mapa. Região inicial: Ceará. Veículos: carro, moto e caminhão.

**Estado atual:** fases 1 e 2 implementadas e executadas com o mapa do Ceará: solvers de linha reta e GraphHopper, API
direta e assíncrona, histórico no PostGIS, filas PostgreSQL e Redis, interface Vue, métricas, logs, rastros e alertas.
Da fase 3, prontos os passos 3.1 a 3.3 (gravações, simulador e encaixe nas vias); fase 4 pronta
(velocidades aprendidas, aplicadas sem gerar o grafo de novo), medida só com trajetos simulados. Fase 5 pronta (solver pgRouting, opcional).
Fase 6 pronta (app iOS), testada só no simulador.
Ideias esperando decisão do usuário:
[docs/ideas.pt-BR.md](docs/ideas.pt-BR.md) (anote ali; não implemente sem aprovação).

## Stack

Kotlin 2.5 · JDK 25 · Spring Boot 4.2 (WebFlux + coroutines) · GraphHopper 11.1 · jOOQ (tabelas declaradas à mão) + R2DBC + Flyway · PostgreSQL com PostGIS ·
Redis Streams (lettuce) · Vue 3 + Vite + Tailwind/DaisyUI + Leaflet · Prometheus, Grafana, Loki, Tempo, Alloy · Gradle (Kotlin DSL, catálogo em
`backend/gradle/libs.versions.toml`, convenção `route.base` em `backend/buildSrc`). pgRouting 4 (banco separado, opcional).
App iOS: Swift 6, SwiftUI, projeto gerado por XcodeGen (`ios/project.yml`; o `.xcodeproj` não vai para o git).

## Pastas

Cada projeto tem a sua pasta, com o próprio build. **A raiz não tem build** (nada de Gradle nem npm): só documentação,
configuração comum do repositório e arquivos para IA.

| Pasta | Projeto |
|---|---|
| `backend/` | Servidor Kotlin (build Gradle) |
| `web/` | Interface Vue |
| `ios/` | App de gravação |
| `simulator/` | Gerador de trajetos simulados |
| `infra/` | Geração do mapa e observabilidade |
| `docs/` | Documentação |

## Módulos do backend (arquitetura hexagonal)

| Módulo | Papel | Pode depender de |
|---|---|---|
| `backend/libs/route-core` | Domínio, ports, interface `Solver` | Kotlin, coroutines, kotlin-logging |
| `backend/libs/route-repository` | Persistência | core |
| `backend/libs/route-graph` | Configuração do grafo, comum a quem gera e a quem lê | GraphHopper |
| `backend/libs/route-queue/*` | Implementações da fila de pedidos | core |
| `backend/libs/route-solvers/*` | Implementações de `Solver` | core (GraphHopper e pgRouting também usam graph) |
| `backend/services/route-app` | API, trabalhadores, configuração | os de cima |
| `backend/tests/route-performance` | Testes de carga e confiabilidade, por HTTP (`make perf`); não usa os outros módulos | — |
| `backend/services/route-maps` | Gera o grafo (`sf-maps` no Compose) e preenche o `routing-db` | graph, pgrouting-solver |

A interface (`web/`) vira arquivos estáticos dentro da imagem do `route-app` (ver `backend/Dockerfile`).

**Regra de ouro:** `route-core` NUNCA importa Spring, jOOQ, GraphHopper, Redis ou Jackson.

## Comandos

Na raiz, pelo `Makefile` (`make help` lista todos). Ao mudar um comando, mude o Makefile.

```bash
make setup         # cria o .env com segredos aleatórios e instala o JDK 25
make check         # formata, compila, testa e valida os arquivos do Compose
make run-local     # API fora do Docker (só o banco nele), solver de linha reta
make web-dev       # interface com recarga automática em http://localhost:5173
make up            # API em Docker (na primeira vez baixa o mapa, ~450 MB, e gera o grafo)
make up-all        # o mesmo, com métricas, logs, rastros e painéis
make up-redis      # com a fila em Redis Streams
make up-pgrouting  # o up-all mais o solver pgRouting e o banco dele
make compare       # tempo e diferença entre graphhopper e pgrouting (TRIPS=)
make route         # pede uma rota de exemplo em Fortaleza
make ios-test      # testes da lógica do app iOS (macOS); ios-build compila para o simulador
make perf          # carga e confiabilidade numa cópia separada do sistema (SCENARIOS=, RATE=, SECONDS=, JOBS=)
make simulate      # inventa trajetos de GPS e os importa (SEED=, TRIPS=)
make evaluate      # erro do tempo previsto contra o "verdadeiro" do simulador (TRIPS=)
```

O CI (`.github/workflows/ci.yml`) repete `make check` (sem formatar, só conferindo), `ios-test` e `ios-build` numa
cópia limpa, a cada envio à `main` e a cada pull request. Num pull request, o job do iPhone (macOS, com fila demorada) só
roda se mudar `ios/`, o `Makefile` ou o fluxo. Mudou um comando de verificação: mude o fluxo também. Mantenha os testes
e o CI rápidos.

Um módulo só, de dentro de `backend/`: `./gradlew :libs:route-core:test`.

## Armadilhas

- A interrupção só para o GraphHopper por causa de `InterruptibleGraphHopper`; não ative CH.
- Quem gera e quem lê o grafo usam `GraphDefinition`. Mudou algo nela: a chave muda e o `sf-maps` gera outro grafo.
- Mapas minúsculos precisam de `minNetworkSize = 0`, senão o GraphHopper descarta tudo.
- `postgis` e `pgrouting` não publicam imagem ARM; no Apple Silicon rodam emuladas.
- Testes do backend precisam do Docker (Testcontainers).
- O PostgreSQL do Compose usa a porta 5434 na máquina, para não colidir com outro na 5432.
- Mensagens de erro do banco podem citar valores: nunca logar a exceção inteira de consultas com coordenadas.
- Não mude classes no elemento que o Leaflet controla (`:class` apaga as dele). Tema do daisyUI precisa de
  `--size-field` e `--size-selector`.
- Zonas a evitar só funcionam sem CH; um solver que não as respeita deve recusar o pedido (`avoidsAreas`).
- O encaixe nas vias usa erro de posição de 30 m; o mapa inventado não mostra problemas de ajuste, teste no real.
- Velocidades aprendidas entram na função de peso (`LearnedWeighting`), pela dica `speed_band`; o grafo não muda. O
  trecho é via do OSM + as duas pontas, nunca o número interno da aresta.
- As tabelas do `routing-db` saem do grafo (`RoutingDbExport`). Mudou tabela ou custo: aumente `FORMAT`, senão a cópia
  antiga é mantida. `make up-all` recria o app sem o solver pgRouting.
- O arquivo que o app exporta é fixado em `ios/TrackKit/Tests/TrackKitTests/Fixtures/app-export.json`, lido também pelo
  teste do servidor. Mudou o formato: mude os dois lados. `make check` não roda o Swift: rode `make ios-test`.
- As cores do app iOS (`ios/App/Assets.xcassets`) são as dos temas `daylight` e `neon` de `web/src/assets/main.css`,
  convertidas para sRGB; o ícone é o do favicon. Mudou cor, canto ou logotipo de um lado: mude o outro.
- Limites de altura, largura e peso NÃO ficam no grafo: são aplicados a cada pedido (`VehicleSize`), nos dois solvers.
  O ajuste de trajetos às vias não aplica limite nenhum. As faixas aceitas se repetem em `VehicleSize` (core),
  `Vehicle.swift` e `web/src/lib/size.ts`.
- Arquivos importados vêm de fora: o leitor de GPX não aceita DTD nem entidades externas.
- A API responde erros em inglês; a interface os traduz em `web/src/lib/errors.ts`. Mensagem nova no servidor: traduza lá.
- As paradas dos exemplos da interface foram escolhidas para o caminhão com medidas padrão alcançá-las; confira se mudar.
- A porta 8081 (saúde e métricas) não exige chave e não pode ser publicada fora da máquina.

## Convenções essenciais

- Código, identificadores, commits e títulos de PR em **inglês**. Este guia, `.claude/` e a conversa em português.
- Commits no padrão Conventional Commits, sem citar assistentes de IA.
- Documentação em dois idiomas: `X.md` (inglês) e `X.pt-BR.md`, com o link para o outro na primeira linha. Alterou um,
  altere o outro. Escreva para leigos: nenhum termo antes de ser explicado.
- Pacote base `br.com.sf.route`. Indentação com TAB em Kotlin e Gradle.
- Versões de dependência só em `backend/gradle/libs.versions.toml`.
- Menor mudança que resolve (KISS, YAGNI).

## Documentação e notas do artigo

Fazem parte de cada tarefa, não de um momento posterior:

- Criar, atualizar e manter `README*`, `docs/`, este guia e `.claude/` junto com a mudança que os afeta.
- Anotar em [docs/article/notes.md](docs/article/notes.md) decisões, problemas, soluções e números medidos, para um
  futuro artigo no Medium.

## Antes de dar a tarefa por concluída

1. `make check` passa.
2. Testes cobrem o comportamento novo.
3. `docs/` (nos dois idiomas), `README*` e este arquivo atualizados se algo descrito neles mudou.
4. Notas do artigo atualizadas.
