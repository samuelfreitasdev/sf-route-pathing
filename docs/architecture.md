[Português](architecture.pt-BR.md)

# sf-route-pathing: system design

Status: phases 1 and 2 and steps 3.1 to 3.3 of phase 3 are implemented and run with the Ceará map; the rest is a proposal.

## 1. What the system does

![Planning screen with the route, distance and time](images/en/planner.jpg)

You give two or more points on Earth (each with a latitude and a longitude, the two numbers that locate a place) and a
vehicle type. The system returns the path along the streets, visiting the points **in the given order**, with the
distance and time of each leg and of the whole trip, and draws that path on a map.

- Vehicles: car, motorcycle and truck.
- First region: the Brazilian state of Ceará.
- Later: improve road speeds and restrictions with real GPS recordings.

Out of scope for now: choosing the best order of the stops, distance matrices (every distance between a list of points)
and live traffic.

## 2. Words used in this document

| Word | Meaning |
|---|---|
| OpenStreetMap (OSM) | An open world map maintained by volunteers |
| Graph | The map as a network: junctions connected by pieces of street |
| GraphHopper | A code library that computes paths over a graph built from OSM |
| Solver | One way of computing a route. The system accepts several |
| API | The addresses other programs call to use the system |
| Docker Compose | A tool that starts all the programs of the system with one command |

## 3. Overview

```text
 OSM (Northeast Brazil) ──► sf-maps ──► Ceará graph (kept on disk)
                                              │
 browser / other programs ──────► sf-route-pathing ──► PostgreSQL + PostGIS
                                              │
                                      metrics and logs ──► Grafana
```

| Docker Compose service | Role |
|---|---|
| `sf-maps` | Builds the graph, if it does not exist yet, and exits. It does not answer route requests |
| `sf-route-pathing` | API and web interface. Loads the graph and computes routes |
| `db` | PostgreSQL, the database, with PostGIS, the extension that understands coordinates |
| `routing-db` | A separate PostgreSQL, with PostGIS and pgRouting, only for the pgRouting solver (separate profile, phase 5) |
| `redis` | In-memory database, used only when the chosen queue is Redis Streams (separate profile) |
| Observability | Grafana (dashboards), Loki (logs, the records of what happened), Prometheus (metrics, numbers measured over time), Tempo (traces, the path of each call through the system) and Alloy (collects and delivers all of these) |

Observability lives in a separate Compose profile, so the system can start without it.

## 4. Code layout

The architecture is hexagonal: business rules sit in the center and know nothing about the database, the web or
GraphHopper. They declare what they need as interfaces (called *ports*), and the outer modules implement them.

| Module | Role | May depend on |
|---|---|---|
| `route-core` | Business rules, models, ports and the `Solver` interface | Kotlin and coroutines |
| `route-repository` | Writing to and reading from the database | `route-core` |
| `route-queue:postgres-queue` | Hands asynchronous requests to the workers. Can be swapped (section 7) | `route-core` |
| `route-queue:redis-queue` | The same delivery, using Redis Streams | `route-core` |
| `route-graph` | Graph configuration: vehicles and the information kept per street piece | GraphHopper |
| `route-solvers:graphhopper-solver` | Computes the route along the streets | `route-core`, `route-graph` |
| `route-solvers:haversine-solver` | Straight-line distance over the Earth and an average speed. Used for comparison | `route-core` |
| `route-solvers:pgrouting-solver` | Computes the route inside the routing database and fills its tables | `route-core`, `route-graph` |
| `route-maps` | The program that builds the graph (the `sf-maps` service) | `route-graph`, `pgrouting-solver` |
| `route-app` | API, workers, configuration | everything except `route-maps` |
| `web/` | Vue 3 interface with Leaflet (a map library for the browser), served by `route-app` itself | the API |

