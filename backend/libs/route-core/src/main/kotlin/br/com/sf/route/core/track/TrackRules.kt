package br.com.sf.route.core.track

import br.com.sf.route.core.model.Coordinate
import java.time.Duration
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_METERS = 6_371_000.0

/** 252 km/h: nothing that this system routes goes faster. */
private const val MAX_SPEED = 70.0
private const val MAX_ACCURACY_METERS = 100.0

/** A position this close to the matched path counts as on the road. */
private const val ON_ROAD_METERS = 30.0

object TrackRules {
	/** What can be told from a position alone. */
	fun check(point: TrackPoint): String? =
		when {
			point.latitude !in -90.0..90.0 || point.longitude !in -180.0..180.0 -> "position-out-of-range"
			(point.accuracyMeters ?: 0.0) > MAX_ACCURACY_METERS -> "low-accuracy"
			(point.speedMetersPerSecond ?: 0.0) !in 0.0..MAX_SPEED -> "impossible-speed"
			else -> null
		}

	/** Sequence numbers of positions that could only be reached from the previous good one by flying. */
	fun jumps(points: List<TrackPoint>): List<Int> {
		val jumps = mutableListOf<Int>()
		var last: TrackPoint? = null
		for (point in points) {
			val previous = last
			if (previous != null) {
				val seconds = Duration.between(previous.time, point.time).toMillis() / 1000.0
				val meters = distance(previous.latitude, previous.longitude, point.latitude, point.longitude)
				// a little slack, so two readings within the same second are not a jump
				if (seconds < 0 || meters > MAX_SPEED * (seconds + 1)) {
					jumps += point.sequence
					continue
				}
			}
			last = point
		}
		return jumps
	}

	fun distance(
		latitude1: Double,
		longitude1: Double,
		latitude2: Double,
		longitude2: Double,
	): Double {
		val phi1 = Math.toRadians(latitude1)
		val phi2 = Math.toRadians(latitude2)
		val dPhi = sin((phi2 - phi1) / 2)
		val dLambda = sin(Math.toRadians(longitude2 - longitude1) / 2)
		return 2 * EARTH_RADIUS_METERS * asin(sqrt(dPhi * dPhi + cos(phi1) * cos(phi2) * dLambda * dLambda))
	}

	fun onRoadShare(
		points: List<TrackPoint>,
		path: List<Coordinate>,
	): Double {
		if (points.isEmpty() || path.size < 2) return 0.0
		val near = points.count { point -> path.zipWithNext().any { (a, b) -> toSegment(point, a, b) <= ON_ROAD_METERS } }
		return near.toDouble() / points.size
	}

	// flat approximation around the position, good for tens of meters
	private fun toSegment(
		point: TrackPoint,
		a: Coordinate,
		b: Coordinate,
	): Double {
		val metersPerDegree = Math.toRadians(1.0) * EARTH_RADIUS_METERS
		val east = metersPerDegree * cos(Math.toRadians(point.latitude))
		val ax = (a.longitude - point.longitude) * east
		val ay = (a.latitude - point.latitude) * metersPerDegree
		val dx = (b.longitude - a.longitude) * east
		val dy = (b.latitude - a.latitude) * metersPerDegree
		val length = dx * dx + dy * dy
		val t = if (length == 0.0) 0.0 else (-(ax * dx + ay * dy) / length).coerceIn(0.0, 1.0)
		return hypot(ax + t * dx, ay + t * dy)
	}
}
