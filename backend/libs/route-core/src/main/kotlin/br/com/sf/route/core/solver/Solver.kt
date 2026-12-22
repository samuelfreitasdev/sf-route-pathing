package br.com.sf.route.core.solver

import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle

/** One way of computing a route. Implementations must stop when the calling coroutine is cancelled. */
interface Solver {
	val name: String

	val vehicles: Set<Vehicle>

	/** Whether it can keep a route out of the areas of a request. */
	val avoidsAreas: Boolean get() = false

	suspend fun solve(request: RouteRequest): Route
}
