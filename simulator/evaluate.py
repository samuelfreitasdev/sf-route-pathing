"""Says how far the predicted travel times are from the simulator's "true" speeds, on new random trips.

Run it before and after calibrating: the same numbers give the same trips, and none of them was recorded.
"""

import argparse
import os
import random
from datetime import datetime, timezone

from simulate import BASE_SPEED, distance, route_between, rush_factor, true_factor

# local time is three hours behind UTC
MOMENTS = {"calm": datetime(2026, 2, 2, 13, tzinfo=timezone.utc), "rush": datetime(2026, 2, 2, 10, 15, tzinfo=timezone.utc)}


def true_seconds(path, vehicle, moment, world):
    """How long the path really takes, all of it at the hour of departure."""
    rush = rush_factor(moment)
    return sum(
        distance(a, b) / (BASE_SPEED[vehicle] * true_factor(world, a, b) * rush)
        for a, b in zip(path, path[1:])
        if a != b
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--seed", type=int, default=999)
    parser.add_argument("--world", type=int, default=42)
    parser.add_argument("--trips", type=int, default=50)
    parser.add_argument("--vehicle", choices=("car", "motorcycle", "truck"), default="car")
    parser.add_argument("--api", default="http://localhost:8080")
    args = parser.parse_args()
    key = os.environ.get("ROUTE_API_KEY")
    if not key:
        raise SystemExit("set ROUTE_API_KEY (make evaluate does it for you)")

    for name, moment in MOMENTS.items():
        rng = random.Random(args.seed)
        errors, truths = [], []
        for _ in range(args.trips):
            route = route_between(args.api, key, rng, args.vehicle, moment)
            path = [(lat, lng) for lng, lat in route["path"]["coordinates"]]
            truth = true_seconds(path, args.vehicle, moment, args.world)
            errors.append(abs(route["durationSeconds"] - truth) / truth)
            truths.append(truth)
        print("%s: mean error %.1f%% on %d trips, mean true time %.0f s"
              % (name, 100 * sum(errors) / len(errors), len(errors), sum(truths) / len(truths)))


if __name__ == "__main__":
    main()
