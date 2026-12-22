[Português](README.pt-BR.md)

# Trip simulator

Makes up GPS recordings along real streets of Fortaleza, to test the system without anybody's data. Each stretch of
street gets a "true" speed that the rest of the system does not know. The speed of a stretch is the same in every trip,
and lower in rush hours, so we can check whether the system finds it from the recordings.

It needs [Python](https://www.python.org) 3.9 or newer and nothing else. With the system running:

```bash
make simulate SEED=1 TRIPS=3
```

- `SEED` picks the trips: the same number gives the same files, as long as the map is the same.
- Files go to `data/simulated/`, which stays out of git, and are imported into the system.
- `truth-<SEED>.json` keeps the true speeds.
- `python3 simulator/simulate.py --help` shows the other options (vehicle, time between readings, position error).

To measure the prediction error on new trips, before and after "Learn from recordings":

```bash
make evaluate TRIPS=50
```

It asks for random routes, outside and inside rush hours, and compares the predicted time with the "true" time of the
same path.

The route requests the simulator makes show up in the history, because it uses the same key as you.
