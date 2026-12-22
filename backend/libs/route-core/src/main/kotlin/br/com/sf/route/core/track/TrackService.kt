package br.com.sf.route.core.track

import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.model.VehicleSize
import java.time.Instant
import java.util.UUID

class TrackClosedException : RuntimeException("the recording no longer receives positions")

class TrackTooLongException(
	max: Int,
) : RuntimeException("a recording holds at most $max positions")

data class Received(
	val added: Int,
	val refused: Int,
)

/** Told how many positions came in, so the application can count them. */
fun interface TrackListener {
	fun received(
		accepted: Int,
		rejected: Map<String, Int>,
	)
}

class TrackService(
	private val tracks: TrackRepository,
	private val maxPoints: Int = 100_000,
	private val listener: TrackListener = TrackListener { _, _ -> },
) {
	suspend fun open(
		source: String,
		vehicle: Vehicle,
		name: String,
		fileDigest: String? = null,
		size: VehicleSize = VehicleSize(),
	): Track =
		tracks.create(
			Track(UUID.randomUUID(), source, vehicle, name.take(NAME_LENGTH), TrackStatus.OPEN, Instant.now(), size = size),
			fileDigest,
		)

	/** Null when the source has no such track. */
	suspend fun append(
		source: String,
		id: UUID,
		points: List<TrackPoint>,
	): Received? {
		val track = tracks.find(source, id) ?: return null
		if (track.status != TrackStatus.OPEN) throw TrackClosedException()
		return store(track, points)
	}

	suspend fun complete(
		source: String,
		id: UUID,
	): Track? {
		tracks.find(source, id) ?: return null
		if (!tracks.complete(id)) throw TrackClosedException()
		return tracks.find(source, id)
	}

	/** A whole file at once. Importing it again finds the same track and adds nothing. */
	suspend fun import(
		source: String,
		vehicle: Vehicle,
		name: String,
		fileDigest: String,
		points: List<TrackPoint>,
		size: VehicleSize = VehicleSize(),
	): Track {
		if (points.size > maxPoints) throw TrackTooLongException(maxPoints)
		val track = open(source, vehicle, name, fileDigest, size)
		// still open means new, or an import that was interrupted
		if (track.status != TrackStatus.OPEN) return track
		store(track, points)
		tracks.complete(track.id)
		return tracks.find(source, track.id) ?: track
	}

	private suspend fun store(
		track: Track,
		points: List<TrackPoint>,
	): Received {
		if (track.points + points.size > maxPoints) throw TrackTooLongException(maxPoints)
		val checked = points.map { it.copy(rejected = TrackRules.check(it)) }
		val added = tracks.append(track.id, checked)
		val reasons = checked.mapNotNull { it.rejected }.groupingBy { it }.eachCount()
		// a batch sent twice is not counted twice
		if (added > 0) listener.received(checked.size - reasons.values.sum(), reasons)
		return Received(added, reasons.values.sum())
	}

	private companion object {
		const val NAME_LENGTH = 120
	}
}