Technical base: Kotlin 2.5.0, JDK 25, Spring Boot 4.2.1, coroutines 1.11.0, GraphHopper 11.1, Gradle with a version
catalog, jOOQ and R2DBC for the database, Flyway for table changes. Coroutines are Kotlin's way of waiting for answers
without blocking a thread of execution.

### Monorepo folders

A *monorepo* is a single repository holding all the projects: server, interface, phone app and infrastructure. The modules
in the table above are laid out like this:

```text
sf-route-pathing/
├── backend/                  # Kotlin server, with the Gradle build
│   ├── services/             # programs that run
│   │   ├── route-app/
│   │   └── route-maps/
│   ├── libs/                 # code used by the services
│   │   ├── route-core/
│   │   ├── route-repository/
│   │   ├── route-graph/
│   │   ├── route-queue/      # postgres-queue, redis-queue
│   │   └── route-solvers/    # graphhopper, haversine, pgrouting
│   └── buildSrc/  gradle/  settings.gradle.kts
├── web/                      # Vue interface
├── ios/                      # recording app (future)
├── simulator/                # simulated track generator
├── infra/
│   ├── maps/                 # scripts that build the map
│   └── observability/        # alloy, loki, prometheus, tempo, grafana
├── docs/
└── compose.yaml              # starts everything (step 1.8)
```

Each project has its own folder and build; the root has nothing from Gradle.

Maps, graphs and GPS recordings **do not go into git**: they live in Docker volumes or in an ignored `data/` folder. Tests
use small made-up data.

### Asynchronous code

All server code uses coroutines: `suspend` functions (which can pause and resume later) and `Flow` (a sequence of values
that arrive over time). Database and network use libraries that do not block. There are two exceptions, kept isolated:

- GraphHopper computes directly, occupying the thread until it finishes. It runs on its own limited group, and can be
  cancelled (below).
- Flyway changes the tables in a blocking way, once, on start.

#### Cancelling a computation in progress

Java does not allow killing a thread by force. What one does is ask it to stop (*interrupt* it), and the code has to look
for that request. According to the GraphHopper 11.1 source, route computation does not look, so cancelling the coroutine
is not enough. The solution has two parts:

1. The computation runs inside `runInterruptible`, which turns coroutine cancellation into an interrupt.
2. GraphHopper calls a weighting function (how much each piece costs) all the time and lets us replace it
   (`createWeightingFactory`). Ours checks for an interrupt and, if there was one, ends the computation.

The thread is then free for the next request. As a safety net, each computation also has a maximum time (GraphHopper's
`timeout_ms` option). This still has to be proven with a test in phase 1, and it does not apply to the CH shortcut mode,
which does not use that function while computing.

## 5. Building and caching the graph

Building the graph is slow, so it only happens when something that affects it changes. A script run by `sf-maps`:

1. Downloads the Northeast Brazil map from Geofabrik (a site that publishes OSM extracts, about 450 MB). If the file is
   already on disk, it is not downloaded again.
2. Cuts out Ceará with the `osmium` tool, using the state boundary found in that same file.
3. Computes a **key**: a fingerprint of the map file, the GraphHopper version, the `route-graph` configuration and the
   version of the speed adjustments.
4. If a graph with that key already exists, it exits at once.
5. Otherwise it builds the graph in a temporary folder and, only after success, renames it to the key's folder. An
   interrupted build is never mistaken for a finished graph.

Everything is stored in a Docker volume (a disk that survives when the programs are stopped). `sf-route-pathing` starts
only after `sf-maps` exits successfully. To fetch a newer map, run the script asking for an update.

Limitation: with only Ceará cut out, a path that would leave the state and come back is not found.

## 6. Computing routes

### The `Solver` interface

Each solver has a name, states which vehicles it serves and receives the request (points and vehicle). It returns the
distance in meters, the duration in seconds, the shape of the path and the values of each leg. Solvers are discovered
automatically (`ServiceLoader`, a Java feature), as in sf-location-geocoder. A request may name more than one solver to
compare the results.

