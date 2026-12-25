[Português](README.pt-BR.md)

# sf-route-pathing

[![CI](https://github.com/samuelfreitasdev/sf-route-pathing/actions/workflows/ci.yml/badge.svg)](https://github.com/samuelfreitasdev/sf-route-pathing/actions/workflows/ci.yml)

Computes the path, the time and the distance between points on Earth, using several solvers (ways of computing), and
shows the path on a map. It starts with the state of Ceará, Brazil, for cars, motorcycles and trucks.

**Status:** phases 1 to 6 work with the real Ceará map on one machine: web interface, API (direct and background
requests), route history, access key, metrics, logs and traces. Learning speeds from GPS recordings has only been measured
with simulated trips. The [iPhone app](ios/README.md) has only been tested on the simulator.

- [System design](docs/architecture.md)
- [Work plan](docs/plan.md)
- [Ideas waiting for a decision](docs/ideas.md)

## The system at work

Marking stops, calculating, comparing two solvers and switching from car to truck (which takes other streets):

![Animation: stops marked on the map, route calculated, then the truck route](docs/images/en/route.gif)

Going around a zone to avoid:

![Animation: the route changes to go around the zone marked in red](docs/images/en/zones.gif)

The three themes:

![Animation: the same map in the Neon, Light and Road themes](docs/images/en/themes.gif)

The iPhone recording app:

<img src="docs/images/en/app.gif" width="300" alt="App animation: trip list, recording, recorded trip and vehicle">

| Trips | Recording | Recorded trip | Vehicle |
|---|---|---|---|
| <img src="docs/images/en/app-trips.jpg" width="200" alt="Trips"> | <img src="docs/images/en/app-recording.jpg" width="200" alt="Recording"> | <img src="docs/images/en/app-trip.jpg" width="200" alt="Recorded trip"> | <img src="docs/images/en/app-vehicle.jpg" width="200" alt="Vehicle"> |

The pictures use made-up data only: trips from the simulator and simulated positions on the test iPhone.

## Running

You need [Docker](https://docs.docker.com/get-docker/) (runs programs in isolated boxes, called containers), `make`
(runs the commands below) and [mise](https://mise.jdx.dev) (installs the Java tools). To change the web interface you
also need [Node.js](https://nodejs.org) 24 or newer.

Create the local settings, with random passwords and keys, in a file called `.env`:

```bash
make setup
```

Start everything. The first time it downloads the map (about 450 MB) and builds the graph (the map turned into a
network of streets), which takes a few minutes:

```bash
make up-all
```

Open <http://localhost:8080>. The page asks for the access key once: it is in the `.env` file, after `local:` in
`ROUTE_API_KEYS`. Click on the map to add stops, or use one of the examples.

**Themes:** the list at the top of the panel switches the look between Neon, Light and Road. Road uses sober colors and
shows the result as an itinerary, with the expected time at each stop for someone leaving when the route was computed.

**GPS recordings:** in the "Recordings" tab, import a GPX file (the format most tracking apps export) or the project's
JSON. The system finds which streets the trip went through and shows the readings over the path. With no recordings of
your own, the [simulator](simulator/README.md) makes some up: `make simulate`.

**Learned speeds:** in the same tab, "Learn from recordings" computes the speed of each piece of street already travelled
and uses it in routes from then on; "Undo" goes back. A piece needs at least two passages. In the "Plan" tab, the
"Departure" field picks the hour, which changes the result in rush hours.

**Zones to avoid:** in "Draw a zone to avoid", mark on the map the corners of a region (a *geofence*, or virtual fence)
and click the first corner to close it. The route is computed again without going through it. Zones are kept in the
browser and can be switched off or deleted.

| Address | What it is |
|---|---|
| <http://localhost:8080> | The web interface and the API |
| <http://localhost:3000> | Grafana, the dashboards (user `admin`, password in `.env`) |
| <http://localhost:9090> | Prometheus, which collects the numbers and checks the alerts |

**Load tests:** `make perf` measures how much the system takes and whether anything is lost when it goes down, on a
separate copy ([what is tested](backend/tests/route-performance/README.md)).

**Two solvers side by side:** `make up-pgrouting` starts everything plus the pgRouting solver, which computes inside a
database. Tick both under the solvers to compare, or run `make compare`.

`make up` starts without the dashboards, `make up-redis` uses Redis Streams as the waiting line of background requests,
and `make down` stops everything keeping the data. `make help` lists all commands.

Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors.

## Contributing and license

See [how to contribute](CONTRIBUTING.md), the [code of conduct](CODE_OF_CONDUCT.md) and the
[security policy](SECURITY.md). The code is under the [Apache License 2.0](LICENSE); [NOTICE](NOTICE) covers the map data
and pictures.
