package br.com.sf.route.solver.haversine

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.solver.SolverProvider
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HaversineSolverTest {
	@Test
	fun `one degree of latitude is about 111 km, at the average car speed`() =
		runTest {
			val route = HaversineSolver().solve(RouteRequest(listOf(Coordinate(-4.0, -38.5), Coordinate(-3.0, -38.5)), Vehicle.CAR))

			assertEquals(111_195.0, route.distanceMeters, 10.0)
			assertEquals(route.distanceMeters / (40 / 3.6), route.durationSeconds, 0.001)
		}

	@Test
	fun `is discovered through the service loader`() {
		assertEquals(setOf("haversine"), SolverProvider.loadSolvers(emptyMap()).keys)
	}
}