### Vehicles

Each vehicle is a GraphHopper *profile*: a set of rules about where it may go and how fast. Car, motorcycle and truck
are included from the start.

**Measures.** A route request may inform height, width and weight (`size`: `heightMeters`, `widthMeters`, `weightTons`),
and streets with a lower limit are left out. The limits are applied to each request instead of being fixed in the graph,
so they serve anything from a van to a semi-trailer. A truck without measures is taken as a large one: 4 m high, 3 m wide
and 18 t. A car without measures has no limit, and a motorcycle uses none. A recording file may declare its vehicle
(`vehicle`: `type` and the measures), which wins over the one chosen when importing. No limit is applied when a recording
is put on the streets: the vehicle did go there.

All of this depends on the limit being recorded in OpenStreetMap. In Ceará that is rare: of 840,802 street pieces, 3,065
have a height limit, 3,750 a width limit and 7 a weight limit. A route without warnings does not guarantee the vehicle
fits. Length, load per axle and dangerous goods are not considered.

### pgRouting solver

pgRouting is a PostgreSQL extension that computes paths over tables. It is one of the solvers, with a **separate
database** (`routing-db`), on another PostgreSQL server, so that route computation does not compete for resources with
the system's data. It is optional: `make up-pgrouting` turns both on.

```text
 sf-maps ──► GraphHopper graph ──► tables in routing-db
 sf-route-pathing ──► pgrouting-solver ──► SQL query on routing-db ──► route
```

- **Import:** `sf-maps` writes into `routing-db` the streets of the graph it has just built: each piece with its time and
  *cost* (the number the search tries to minimize) in each direction, per vehicle, and the forbidden turns. The same graph
  is not written twice.
- **Why not `osm2pgrouting`:** that tool, planned earlier, does not import forbidden turns, and its default tables do not
  keep what says who may pass (including truck height and weight). Starting from the graph, both solvers see the same map.
  In exchange, comparing them cannot reveal mistakes in reading the map.
- **Query:** each point is taken to the nearest street, even in the middle of a block, and the function
  `pgr_trsp_withPoints` finds the path respecting forbidden turns. The search looks first around the points and, if it
  finds nothing, at the whole map.
- **Zones to avoid:** streets touching the zone are left out of the query.
- **Learned speeds:** they stay in the `db` database; the solver copies them to `routing-db`, and they count from the next
  query. `routing-db` can be wiped and filled again without losing anything.
- **Connections:** the solver keeps at most 4 connections open to `routing-db`, so at most 4 searches run there at once.
  `ROUTE_ROUTING_DB_CONNECTIONS` changes that number; it has no effect above the number of routes the server computes at
  once (one per processor).
- **Limits:** there is no extra cost for making a U-turn; a 30-second limit applies inside the database itself; there is no
  pgRouting image for Apple Silicon, so it runs emulated.

### Zones to avoid

![Route going around a zone to avoid](images/en/zones.gif)

The caller can send regions the route must not cross (*geofences*, or virtual fences) in the `avoid` field: a list of
polygons, each given by its corners. Up to 10 zones, with 3 to 50 corners each.

```json
"avoid": [[{"latitude": -3.757, "longitude": -38.522}, {"latitude": -3.757, "longitude": -38.498},
           {"latitude": -3.773, "longitude": -38.498}]]
```

- In GraphHopper, every street touching a zone gets priority zero **for that request only**, without rebuilding the graph.
- The straight line cannot go around. Instead of silently ignoring the zone, the request is refused (`422`).
- A polygon whose sides cross, or a stop inside a zone, also results in `422`.
- Zones are stored with the route and the request, so the history shows the conditions it was computed under.

## 7. API: synchronous and asynchronous calls

**Synchronous:** the caller waits for the answer in the same call. **Asynchronous:** the caller gets a ticket number and
fetches the result later.

### Version

