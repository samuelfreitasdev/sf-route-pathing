[Português](README.pt-BR.md)

# Load and reliability tests

This module calls the running system the way many users would, and says whether it stood up to it.

```bash
make perf
```

It starts a **separate copy** of the system (port 8090, empty database, the same map, read-only), runs the tests and
removes the copy. Your history and your request limit are not touched. It needs Docker and a map already built
(`make up` once).

## What is tested

| Scenario | What it does | Passes when |
|---|---|---|
| `smoke` | 60 routes, one at a time | all answered |
| `load` | the expected use: 20 requests a second for 1 minute | none refused; p95 up to 500 ms |
| `stress` | 25, 50, 100, 200, 400 and 800 a second, 15 s each | the expected rate is sustained |
| `spike` | a 10-second crowd, 20 times the usual | speed is back to normal afterwards |
| `soak` | the expected use for a long time | the end is not slower than the start |
| `jobs` | 900 calculations sent to the queue | all finish |
| `recovery` | the same, killing the server midway | nothing is lost after the restart |

*p95* is the time within which 95 of every 100 requests were answered. In every scenario there must also be no server
error or timeout, every route must be the same as with the system idle, and a refusal must say when to try again.
Refusing under excess load (code 429) is expected: it is how the server protects itself.

Choose scenarios and sizes:

```bash
make perf SCENARIOS="load soak" SECONDS=600 RATE=50
```

By default the tests use the GraphHopper solver and the queue in PostgreSQL. To test the others:

```bash
make perf SOLVER=pgrouting
```

```bash
make perf QUEUE=redis
```

To compare the number of connections the pgRouting solver opens to its database (4 unless set):

```bash
ROUTE_ROUTING_DB_CONNECTIONS=8 make perf SOLVER=pgrouting
```

With `SOLVER=pgrouting` the copy gets a routing database of its own and takes a few more minutes to copy the map into it.

`soak` is left out of the default run because it is only useful when long. `SECONDS` sets the length of `load` and
`soak`, `RATE` the expected requests a second, `JOBS` the queued calculations (up to 1000). The report is saved in
`build/reports/performance/`.

## Reading the numbers

The test, the server and the database share your computer, so the numbers are only comparable with runs on the same
computer, with the same programs open.
