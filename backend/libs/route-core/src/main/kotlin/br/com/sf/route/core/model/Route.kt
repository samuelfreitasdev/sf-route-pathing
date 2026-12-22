package br.com.sf.route.core.model

import java.time.Instant

enum class Vehicle {
	CAR,
	MOTORCYCLE,
	TRUCK,
}

/** Height, width and weight of a vehicle, which decide the streets it may use. Null means not informed. */
data class VehicleSize(
	val heightMeters: Double? = null,
	val widthMeters: Double? = null,
	val weightTons: Double? = null,
) {
	init {
		require(heightMeters == null || heightMeters in 0.5..6.0) { "the height must be from 0.5 to 6 meters" }
		require(widthMeters == null || widthMeters in 0.5..5.0) { "the width must be from 0.5 to 5 meters" }
		require(weightTons == null || weightTons in 0.1..100.0) { "the weight must be from 0.1 to 100 tons" }
	}

	/** Fills what was not informed with a large truck's measures. Other vehicles have no usual limits. */
	fun completedFor(vehicle: Vehicle): VehicleSize =
		if (vehicle != Vehicle.TRUCK) {
			this
		} else {
			VehicleSize(heightMeters ?: TRUCK_HEIGHT, widthMeters ?: TRUCK_WIDTH, weightTons ?: TRUCK_WEIGHT)
		}

	private companion object {
		const val TRUCK_HEIGHT = 4.0
		const val TRUCK_WIDTH = 3.0
		const val TRUCK_WEIGHT = 18.0
	}
}

/** A region drawn on the map, as the corners of a polygon. It closes itself: do not repeat the first corner. */
data class Area(
	val corners: List<Coordinate>,
) {
	init {
		require(corners.size in MIN_CORNERS..MAX_CORNERS) { "an area needs from $MIN_CORNERS to $MAX_CORNERS corners" }
	}

	companion object {
		const val MIN_CORNERS = 3
		const val MAX_CORNERS = 50
	}
}

data class RouteRequest(
	val points: List<Coordinate>,
	val vehicle: Vehicle,
	/** Regions the route must not go through. */
	val avoid: List<Area> = emptyList(),
	/** When the trip starts, which picks the learned speeds of that part of the day. Null means now. */
	val departureTime: Instant? = null,
	val size: VehicleSize = VehicleSize(),
) {
	init {
		require(points.size >= 2) { "a route needs at least two points" }
		require(avoid.size <= MAX_AREAS) { "at most $MAX_AREAS areas to avoid" }
	}

	companion object {
		const val MAX_AREAS = 10
	}
}

data class Leg(
	val distanceMeters: Double,
	val durationSeconds: Double,
)

data class Route(
	val path: List<Coordinate>,
	val legs: List<Leg>,
	/** Which map the answer came from, when the solver uses one. */
	val graphKey: String? = null,
) {
	val distanceMeters: Double get() = legs.sumOf { it.distanceMeters }
	val durationSeconds: Double get() = legs.sumOf { it.durationSeconds }
}