The version appears in the address: `/api/v1/...`. Adding an optional field does not change the version. Removing,
renaming or changing the meaning of something creates `/api/v2`, and the previous one keeps working for an announced
period.

### HTTP and JSON standards

HTTP is the protocol of calls on the web, and JSON is the text format of the data.

- **Methods:** `GET` reads, `POST` creates or computes, `DELETE` cancels or erases.
- **Responses:** `200` fine, `201` created, `202` accepted for later, `400` malformed request, `401` not identified,
  `404` does not exist, `413` request too large, `422` data makes no sense (such as a point off the map), `429` too many
  requests and `503` system unavailable.
- **Errors:** always in the *Problem Details* format (RFC 9457 standard), with the error type, a title and an explanation.
- **Names:** in English, `camelCase` style, with the unit in the name (`distanceMeters`, `durationSeconds`).
- **Dates:** ISO 8601, in universal time (UTC), such as `2026-12-22T14:30:00Z`.
- **Path shape:** GeoJSON, the common format for maps. In it the order is longitude then latitude.
- **Contract:** the API is described in OpenAPI, a file that lists calls and fields, and a test warns if it changes by
  accident.

### Access key

From phase 1, every call under `/api/v1` requires a key, sent in the `X-API-Key` header. Without it, the response is
`401`. Each source has its own key, which can be revoked, and usage limits are counted per key.

- Today keys come from configuration and the app keeps only their *hash* in memory (a summary from which the key cannot
  be recovered). Keeping them in the database, to create and revoke without a restart, is in [ideas](ideas.md).
- Keys never go into git or into logs.
- If the system is exposed to the internet, HTTPS (the encrypted connection) is mandatory, otherwise the key travels in
  readable form.
- Metrics addresses live on an internal port, away from the internet.

### Calls

| Call | What it does |
|---|---|
| `POST /api/v1/routes` | Computes, stores and returns the route at once |
| `GET /api/v1/routes` | History of your routes, newest first |
| `GET /api/v1/routes/{id}` | One stored route |
| `POST /api/v1/route-jobs` | Accepts the request and returns `202 Accepted` with its identifier |
| `GET /api/v1/route-jobs/{id}` | Status and, when ready, result |
| `GET /api/v1/route-jobs/{id}/events` | Reports status changes as they happen (SSE, a continuous push from the server) |
| `DELETE /api/v1/route-jobs/{id}` | Cancels a request that has not finished |
| `GET /api/v1/solvers` | Lists solvers and vehicles |

Request statuses: `QUEUED` (waiting), `RUNNING` (being computed), `DONE`, `FAILED` and `CANCELLED`.

### Backpressure

It means the system refuses or holds work when it is full, instead of accepting everything and freezing.

- **Synchronous:** there is a maximum number of computations at the same time. Beyond it, a request waits briefly and,
  if no slot opens, receives `429 Too Many Requests` with a `Retry-After` header (in how many seconds to try again).
- **Asynchronous:** each worker (the part of the program that runs requests) takes a
  new one only when it is free. The queue has a maximum size; when full, new requests receive `429`.
- **Separation:** synchronous and asynchronous work have their own limits, so neither takes all the slots of the other.
- **Abandonment:** a worker keeps renewing a deadline while computing. If the program crashes, the deadline passes and
  the request returns to the queue, up to a maximum number of attempts.

Backpressure applies to the whole API:

| Situation | Response |
|---|---|
| One client calls too much | `429` with `Retry-After` |
| System full (computations, queue or position intake) | `429` with `Retry-After` |
| Body too large or too many points in one request | `413` |
| Something essential is down, such as the database | `503` with `Retry-After` |
| Whoever follows over SSE reads slowly | Gets the latest status and skips the ones in between |

Nothing piles up in memory without a limit.

### The queue as a swappable component

Yes. The queue sits behind a port in `route-core`, and each technology is its own module, chosen by configuration
(`route.queue.type=postgres`).

