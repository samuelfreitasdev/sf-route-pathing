[English](plan.md)

# sf-route-pathing: plano de trabalho

Detalha as fases do [desenho do sistema](architecture.pt-BR.md), onde os termos usados aqui são explicados. Cada passo só
termina quando o que está em "Pronto quando" funciona.

## Fase 1: primeira rota no Ceará

Situação: concluída e executada em Docker com o mapa do Ceará.

| Passo | O que fazer | Pronto quando |
|---|---|---|
| 1.1 | Criar o projeto: git (controle de versões), Gradle (compilação), pastas do monorepo, módulos, formatação e `CLAUDE.md` (guia para o assistente) | O projeto compila e os testes rodam |
| 1.2 | Núcleo: modelos de rota e a interface `Solver` | Testes com um solver falso passam |
| 1.3 | Solver de linha reta | Devolve distância e tempo entre os pontos |
| 1.4 | Script do mapa: baixar, recortar o Ceará, gerar o grafo e guardar em cache | A segunda execução termina sem gerar de novo |
| 1.5 | Solver GraphHopper para carro, moto e caminhão, com cancelamento e prazo máximo | Uma rota em Fortaleza segue as ruas, e um cálculo cancelado para |
| 1.6 | API `POST /api/v1/routes`, erros padronizados e limite de carga | Responde a rota, ou `429` (tente mais tarde) quando cheio |
| 1.7 | Chave de acesso (`X-API-Key`) | Sem chave válida, a resposta é `401` |
| 1.8 | Docker Compose com `sf-maps` e o app | Um comando sobe tudo |
| 1.9 | Métricas básicas, Prometheus e Grafana com painel no git | O painel mostra tempo de resposta, erros e memória do grafo |

## Fase 2: uso completo

Situação: concluída. A retomada de um trabalho abandonado foi provada por teste automático, não derrubando o programa em
execução. Os painéis do Grafana foram conferidos pelos dados que consultam, ainda não vistos na tela.

| Passo | O que fazer | Pronto quando |
|---|---|---|
| 2.1 | Banco PostgreSQL com PostGIS e gravação das rotas planejadas | Uma rota calculada pode ser consultada depois |
| 2.2 | Pedidos assíncronos com a fila em PostgreSQL | Fila cheia recusa pedidos, e um trabalhador derrubado não perde o seu |
| 2.3 | A mesma fila em Redis Streams | Os mesmos testes da fila passam nas duas |
| 2.4 | Interface Vue com o mapa | O caminho aparece com tempo e distância |
| 2.5 | Observabilidade completa: Loki, Tempo, Alloy, métricas da fila e alertas | Fila, logs e rastros aparecem no Grafana |

Acrescentado a pedido, depois da fase 2: zonas a evitar (seção 6 do desenho) e novo visual da interface.

## Fase 3: gravações de GPS

Situação: passos 3.1 a 3.3 concluídos. O 3.4 depende de você gravar trajetos com um app que exporte GPX e importá-los na aba
"Gravações".

| Passo | O que fazer | Pronto quando |
|---|---|---|
| 3.1 | Importação de arquivos (GPX e JSON próprio) e envio em lotes | Importar o mesmo arquivo duas vezes não duplica posições |
| 3.2 | Simulador com velocidades "verdadeiras" escondidas | Gera trajetos repetíveis |
| 3.3 | Encaixar as posições nas vias | Um trajeto simulado volta às ruas de onde saiu |
| 3.4 | Gravar trajetos reais no celular | Suas gravações são recebidas e encaixadas |

## Fase 4: melhorar o mapa

Situação: concluída com dados do simulador; falta medir com gravações reais. No 4.2 escolhemos ajustar em memória (seção 11
do desenho). No 4.4, as restrições vêm do OpenStreetMap pelos perfis de cada veículo e são testadas no mapa inventado;
quanto o mapa do Ceará informa sobre altura e peso ainda não foi medido.

| Passo | O que fazer | Pronto quando |
|---|---|---|
| 4.1 | Calcular velocidades por trecho e faixa de horário | A calibração recupera as velocidades do simulador |
| 4.2 | Protótipo do ajuste sem gerar o grafo de novo (seção 11 do desenho) | Há medições para decidir entre ajustar em memória ou gerar de novo |
| 4.3 | Publicar os ajustes no GraphHopper | O erro cai em viagens não usadas no cálculo |
| 4.4 | Restrições de vias, incluindo as de caminhão | Uma via restrita é evitada |

## Fase 5: solver pgRouting

Situação: concluída. No 5.1, as tabelas saem do grafo do GraphHopper, e não do `osm2pgrouting` (seção 6 do desenho). No
5.5, os dois solvers deram o mesmo caminho em 64 pedidos; o pgRouting demorou de 2 a 9 vezes mais.

| Passo | O que fazer | Pronto quando |
|---|---|---|
| 5.1 | Serviço `routing-db` e importação do Ceará pelo `sf-maps` | As tabelas de ruas são criadas com um comando |
| 5.2 | `pgrouting-solver` para carro | Uma rota em Fortaleza segue as ruas e respeita a mão única |
| 5.3 | Moto, caminhão e conversões proibidas | Cada veículo tem seus custos e filtros |
| 5.4 | Copiar as velocidades calibradas do `db` para o `routing-db` | A mudança vale na consulta seguinte |
| 5.5 | Comparar com o GraphHopper | Há números de tempo de resposta e diferença entre rotas |

A fase 5 depende da fase 1. O passo 5.4 também depende da fase 4. Ela pode ser antecipada.

## Fase 6: app iOS

Situação: concluída e testada no simulador de iPhone, com um percurso inventado: 76 posições gravadas, exportadas e
importadas pela interface web. Falta usar num iPhone de verdade, na rua.

| Passo | O que fazer | Pronto quando |
|---|---|---|
| 6.1 | Gravar um trajeto no celular | O trajeto aparece no app |
| 6.2 | Exportar o trajeto em arquivo | O arquivo é importado sem posições perdidas |
| 6.3 | Importar o arquivo pela interface web | O trajeto do celular aparece no mapa |

A fase 6 depende do passo 3.1.

## Riscos a resolver cedo

- **Memória do grafo:** medir no passo 1.4.
- **Ajuste sem gerar o grafo:** no passo 1.5, guardar no grafo o número da via no OpenStreetMap, para não mudar o formato depois.
- **Caminhão:** no passo 1.5, conferir quanto o OpenStreetMap do Ceará informa sobre altura e peso.
