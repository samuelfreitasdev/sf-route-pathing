package br.com.sf.route.core.track

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.model.VehicleSize
import br.com.sf.route.core.speed.SpeedObservation
import java.time.Instant
import java.util.UUID

/** One position of a recording, as it arrived. It is validated by [TrackRules], not here. */
data class TrackPoint(
	/** Order inside the recording. Sending the same number again changes nothing. */
	val sequence: Int,
	val latitude: Double,
	val longitude: Double,
	val time: Instant,
	val speedMetersPerSecond: Double? = null,
	val accuracyMeters: Double? = null,
	/** Why the position is not used, or null when it is. */
	val rejected: String? = null,
)

enum class TrackStatus {
	/** Still receiving positions. */
	OPEN,

	/** Complete, waiting to be put on the roads. */
	COMPLETED,
	MATCHING,
	MATCHED,
	FAILED,
}

/** Where a recording went, once put on the roads. */
data class TrackMatch(
	val path: List<Coordinate>,
	/** OpenStreetMap numbers of the streets, in the order travelled. */
	val wayIds: List<Long>,
	val distanceMeters: Double,
	/** Part of the accepted positions that are close to the path, from 0 to 1. */
	val onRoadShare: Double,
	/** Speeds seen on whole segments, kept apart from the rest to be learned from. */
	val speeds: List<SpeedObservation> = emptyList(),
)

data class Track(
	val id: UUID,
	val source: String,
	val vehicle: Vehicle,
	val name: String,
	val status: TrackStatus,
	val createdAt: Instant,
	val points: Int = 0,
	/** How many positions were refused, by reason. */
	val rejected: Map<String, Int> = emptyMap(),
	val match: TrackMatch? = null,
	val error: String? = null,
	/** Measures declared for the vehicle that made the recording. */
	val size: VehicleSize = VehicleSize(),
)