```kotlin
interface RouteJobQueue {
    suspend fun publish(jobId: RouteJobId)
    fun consume(): Flow<Delivery>   // Delivery: the identifier, plus confirm() or giveBack()
}
```

For swapping to work, the queue does little: **it only delivers identifiers**. Everything else stays the same whatever
the technology:

- The request and its status live in the `route_job` table, which is always the source of truth.
- The maximum queue size (a count of `QUEUED` requests), the worker's deadline and the number of attempts are rules in
  `route-core`.
- A queue may deliver the same identifier more than once. Before computing, the worker changes the request from `QUEUED`
  to `RUNNING` in a single database operation; only whoever gets that change computes.
- If a request was saved but the notice to the queue was lost, a periodic routine publishes old `QUEUED` requests again.

The same set of tests applies to every implementation. There is also an in-memory queue, used in tests.

| Alternative | For | Against |
|---|---|---|
| PostgreSQL | No extra service; easy to inspect | Workers query the database from time to time; queue and data compete for the same database |
| RabbitMQ | Built for task queues: confirmation, per-worker limit and priority | One more service to run |
| NATS JetStream | Light, keeps messages on disk, and a worker asks when it is free | Less common in the Spring ecosystem |
| Valkey or Redis Streams | Fast; also works as a cache | What survives a crash depends on how writing to disk is configured |
| Kafka | Very high volume and replaying history, useful for receiving GPS positions | Heavy and awkward for tasks confirmed one by one |
| Hazelcast with Camel | Already used in sf-location-geocoder | In-memory queue: losing no requests takes extra configuration |

Decision: **PostgreSQL is the default** and **Redis Streams is the second implementation**, also as a way to learn the
technology. Switching takes `route.queue.type=redis` and the Compose profile that starts Redis. All limits are
configurable and show up as metrics in Grafana.

In the Redis Streams implementation (a *stream* is a list of messages that only grows at the end):

- Publishing appends the identifier to the stream (`XADD`).
- Workers form a *consumer group*, which shares the messages among them. Each one asks for a new message (`XREADGROUP`)
  only when it is free.
- Confirming marks the message as handled (`XACK`) and deletes it (`XDEL`).
- Giving back publishes the identifier again and confirms the old message.
- A message delivered to a worker that crashed is taken over by another (`XAUTOCLAIM`).
- Redis writes to disk (`appendonly yes`). If something is still lost, the routine that publishes old `QUEUED` requests
  again recovers it, because the request is still in PostgreSQL.

Switching queues while requests are waiting loses none: the same routine publishes them to the new queue.

## 8. Stored data

| Table | Content |
|---|---|
| `route_job` | Request, status, attempts and the worker's deadline |
| `route_plan` | Planned route: points, vehicle, solver, distance, duration, shape and the key of the graph used |
| `route_queue` | Identifiers waiting, when the queue is the PostgreSQL one |
| `track` | One GPS recording |
| `track_point` | Each position of a recording: coordinate, time and, if known, speed and accuracy |
| `speed_observation` | Speed observed on a piece of road, with direction and time |

Deleting a recording also deletes its positions and the speeds observed in it; adjustments already published stay, since
they only hold numbers per piece of road. Each source only sees its own routes and requests. Routes hold coordinates and
are currently kept with no expiry date; deciding it is in [ideas](ideas.md).

## 9. Improving speeds

1. **Receive recordings** through an API, whatever their source.
2. **Snap them to roads** (*map matching*): find which street each sequence of positions went through. The
   `graphhopper-map-matching` library does this.
3. **Observe:** compute the speed on each piece. A piece is identified by OSM data (way, segment and direction), because
   GraphHopper's internal number may change on every build.
4. **Aggregate:** group observations by piece, vehicle and time of day, ignoring absurd values and pieces with few
   samples.
5. **Publish:** create a new version of the adjustments. The app applies it to the graph already loaded, without building
   the map again and without a restart (section 11). Deleting the version in use brings the previous one back.
