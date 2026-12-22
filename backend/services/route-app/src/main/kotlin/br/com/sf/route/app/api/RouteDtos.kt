package br.com.sf.route.app.api

import br.com.sf.route.core.job.JobStatus
import br.com.sf.route.core.model.Area
import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Leg
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.model.VehicleSize
import br.com.sf.route.core.plan.RoutePlan
import java.time.Instant
import java.util.UUID

data class PointDto(
	val latitude: Double,
	val longitude: Double,
)

data class VehicleSizeDto(
	val heightMeters: Double? = null,
	val widthMeters: Double? = null,
	val weightTons: Double? = null,
) {
	fun toDomain() = VehicleSize(heightMeters, widthMeters, weightTons)
}

fun VehicleSize.toDto() = VehicleSizeDto(heightMeters, widthMeters, weightTons)

data class RouteRequestDto(
	val points: List<PointDto>,
	val vehicle: String,
	val solvers: List<String> = emptyList(),
	/** Regions to stay out of, each one a list of corners. */
	val avoid: List<List<PointDto>> = emptyList(),
	/** When the trip starts, to use the learned speeds of that hour. Without it, now. */
	val departureTime: Instant? = null,
	/** Measures of the vehicle; a truck without them is taken as a large one. */
	val size: VehicleSizeDto = VehicleSizeDto(),
) {
	fun toDomain(): RouteRequest {
		val vehicle =
			requireNotNull(Vehicle.entries.find { it.name.equals(vehicle, ignoreCase = true) }) {
				"vehicle must be one of ${Vehicle.entries.joinToString { it.name.lowercase() }}"
			}
		val areas = avoid.map { corners -> Area(corners.map { Coordinate(it.latitude, it.longitude) }) }
		return RouteRequest(points.map { Coordinate(it.latitude, it.longitude) }, vehicle, areas, departureTime, size.toDomain())
	}
}

/** GeoJSON: each position is longitude, then latitude. */
data class LineStringDto(
	val coordinates: List<List<Double>>,
) {
	val type = "LineString"
}

data class SolvedRouteDto(
	val id: UUID,
	val solver: String,
	val distanceMeters: Double,
	val durationSeconds: Double,
	val path: LineStringDto,
	val legs: List<Leg>,
	val vehicle: String,
	val points: List<PointDto>,
	val avoid: List<List<PointDto>>,
	val createdAt: Instant,
	val departureTime: Instant?,
	val size: VehicleSizeDto,
)

data class RoutesDto(
	val routes: List<SolvedRouteDto>,
)

fun RoutePlan.toDto() =
	SolvedRouteDto(
		id = id,
		solver = solver,
		distanceMeters = route.distanceMeters,
		durationSeconds = route.durationSeconds,
		path = LineStringDto(route.path.map { listOf(it.longitude, it.latitude) }),
		legs = route.legs,
		vehicle = request.vehicle.name.lowercase(),
		points = request.points.map { PointDto(it.latitude, it.longitude) },
		avoid = request.avoid.map { area -> area.corners.map { PointDto(it.latitude, it.longitude) } },
		createdAt = createdAt,
		departureTime = request.departureTime,
		size = request.size.toDto(),
	)

data class SolverDto(
	val name: String,
	val vehicles: List<String>,
	val avoidsAreas: Boolean,
)

data class RouteJobDto(
	val id: UUID,
	val status: JobStatus,
	val attempts: Int,
	val error: String?,
	val createdAt: Instant,
	val updatedAt: Instant,
	/** Filled when the job is DONE. */
	val routes: List<SolvedRouteDto>,
)
