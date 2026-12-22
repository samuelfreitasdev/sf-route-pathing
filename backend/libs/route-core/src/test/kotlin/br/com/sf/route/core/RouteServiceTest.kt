package br.com.sf.route.core

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Leg
import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.solver.OverloadedException
import br.com.sf.route.core.solver.Solver
import br.com.sf.route.core.solver.UnknownSolverException
import br.com.sf.route.core.solver.UnsupportedVehicleException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.time.Duration.Companion.seconds

private class FakeSolver(
	override val name: String = "fake",
	override val vehicles: Set<Vehicle> = setOf(Vehicle.CAR),
	private val gate: CompletableDeferred<Unit>? = null,
) : Solver {
	override suspend fun solve(request: RouteRequest): Route {
		gate?.await()
		return Route(request.points, listOf(Leg(10.0, 2.0), Leg(5.0, 1.0)))
	}
}

class RouteServiceTest {
	private val request = RouteRequest(listOf(Coordinate(-3.7, -38.5), Coordinate(-3.8, -38.6)), Vehicle.CAR)

	private fun service(
		solver: Solver = FakeSolver(),
		limiter: ComputationLimiter = ComputationLimiter(1, 1, 1.seconds),
	) = RouteService(mapOf(solver.name to solver), solver.name, limiter)

	@Test
	fun `uses the default solver and adds up the legs`() =
		runTest {
			val solved = service().calculate(request).single()

			assertEquals("fake", solved.solver)
			assertEquals(15.0, solved.route.distanceMeters)
			assertEquals(3.0, solved.route.durationSeconds)
		}

	@Test
	fun `refuses an unknown solver and an unsupported vehicle`() =
		runTest {
			assertThrows<UnknownSolverException> { service().calculate(request, listOf("nope")) }
			assertThrows<UnsupportedVehicleException> { service().calculate(request.copy(vehicle = Vehicle.TRUCK)) }
		}

	@Test
	fun `refuses a request that finds no free slot in time, and frees slots of cancelled ones`() =
		runTest {
			val limiter = ComputationLimiter(1, 1, 1.seconds)
			val busy = service(FakeSolver(gate = CompletableDeferred()), limiter)
			val running = launch { busy.calculate(request) }
			runCurrent()

			val waiting = async { runCatching { service(limiter = limiter).calculate(request) } }
			assertEquals(true, waiting.await().exceptionOrNull() is OverloadedException)

			running.cancelAndJoin()
			assertEquals(0, limiter.active)
		}
}