6. **Measure:** compare the predicted time with the real time of trips that were **not** used for the adjustment.

Sources of recordings, in order:

1. **Simulator:** it uses hidden "true" speeds, and we check whether calibration recovers them. It tests the algorithm
   but does not make the map any closer to reality.
2. **My own recordings**, made on a phone. At first any app that exports GPX (a common format for GPS tracks) will do;
   our own iOS app can come later.
3. **Data from a vehicle tracking company**, perhaps in the future, if I ask for and get permission.

Positions of people and vehicles are personal data (in Brazil, under the LGPD, the general data protection law). Even
one's own recordings reveal home and routine, so they stay out of the code repository. Before using a company's data:
written permission, removal of anything that identifies driver, vehicle or customer, and trimming the start and end of
each trip.

### Receiving coordinates

Apps and services send recordings through their own addresses. At first they are part of `sf-route-pathing`; since the
rules live in `route-core`, they can become a separate service if volume demands it.

| Call | What it does |
|---|---|
| `POST /api/v1/tracks` | Opens a recording and returns its identifier |
| `POST /api/v1/tracks/{id}/points` | Sends a batch of positions |
| `POST /api/v1/tracks/{id}/complete` | Closes the recording |
| `POST /api/v1/tracks/imports` | Imports a GPX file (the only input that is not JSON) |
| `DELETE /api/v1/tracks/{id}` | Erases a recording and its positions |

- Each position has a sequence number. Sending a batch again duplicates nothing, which matters when a phone loses signal.
- Like the rest of the API, it requires the access key (section 7).
- Impossible positions (out of bounds, absurd jumps) are refused and counted.

### Importing files

This is the iOS app's route: it keeps everything on the phone and exports a file, which is imported at
`POST /api/v1/tracks/imports` (by another program or through the web interface).

- Formats: GPX and our own JSON, with a version number, which also carries the speed and accuracy of each position.
- The response is `202 Accepted`: the file is processed afterwards, and its status can be queried.
- The report says how many positions were accepted and refused, and why.
- Importing the same file twice duplicates nothing, since the system keeps a fingerprint of each file.
- There is a maximum file size; above it, `413`.

### How a recording is handled

![Imported recording matched to the streets](images/en/tracks.jpg)

- A refused position is still stored, with the reason: outside the world, accuracy worse than 100 meters, impossible
  speed or jump (more than 70 meters per second).
- Once closed, the recording waits in the `track` table until it is matched to the streets, one at a time. States:
  `OPEN` (receiving), `COMPLETED` (waiting), `MATCHING`, `MATCHED` and `FAILED`.
- Matching allows 30 meters of error on each position. With the library's default of 10 meters, real streets produced
  loops that never happened.
- The result has the path, the OpenStreetMap street numbers, the distance and the share of positions within 30 meters of
  the path.
- Limits: 1000 positions per batch, 100 thousand per recording, 5 MB per file.

### iOS app

<img src="images/en/app.gif" width="300" alt="Recording app animation">

| Trips | Recording | Recorded trip | Vehicle |
|---|---|---|---|
| <img src="images/en/app-trips.jpg" width="200" alt="Trips"> | <img src="images/en/app-recording.jpg" width="200" alt="Recording"> | <img src="images/en/app-trip.jpg" width="200" alt="Recorded trip"> | <img src="images/en/app-vehicle.jpg" width="200" alt="Vehicle"> |

It lives in `ios/` ([how to use it](../ios/README.md)). It records the trip, keeps everything on the phone and exports the
project's JSON file. It records only when the person asks, goes on with the screen locked, asks for location only "while
using" and needs no internet to record. Trips stay out of the iCloud backup. The app sends nothing to the server by
itself.

## 10. Phases

The steps of each phase are in the [work plan](plan.md).

