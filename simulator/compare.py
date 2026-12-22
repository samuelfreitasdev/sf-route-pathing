"""Compares the answers and response times of two solvers on the same requests."""

import argparse
import json
import os
import random
import statistics
import time
import urllib.error

from simulate import AREA, call, distance

# long trips across the state, from Fortaleza
FORTALEZA = (-3.7319, -38.5267)
CITIES = {
    "Cariri": (-7.2306, -39.3153),
    "Sobral": (-3.6880, -40.3480),
    "Quixada": (-4.9708, -39.0153),
    "Aracati": (-4.5611, -37.7689),
}


def ask(api, key, solver, points, vehicle):
    body = json.dumps({
        "points": [{"latitude": lat, "longitude": lng} for lat, lng in points],
        "vehicle": vehicle,
        "solvers": [solver],
        "departureTime": "2026-02-02T13:00:00Z",
    }).encode()
    start = time.perf_counter()
    route = call(api, key, "/api/v1/routes", body)["routes"][0]
    return route, (time.perf_counter() - start) * 1000


def overlap(path, other, near=30.0):
    """Part of the points of a path that lie close to the other one, from 0 to 1."""
    cells = {}
    for a, b in zip(other, other[1:]):
        steps = max(1, int(distance(a, b) / 15))
        for i in range(steps + 1):
            at = (a[0] + (b[0] - a[0]) * i / steps, a[1] + (b[1] - a[1]) * i / steps)
            cells.setdefault((int(at[0] * 2000), int(at[1] * 2000)), []).append(at)

    def close(point):
        row, column = int(point[0] * 2000), int(point[1] * 2000)
        return any(
            distance(point, found) <= near
            for dy in (-1, 0, 1)
            for dx in (-1, 0, 1)
            for found in cells.get((row + dy, column + dx), ())
        )

    return sum(close(p) for p in path) / len(path)


def measure(api, key, solvers, points, vehicle):
    first, first_ms = ask(api, key, solvers[0], points, vehicle)
    second, second_ms = ask(api, key, solvers[1], points, vehicle)
    paths = [[(lat, lng) for lng, lat in route["path"]["coordinates"]] for route in (first, second)]
    return {
        "first_ms": first_ms,
        "second_ms": second_ms,
        "distance": 100 * (second["distanceMeters"] / first["distanceMeters"] - 1),
        "duration": 100 * (second["durationSeconds"] / first["durationSeconds"] - 1),
        "overlap": overlap(paths[1], paths[0]),
    }


def report(name, rows):
    def median(column):
        return statistics.median(row[column] for row in rows)

    print("%-24s %2d trips | time %5.0f ms vs %5.0f ms | distance %+.1f%% | duration %+.1f%% | same streets %.0f%%"
          % (name, len(rows), median("first_ms"), median("second_ms"), median("distance"), median("duration"),
             100 * median("overlap")))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--seed", type=int, default=7)
    parser.add_argument("--trips", type=int, default=20)
    parser.add_argument("--api", default="http://localhost:8080")
    parser.add_argument("--solvers", nargs=2, default=["graphhopper", "pgrouting"])
    args = parser.parse_args()
    key = os.environ.get("ROUTE_API_KEY")
    if not key:
        raise SystemExit("set ROUTE_API_KEY (make compare does it for you)")

    print("%s vs %s (differences are of the second over the first, medians)" % tuple(args.solvers))
    south, west, north, east = AREA
    for vehicle in ("car", "motorcycle", "truck"):
        rng = random.Random(args.seed)
        rows = []
        while len(rows) < args.trips:
            points = [(rng.uniform(south, north), rng.uniform(west, east)) for _ in range(2)]
            try:
                rows.append(measure(args.api, key, args.solvers, points, vehicle))
            except urllib.error.HTTPError as error:
                # a random point may fall in the sea or far from any street
                if error.code != 422:
                    raise
        report("city, " + vehicle, rows)
    for name, city in CITIES.items():
        report("Fortaleza - " + name, [measure(args.api, key, args.solvers, [FORTALEZA, city], "car")])


if __name__ == "__main__":
    main()
