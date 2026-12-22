package br.com.sf.route.core

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.track.TrackPoint
import br.com.sf.route.core.track.TrackRules
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant

class TrackRulesTest {
	private val start = Instant.parse("2026-01-01T12:00:00Z")

	private fun point(
		sequence: Int,
		latitude: Double,
		seconds: Long = sequence * 10L,
		accuracy: Double? = null,
	) = TrackPoint(sequence, latitude, -38.5, start.plusSeconds(seconds), accuracyMeters = accuracy)

	@Test
	fun `refuses positions that cannot be right on their own`() {
		assertEquals("position-out-of-range", TrackRules.check(point(1, 95.0)))
		assertEquals("low-accuracy", TrackRules.check(point(1, -3.7, accuracy = 500.0)))
		assertEquals(null, TrackRules.check(point(1, -3.7, accuracy = 8.0)))
	}

	@Test
	fun `finds a jump and keeps comparing with the last good position`() {
		val points = listOf(point(1, -3.700), point(2, -3.701), point(3, -3.900), point(4, -3.702))

		assertEquals(listOf(3), TrackRules.jumps(points))
	}

	@Test
	fun `tells how much of a recording lies on a path`() {
		val path = listOf(Coordinate(-3.70, -38.5), Coordinate(-3.71, -38.5))

		assertEquals(0.5, TrackRules.onRoadShare(listOf(point(1, -3.705), point(2, -3.72)), path))
	}
}
