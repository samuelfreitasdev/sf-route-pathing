package br.com.sf.route.solver.graphhopper

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.speed.SpeedBand
import br.com.sf.route.core.speed.SpeedRules
import br.com.sf.route.core.track.TrackPoint
import br.com.sf.route.core.track.TrackRules
import br.com.sf.route.graph.GridMap
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

/** 10:00 in Ceará, outside the rush hours. */
private val CALM = Instant.parse("2026-01-05T13:00:00Z")
private val RUSH = Instant.parse("2026-01-05T10:00:00Z")

class LearnedSpeedsTest {
	private fun junction(number: Int) = GridMap.coordinate(number).let { (lat, lng) -> Coordinate(lat, lng) }

	private fun request(
		from: Int,
		to: Int,
		departure: Instant = CALM,
	) = RouteRequest(listOf(junction(from), junction(to)), Vehicle.CAR, departureTime = departure)

	/** A reading every second, driving the route at a steady speed. */
	private fun drive(
		route: Route,
		metersPerSecond: Double,
		start: Instant,
	): List<TrackPoint> {
		val positions = mutableListOf<Coordinate>()
		var left = 0.0
		for ((a, b) in route.path.zipWithNext()) {
			val length = TrackRules.distance(a.latitude, a.longitude, b.latitude, b.longitude)
			while (left < length) {
				val part = left / length
				positions += Coordinate(a.latitude + (b.latitude - a.latitude) * part, a.longitude + (b.longitude - a.longitude) * part)
				left += metersPerSecond
			}
			left -= length
		}
		positions += route.path.last()
		return positions.mapIndexed { i, p -> TrackPoint(i, p.latitude, p.longitude, start.plusSeconds(i.toLong())) }
	}

	@Test
	fun `learns the speed driven and then predicts the trip with it`(
		@TempDir directory: File,
	) = runBlocking {
		GraphHopperSolver(GridMap.build(directory), 5.seconds, threads = 1).use { solver ->
			val before = solver.solve(request(1, 3))
			val match = solver.match(drive(before, 4.0, CALM), Vehicle.CAR)

			assertTrue(match.speeds.isNotEmpty())
			match.speeds.forEach { assertEquals(4.0, it.metersPerSecond, 0.4) }

			val learned = SpeedRules.aggregate(match.speeds.map { Vehicle.CAR to it }, minSamples = 1)
			assertEquals(learned.size, solver.useSpeeds(1, learned))
			val after = solver.solve(request(1, 3))

			assertEquals(after.distanceMeters / 4.0, after.durationSeconds, after.durationSeconds * 0.15)
			assertTrue(after.graphKey!!.endsWith("+v1"))
		}
	}

	@Test
	fun `applies a speed only to its own part of the day and direction`(
		@TempDir directory: File,
	) = runBlocking {
		GraphHopperSolver(GridMap.build(directory), 5.seconds, threads = 1).use { solver ->
			val calm = solver.solve(request(1, 3))
			val back = solver.solve(request(3, 1))
			val match = solver.match(drive(calm, 3.0, RUSH), Vehicle.CAR)
			assertTrue(match.speeds.all { it.band == SpeedBand.MORNING_RUSH })

			solver.useSpeeds(1, SpeedRules.aggregate(match.speeds.map { Vehicle.CAR to it }, minSamples = 1))

			assertEquals(calm.durationSeconds, solver.solve(request(1, 3)).durationSeconds, 0.5)
			assertEquals(back.durationSeconds, solver.solve(request(3, 1, RUSH)).durationSeconds, 0.5)
			assertTrue(solver.solve(request(1, 3, RUSH)).durationSeconds > calm.durationSeconds * 1.5)
		}
	}

	@Test
	fun `uses the speed of the rest of the day in a rush hour never measured`(
		@TempDir directory: File,
	) = runBlocking {
		GraphHopperSolver(GridMap.build(directory), 5.seconds, threads = 1).use { solver ->
			val before = solver.solve(request(1, 3))
			val match = solver.match(drive(before, 4.0, CALM), Vehicle.CAR)
			solver.useSpeeds(1, SpeedRules.aggregate(match.speeds.map { Vehicle.CAR to it }, minSamples = 1))

			assertEquals(solver.solve(request(1, 3)).durationSeconds, solver.solve(request(1, 3, RUSH)).durationSeconds, 0.5)
		}
	}

	@Test
	fun `leaves a slow street for another, and comes back when the speeds are removed`(
		@TempDir directory: File,
	) = runBlocking {
		GraphHopperSolver(GridMap.build(directory), 5.seconds, threads = 1).use { solver ->
			val direct = solver.solve(request(1, 3))
			val match = solver.match(drive(direct, 1.0, CALM), Vehicle.CAR)
			solver.useSpeeds(1, SpeedRules.aggregate(match.speeds.map { Vehicle.CAR to it }, minSamples = 1))

			assertTrue(solver.solve(request(1, 3)).distanceMeters > direct.distanceMeters * 1.2)

			solver.useSpeeds(2, emptyList())
			assertEquals(direct.path, solver.solve(request(1, 3)).path)
		}
	}
}
