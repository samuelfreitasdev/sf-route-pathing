package br.com.sf.route.solver.graphhopper

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.track.TrackPoint
import br.com.sf.route.graph.GridMap
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

class MapMatchingTest {
	@Test
	fun `brings noisy positions back to the streets they were taken from`(
		@TempDir directory: File,
	) = runBlocking {
		GraphHopperSolver(GridMap.build(directory), 5.seconds, threads = 1).use { solver ->
			val junctions = listOf(1, 3, 9).map { GridMap.coordinate(it).let { (lat, lng) -> Coordinate(lat, lng) } }
			val route = solver.solve(RouteRequest(junctions, Vehicle.CAR))
			// a reading every ~100 m, up to ~8 m off to one side and the other
			val positions =
				route.path.zipWithNext().flatMap { (a, b) ->
					(0 until 10).map { i ->
						Coordinate(a.latitude + (b.latitude - a.latitude) * i / 10, a.longitude + (b.longitude - a.longitude) * i / 10)
					}
				}
			val points =
				(positions + route.path.last()).mapIndexed { i, p ->
					val noise = if (i % 2 == 0) 0.00007 else -0.00007
					TrackPoint(i, p.latitude + noise, p.longitude + noise, Instant.EPOCH.plusSeconds(i * 10L))
				}

			val match = solver.match(points, Vehicle.CAR)

			assertEquals(route.distanceMeters, match.distanceMeters, 150.0)
			assertTrue(match.onRoadShare > 0.95) { "on road: ${match.onRoadShare}" }
			assertTrue(match.wayIds.isNotEmpty() && match.wayIds.all { it >= 101 }) { "ways: ${match.wayIds}" }
		}
	}
}
