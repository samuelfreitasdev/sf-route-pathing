package br.com.sf.route.core

import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.solver.AvoidNotSupportedException
import br.com.sf.route.core.solver.Solver
import br.com.sf.route.core.solver.UnknownSolverException
import br.com.sf.route.core.solver.UnsupportedVehicleException

data class SolvedRoute(
	val solver: String,
	val route: Route,
)

/** Told about every computation, so the application can measure it without the domain knowing how. */
fun interface SolveListener {
	fun solved(
		solver: String,
		vehicle: Vehicle,
		nanos: Long,
		failure: Throwable?,
	)
}

class RouteService(
	val solvers: Map<String, Solver>,
	private val defaultSolver: String,
	private val limiter: ComputationLimiter,
	private val listener: SolveListener = SolveListener { _, _, _, _ -> },
) {
	suspend fun calculate(
		request: RouteRequest,
		solverNames: List<String> = emptyList(),
	): List<SolvedRoute> {
		val chosen = solversFor(request, solverNames)
		return limiter.run { chosen.map { SolvedRoute(it.name, measure(it, request)) } }
	}

	/** The solvers that will answer, refusing the request when one of them cannot honor all of it. */
	fun solversFor(
		request: RouteRequest,
		solverNames: List<String>,
	): List<Solver> = solverNames.distinct().ifEmpty { listOf(defaultSolver) }.map { solverFor(it, request) }

	private fun solverFor(
		name: String,
		request: RouteRequest,
	): Solver {
		val vehicle = request.vehicle
		val solver = solvers[name] ?: throw UnknownSolverException(name)
		if (vehicle !in solver.vehicles) throw UnsupportedVehicleException(name, vehicle.name)
		if (request.avoid.isNotEmpty() && !solver.avoidsAreas) throw AvoidNotSupportedException(name)
		return solver
	}

	private suspend fun measure(
		solver: Solver,
		request: RouteRequest,
	): Route {
		val start = System.nanoTime()
		var failure: Throwable? = null
		try {
			return solver.solve(request)
		} catch (e: Throwable) {
			failure = e
			throw e
		} finally {
			listener.solved(solver.name, request.vehicle, System.nanoTime() - start, failure)
		}
	}
}
