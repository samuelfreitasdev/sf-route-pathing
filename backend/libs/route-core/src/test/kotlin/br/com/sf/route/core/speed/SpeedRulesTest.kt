package br.com.sf.route.core.speed

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.track.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

/** A straight street going east along the equator, in three segments of about 111 m. */
private val path =
	(0 until 3).map {
		val from = Coordinate(0.0, it * 0.001)
		val to = Coordinate(0.0, (it + 1) * 0.001)
		TravelledSegment(RoadSegment(1, from, to), listOf(from, to))
	}

private fun reading(
	sequence: Int,
	longitude: Double,
	seconds: Long,
) = TrackPoint(sequence, 0.0, longitude, Instant.EPOCH.plusSeconds(seconds))

class SpeedRulesTest {
	@Test
	fun `measures only the segments gone through from end to end`() {
		// starts in the middle of the first segment and stops in the middle of the third
		val seen = SpeedRules.observe(listOf(reading(0, 0.0005, 0), reading(1, 0.0015, 10), reading(2, 0.0025, 20)), path)

		assertEquals(listOf(path[1].segment), seen.map { it.segment })
		assertEquals(11.1, seen.single().metersPerSecond, 0.1)
	}

	@Test
	fun `says nothing about a stretch with a long silence`() {
		val seen = SpeedRules.observe(listOf(reading(0, 0.0, 0), reading(1, 0.003, 300)), path)

		assertTrue(seen.isEmpty())
	}

	@Test
	fun `takes the median and drops segments seen too few times`() {
		fun seen(
			segment: Int,
			seconds: Double,
		) = Vehicle.CAR to SpeedObservation(path[segment].segment, SpeedBand.OTHER, 100.0, seconds)

		val learned = SpeedRules.aggregate(listOf(seen(0, 10.0), seen(0, 11.0), seen(0, 100.0), seen(1, 10.0)), minSamples = 2)

		assertEquals(listOf(path[0].segment), learned.map { it.segment })
		assertEquals(100.0 / 11, learned.single().metersPerSecond, 0.001)
		assertEquals(3, learned.single().samples)
	}

	@Test
	fun `splits the day by the local hour`() {
		assertEquals(SpeedBand.MORNING_RUSH, SpeedBand.of(Instant.parse("2026-01-05T10:30:00Z")))
		assertEquals(SpeedBand.EVENING_RUSH, SpeedBand.of(Instant.parse("2026-01-05T20:00:00Z")))
		assertEquals(SpeedBand.OTHER, SpeedBand.of(Instant.parse("2026-01-05T07:00:00Z")))
	}
}
