package br.com.sf.route.core.track

import br.com.sf.route.core.model.Vehicle
import java.time.Instant
import java.util.UUID

interface TrackRepository {
	/** Creates the track, or returns the one already made from the same file by the same source. */
	suspend fun create(
		track: Track,
		fileDigest: String? = null,
	): Track

	suspend fun find(
		source: String,
		id: UUID,
	): Track?

	suspend fun list(
		source: String,
		limit: Int,
	): List<Track>

	/** Keeps the positions whose sequence number is new, and says how many those were. */
	suspend fun append(
		id: UUID,
		points: List<TrackPoint>,
	): Int

	/** In sequence order, refused ones included. */
	suspend fun points(id: UUID): List<TrackPoint>

	suspend fun reject(
		id: UUID,
		sequences: List<Int>,
		reason: String,
	)

	/** OPEN to COMPLETED; false when it was not open. */
	suspend fun complete(id: UUID): Boolean

	/** Takes one completed track, or one left in MATCHING since before [staleBefore], and marks it MATCHING. */
	suspend fun claim(staleBefore: Instant): Track?

	suspend fun matched(
		id: UUID,
		match: TrackMatch,
	)

	suspend fun failed(
		id: UUID,
		error: String,
	)

	suspend fun delete(
		source: String,
		id: UUID,
	): Boolean
}

/** Finds which streets a sequence of positions went through. */
interface MapMatcher {
	suspend fun match(
		points: List<TrackPoint>,
		vehicle: Vehicle,
	): TrackMatch
}
