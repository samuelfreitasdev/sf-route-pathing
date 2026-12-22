[Português](plan.pt-BR.md)

# sf-route-pathing: work plan

Details the phases of the [system design](architecture.md), where the terms used here are explained. A step is only
finished when what is under "Done when" works.

## Phase 1: first route in Ceará

Status: done, and run in Docker with the Ceará map.

| Step | What to do | Done when |
|---|---|---|
| 1.1 | Create the project: git (version control), Gradle (build), monorepo folders, modules, formatting and `CLAUDE.md` (guide for the assistant) | The project compiles and tests run |
| 1.2 | Core: route models and the `Solver` interface | Tests with a fake solver pass |
| 1.3 | Straight-line solver | Returns distance and time between the points |
| 1.4 | Map script: download, cut out Ceará, build the graph and cache it | A second run exits without building again |
| 1.5 | GraphHopper solver for car, motorcycle and truck, with cancellation and a maximum time | A route in Fortaleza follows the streets, and a cancelled computation stops |
| 1.6 | `POST /api/v1/routes`, standard errors and a load limit | Returns the route, or `429` (try again later) when full |
| 1.7 | Access key (`X-API-Key`) | Without a valid key, the response is `401` |
| 1.8 | Docker Compose with `sf-maps` and the app | One command starts everything |
| 1.9 | Basic metrics, Prometheus and Grafana with a dashboard in git | The dashboard shows response time, errors and graph memory |

## Phase 2: complete use

Status: done. Picking up an abandoned job is proven by an automated test, not by killing the running program. The
Grafana dashboards were checked through the data they query, not yet seen on screen.

| Step | What to do | Done when |
|---|---|---|
| 2.1 | PostgreSQL with PostGIS and storage of planned routes | A computed route can be looked up later |
| 2.2 | Asynchronous requests with the queue in PostgreSQL | A full queue refuses requests, and a crashed worker does not lose its own |
| 2.3 | The same queue in Redis Streams | The same queue tests pass on both |
| 2.4 | Vue interface with the map | The path shows with time and distance |
| 2.5 | Complete observability: Loki, Tempo, Alloy, queue metrics and alerts | Queue, logs and traces show in Grafana |

Added on request, after phase 2: zones to avoid (design section 6) and a new look for the interface.

## Phase 3: GPS recordings

Status: steps 3.1 to 3.3 done. Step 3.4 needs you to record trips with an app that exports GPX and import them in the
"Recordings" tab.

| Step | What to do | Done when |
|---|---|---|
| 3.1 | File import (GPX and our own JSON) and batch sending | Importing the same file twice does not duplicate positions |
| 3.2 | Simulator with hidden "true" speeds | It produces repeatable tracks |
| 3.3 | Snap positions to roads | A simulated track returns to the streets it came from |
| 3.4 | Record real tracks on a phone | Your recordings are received and snapped |

## Phase 4: improving the map

Status: done with simulator data; still to be measured with real recordings. In 4.2 we chose to adjust in memory (section
11 of the design). In 4.4 the restrictions come from OpenStreetMap through each vehicle's profile and are tested on the
made-up map; how much the Ceará map says about height and weight has not been measured.

| Step | What to do | Done when |
|---|---|---|
| 4.1 | Compute speeds per road piece and time of day | Calibration recovers the simulator's speeds |
| 4.2 | Prototype adjusting without rebuilding the graph (section 11 of the design) | Measurements exist to choose between adjusting in memory and rebuilding |
| 4.3 | Publish the adjustments to GraphHopper | The error drops on trips not used in the computation |
| 4.4 | Road restrictions, including truck ones | A restricted road is avoided |

## Phase 5: pgRouting solver

Status: done. In 5.1 the tables come from the GraphHopper graph, not from `osm2pgrouting` (section 6 of the design). In
5.5 both solvers gave the same path for 64 requests; pgRouting took 2 to 9 times longer.

| Step | What to do | Done when |
|---|---|---|
| 5.1 | `routing-db` service and import of Ceará by `sf-maps` | Street tables are created with one command |
| 5.2 | `pgrouting-solver` for car | A route in Fortaleza follows the streets and respects one-way streets |
| 5.3 | Motorcycle, truck and forbidden turns | Each vehicle has its own costs and filters |
| 5.4 | Copy calibrated speeds from `db` to `routing-db` | A change applies to the next query |
| 5.5 | Compare with GraphHopper | There are numbers for response time and differences between routes |

Phase 5 depends on phase 1. Step 5.4 also depends on phase 4. It can be moved earlier.

## Phase 6: iOS app

Status: done and tested on the iPhone simulator, with a made-up drive: 76 positions recorded, exported and imported
through the web interface. Still to be used on a real iPhone, on the road.

| Step | What to do | Done when |
|---|---|---|
| 6.1 | Record a track on the phone | The track shows in the app |
| 6.2 | Export the track as a file | The file is imported with no positions lost |
| 6.3 | Import the file through the web interface | The phone's track shows on the map |

Phase 6 depends on step 3.1.

## Risks to settle early

- **Graph memory:** measure in step 1.4.
- **Adjusting without rebuilding:** in step 1.5, keep the OpenStreetMap way number in the graph, so its format does not change later.
- **Truck:** in step 1.5, check how much OpenStreetMap says about height and weight in Ceará.
