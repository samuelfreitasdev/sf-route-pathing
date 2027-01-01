[English](README.md)

# Testes de carga e confiabilidade

Este módulo chama o sistema em funcionamento como muitos usuários fariam, e diz se ele aguentou.

```bash
make perf
```

Ele sobe uma **cópia separada** do sistema (porta 8090, banco vazio, o mesmo mapa, só para leitura), roda os testes e
remove a cópia. O seu histórico e o seu limite de pedidos não são afetados. Precisa do Docker e de um mapa já gerado
(`make up` uma vez).

## O que é testado

| Cenário | O que faz | Passa quando |
|---|---|---|
| `smoke` | 60 rotas, uma de cada vez | todas respondidas |
| `load` | o uso esperado: 20 pedidos por segundo durante 1 minuto | nenhum recusado; p95 de até 500 ms |
| `stress` | 25, 50, 100, 200, 400 e 800 por segundo, 15 s cada | o ritmo esperado é sustentado |
| `spike` | uma multidão de 10 segundos, 20 vezes o normal | a velocidade volta ao normal depois |
| `soak` | o uso esperado por muito tempo | o fim não é mais lento que o começo |
| `jobs` | 900 cálculos enviados para a fila | todos terminam |
| `recovery` | o mesmo, derrubando o servidor no meio | nada se perde depois de ele voltar |

*p95* é o tempo dentro do qual 95 de cada 100 pedidos foram respondidos. Em todo cenário também não pode haver erro do
servidor nem estouro de prazo, cada rota tem de ser igual à calculada com o sistema parado, e uma recusa tem de dizer
quando tentar de novo. Recusar sob excesso de carga (código 429) é esperado: é como o servidor se protege.

Para escolher cenários e tamanhos:

```bash
make perf SCENARIOS="load soak" SECONDS=600 RATE=50
```

Por padrão o teste usa o solver GraphHopper e a fila no PostgreSQL. Para testar os outros:

```bash
make perf SOLVER=pgrouting
```

```bash
make perf QUEUE=redis
```

Para comparar o número de conexões que o solver pgRouting abre com o banco dele (4 se nada for dito):

```bash
ROUTE_ROUTING_DB_CONNECTIONS=8 make perf SOLVER=pgrouting
```

Com `SOLVER=pgrouting` a cópia ganha um banco de rotas próprio e leva alguns minutos a mais para copiar o mapa para ele.

O `soak` fica fora da execução padrão porque só é útil se for longo. `SECONDS` define a duração do `load` e do `soak`,
`RATE` os pedidos esperados por segundo e `JOBS` os cálculos na fila (até 1000). O relatório fica em
`build/reports/performance/`.

## Como ler os números

O teste, o servidor e o banco dividem o seu computador, então os números só se comparam com execuções no mesmo
computador, com os mesmos programas abertos.