| Phase | Delivery |
|---|---|
| 1 | Compose, cached graph build, synchronous route with both solvers, access key and basic metrics |
| 2 | Database, asynchronous requests with backpressure (PostgreSQL queue, then Redis Streams), web interface, complete observability |
| 3 | Receiving recordings, simulator and map matching |
| 4 | Calibration, new graph versions and road restrictions |
| 5 | pgRouting solver with a separate database, compared against GraphHopper |
| 6 | iOS app that records and exports files |

## 11. Learned speeds without rebuilding the graph

We decided to apply the adjustments at computation time. The graph is not changed: for each adjusted piece, cost and time
are corrected while the route is computed. The other option was to build a new graph on every publication.

**How it works**

- A piece is the part of a street between two junctions, in one direction. It is identified by the OpenStreetMap way
  number and the coordinates of both ends.
- The speed of each passage comes from the estimated time at which the trip crossed both ends. Partial passages, those
  with more than 60 seconds without a reading or with an absurd speed, are ignored.
- The day has three bands, in Ceará time: morning rush (7 to 9 am), evening rush (5 to 7 pm) and the rest. A route
  request may give `departureTime`; without it, the moment of the computation counts.
- The **median** (the middle value) of the passages of each piece, vehicle and band is used. Pieces with fewer passages
  than the minimum (2 by default) stay as the map says. A piece with no rush-hour data uses the rest of the day's.
- The adjustment is limited to between 0.2 and 1.5 times the map speed.
- Each app instance checks every 10 seconds for a new version. A route being computed uses a single version.

| Call | What it does |
|---|---|
| `POST /api/v1/calibrations?minSamples=2` | Computes and publishes a new version; `422` if there is not enough data |
| `GET /api/v1/calibrations` | Lists the versions; the first one is in use |
| `DELETE /api/v1/calibrations/{version}` | Deletes a version |

Adjustments change the routes of everyone, not only of who published them.

**Cost.** Routes became somewhat slower on the Ceará map (median from 109 to 123 ms in the city and from 550 to 715 ms
from Fortaleza to Cariri), because the search has to allow for streets faster than the map. We still do without
GraphHopper's CH and LM shortcuts, which are computed from the speeds and would not agree with the adjustments.

Turning restrictions read from PostGIS are harder than speeds and are left for later.

## 12. Metrics and dashboards

A *metric* is a number measured over time. **p95** is the value that 95% of cases do not exceed: a p95 of 200 ms means 95
out of every 100 calls took at most 200 milliseconds.

| Group | What to measure |
|---|---|
| Reliability | Share of calls that succeed and fail; requests that failed, were repeated or abandoned; availability |
| Performance | Response time (p50, p95, p99) per call, solver and vehicle; time in queue; computation time; busy slots; `429` refusals |
| Usage | Calls per address, source and vehicle; points and kilometers per route |
| Data received | Positions accepted and refused; delay between recording and receiving; share snapped to roads |
| Map and calibration | Map age; time to build and load the graph; difference between predicted and real time |
| Resources | Processor, memory (including Java's memory cleanup), database connections, disk |

Metrics carry no coordinates and nothing that identifies people. Targets (the acceptable p95, for example) are set after
the first measurements.

### Automatic dashboards

![Grafana dashboard with requests, response times and computations](images/dashboard.jpg)

Grafana dashboards are project files, kept in git:

```text
infra/observability/grafana/
├── provisioning/     # tells Grafana where the data sources, dashboards and alerts are
└── dashboards/       # one JSON file per dashboard: today, api and jobs (queue and logs)
```

When Compose starts, Grafana loads everything by itself, with no clicks. To change a dashboard, edit it on screen, export
the JSON and commit it to git. A test checks that the metrics named in the dashboards exist.

## 13. Open points

- Who will be able to call the API: only you, or other people over the internet? Over the internet, HTTPS and perhaps user accounts are still missing.
- Size of the time-of-day bands and minimum samples per piece: decide with data in hand.
- Whether it is worth asking, in the future, for permission to use the company data.
