import random
import unittest
from datetime import datetime, timezone

from simulate import distance, drive, true_factor

PATH = [(-3.75, -38.54), (-3.75, -38.53), (-3.74, -38.53)]
START = datetime(2026, 1, 5, 15, 0, tzinfo=timezone.utc)


def trip(seed, noise=8.0):
    return drive(PATH, 10.0, START, 42, 5.0, noise, random.Random(seed))


class SimulatorTest(unittest.TestCase):
    def test_the_same_numbers_give_the_same_trip(self):
        self.assertEqual(trip(1), trip(1))
        self.assertNotEqual(trip(1)[0], trip(2)[0])

    def test_without_noise_it_starts_and_ends_where_the_path_does(self):
        readings, stretches = trip(1, noise=0.0)

        first, last = readings[0], readings[-1]
        self.assertEqual(PATH[0], (first["latitude"], first["longitude"]))
        self.assertEqual(PATH[-1], (last["latitude"], last["longitude"]))
        self.assertEqual(2, len(stretches))
        self.assertLess(readings[0]["time"], readings[-1]["time"])

    def test_the_hidden_speed_depends_on_the_world_and_the_stretch_only(self):
        a, b = PATH[0], PATH[1]

        self.assertEqual(true_factor(42, a, b), true_factor(42, a, b))
        self.assertNotEqual(true_factor(42, a, b), true_factor(43, a, b))
        self.assertTrue(0.45 <= true_factor(42, a, b) <= 1.1)

    def test_measures_in_meters(self):
        self.assertAlmostEqual(1113.2, distance((-3.75, -38.54), (-3.74, -38.54)), delta=1)


if __name__ == "__main__":
    unittest.main()
