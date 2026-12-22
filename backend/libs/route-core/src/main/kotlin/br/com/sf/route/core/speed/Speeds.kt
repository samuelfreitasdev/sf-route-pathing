package br.com.sf.route.core.speed

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Vehicle
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToLong

/**
 * A piece of street between two junctions, in the direction travelled. It is named by OpenStreetMap data, because the
 * numbers inside a graph may change when it is built again.
 */
data class RoadSegment(
	val wayId: Long,
	val from: Coordinate,
	val to: Coordinate,
) {
	companion object {
		/** The segment a shape goes over, with the ends rounded so that every reader names it the same. */
		fun of(
			wayId: Long,
			shape: List<Coordinate>,
		) = RoadSegment(wayId, shape.first().rounded(), shape.last().rounded())

		private fun Coordinate.rounded() = Coordinate((latitude * 1e6).roundToLong() / 1e6, (longitude * 1e6).roundToLong() / 1e6)
	}
}

/** Part of the day, since the same street is faster at some hours than at others. */
enum class SpeedBand {
	MORNING_RUSH,
	EVENING_RUSH,
	OTHER,
	;

	companion object {
		/** The hours of the region served. */
		val ZONE: ZoneId = ZoneId.of("America/Fortaleza")

		fun of(moment: Instant): SpeedBand =
			when (moment.atZone(ZONE).hour) {
				7, 8 -> MORNING_RUSH
				17, 18 -> EVENING_RUSH
				else -> OTHER
			}
	}
}

/** One passage of one recording over a whole segment. */
data class SpeedObservation(
	val segment: RoadSegment,
	val band: SpeedBand,
	val meters: Double,
	val seconds: Double,
) {
	val metersPerSecond: Double get() = meters / seconds
}

/** The speed learned for a segment, a vehicle and a part of the day. */
data class SegmentSpeed(
	val segment: RoadSegment,
	val vehicle: Vehicle,
	val band: SpeedBand,
	val metersPerSecond: Double,
	val samples: Int,
)

/** A published set of learned speeds. */
data class Calibration(
	val version: Int,
	val createdAt: Instant,
	val segments: Int,
	val observations: Int,
)
