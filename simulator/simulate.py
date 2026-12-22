"""Makes up GPS recordings along real streets, with "true" speeds that the rest of the system does not know.

The streets come from the running API. Speeds, noise and departure times come from two numbers: `--world`
fixes how fast each stretch really is, and `--seed` fixes the trips. The same numbers give the same files.
"""

import argparse
import hashlib
import json
import math
import os
import random
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timedelta, timezone

# Fortaleza: south, west, north, east
AREA = (-3.82, -38.58, -3.72, -38.47)
METERS_PER_DEGREE = 111_320.0
# the speed a factor of 1 stands for, in meters per second
BASE_SPEED = {"car": 12.0, "motorcycle": 13.0, "truck": 9.0}


def distance(a, b):
    """Meters between two (latitude, longitude) pairs close to each other."""
    north = (b[0] - a[0]) * METERS_PER_DEGREE
    east = (b[1] - a[1]) * METERS_PER_DEGREE * math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot(north, east)


def true_factor(world, a, b):
    """How fast a stretch really is, as a part of the base speed. The same for every trip of a world."""
    key = "%d|%.4f,%.4f" % (world, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
    number = int.from_bytes(hashlib.sha256(key.encode()).digest()[:4], "big") / 0xFFFFFFFF
    return 0.45 + 0.65 * number


def rush_factor(moment):
    """Slower in the morning and evening rush, in the local time of Ceará (three hours behind UTC)."""
    hour = (moment.hour - 3) % 24
    return 0.7 if hour in (7, 8, 17, 18) else 1.0


def drive(path, base_speed, start, world, interval, noise, rng):
    """Walks the path, reading the position every `interval` seconds. Returns the readings and the truth."""
    readings = []
    stretches = []
    elapsed = 0.0
    next_reading = 0.0

    def read(at, speed, moment):
        north = rng.gauss(0, noise) / METERS_PER_DEGREE
        east = rng.gauss(0, noise) / (METERS_PER_DEGREE * math.cos(math.radians(at[0])))
        readings.append({
            "sequence": len(readings),
            "time": moment.strftime("%Y-%m-%dT%H:%M:%SZ"),
            "latitude": round(at[0] + north, 6),
            "longitude": round(at[1] + east, 6),
            "speedMetersPerSecond": round(speed, 2),
            "accuracyMeters": round(max(noise, 1.0), 1),
        })

    speed = base_speed
    for a, b in zip(path, path[1:]):
        length = distance(a, b)
        if length == 0:
            continue
        speed = base_speed * true_factor(world, a, b) * rush_factor(start + timedelta(seconds=elapsed))
        seconds = length / speed
        while next_reading < elapsed + seconds:
            part = (next_reading - elapsed) / seconds
            at = (a[0] + (b[0] - a[0]) * part, a[1] + (b[1] - a[1]) * part)
            read(at, speed, start + timedelta(seconds=round(next_reading)))
            next_reading += interval
        stretches.append({"from": a, "to": b, "metersPerSecond": round(speed, 2)})
        elapsed += seconds
    read(path[-1], speed, start + timedelta(seconds=round(elapsed)))
    return readings, stretches


def call(api, key, path, body=None, content_type="application/json", method=None):
    headers = {"X-API-Key": key, "Content-Type": content_type}
    request = urllib.request.Request(api + path, data=body, headers=headers, method=method)
    for _ in range(30):
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                return json.load(response) if response.status != 204 else None
        except urllib.error.HTTPError as error:
            # the API limits how fast one caller may go
            if error.code != 429:
                raise
            time.sleep(0.5)
    raise SystemExit("the API stayed too busy")


def route_between(api, key, rng, vehicle, departure=None, attempts=20):
    south, west, north, east = AREA
    for _ in range(attempts):
        points = [
            {"latitude": rng.uniform(south, north), "longitude": rng.uniform(west, east)}
            for _ in range(2)
        ]
        request = {"points": points, "vehicle": vehicle, "solvers": ["graphhopper"]}
        if departure:
            request["departureTime"] = departure.strftime("%Y-%m-%dT%H:%M:%SZ")
        body = json.dumps(request).encode()
        try:
            return call(api, key, "/api/v1/routes", body)["routes"][0]
        except urllib.error.HTTPError as error:
            # a random point may fall in the sea or far from any street
            if error.code != 422:
                raise
    raise SystemExit("no route found after %d tries" % attempts)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--world", type=int, default=42)
    parser.add_argument("--trips", type=int, default=3)
    parser.add_argument("--vehicle", choices=("car", "motorcycle", "truck"), default="car")
    parser.add_argument("--interval", type=float, default=5.0, help="seconds between readings")
    parser.add_argument("--noise", type=float, default=8.0, help="typical position error, in meters")
    parser.add_argument("--api", default="http://localhost:8080")
    parser.add_argument("--out", default=os.path.join(os.path.dirname(__file__), "..", "data", "simulated"))
    parser.add_argument("--upload", action="store_true", help="also import the files into the system")
    args = parser.parse_args()
    key = os.environ.get("ROUTE_API_KEY")
    if not key:
        raise SystemExit("set ROUTE_API_KEY (make simulate does it for you)")

    rng = random.Random(args.seed)
    os.makedirs(args.out, exist_ok=True)
    truth = []
    for trip in range(1, args.trips + 1):
        route = route_between(args.api, key, rng, args.vehicle)
        path = [(lat, lng) for lng, lat in route["path"]["coordinates"]]
        start = datetime(2026, 1, 5, tzinfo=timezone.utc) + timedelta(days=trip, seconds=rng.randrange(86_400))
        readings, stretches = drive(path, BASE_SPEED[args.vehicle], start, args.world, args.interval, args.noise, rng)
        name = "trip-%d-%d" % (args.seed, trip)
        content = json.dumps({"version": 1, "points": readings}).encode()
        with open(os.path.join(args.out, name + ".json"), "wb") as file:
            file.write(content)
        truth.append({"trip": name, "stretches": stretches})
        print("%s: %d readings, %.1f km" % (name, len(readings), route["distanceMeters"] / 1000))
        if args.upload:
            query = urllib.parse.urlencode({"vehicle": args.vehicle, "name": name})
            call(args.api, key, "/api/v1/tracks/imports?" + query, content)
    with open(os.path.join(args.out, "truth-%d.json" % args.seed), "w") as file:
        json.dump({"world": args.world, "trips": truth}, file)
    print("files in " + os.path.abspath(args.out))


if __name__ == "__main__":
    main()
