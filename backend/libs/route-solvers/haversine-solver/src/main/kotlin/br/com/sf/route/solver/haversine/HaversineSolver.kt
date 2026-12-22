package br.com.sf.route.solver.haversine

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Leg
import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.solver.Solver
import br.com.sf.route.core.solver.SolverProvider
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_METERS = 6_371_008.8

fun haversineMeters(
	from: Coordinate,
	to: Coordinate,
): Double {
	val latitude = Math.toRadians(to.latitude - from.latitude)
	val longitude = Math.toRadians(to.longitude - from.longitude)
	val a =
		sin(latitude / 2).pow(2) +
			cos(Math.toRadians(from.latitude)) * cos(Math.toRadians(to.latitude)) * sin(longitude / 2).pow(2)
	return 2 * EARTH_RADIUS_METERS * asin(sqrt(a))
}

/** Straight line over the Earth at a fixed average speed. Only a baseline to compare other solvers against. */
class HaversineSolver : Solver {
	override val name = "haversine"

	override val vehicles = Vehicle.entries.toSet()

	override suspend fun solve(request: RouteRequest): Route {
		val speed = averageSpeedKmh(request.vehicle) / 3.6
		val legs =
			request.points.zipWithNext { from, to ->
				val distance = haversineMeters(from, to)
				Leg(distance, distance / speed)
			}
		return Route(request.points, legs)
	}

	private fun averageSpeedKmh(vehicle: Vehicle) =
		when (vehicle) {
			Vehicle.CAR, Vehicle.MOTORCYCLE -> 40.0
			Vehicle.TRUCK -> 30.0
		}
}

class HaversineSolverProvider : SolverProvider {
	override fun create(settings: Map<String, String>) = HaversineSolver()
}
