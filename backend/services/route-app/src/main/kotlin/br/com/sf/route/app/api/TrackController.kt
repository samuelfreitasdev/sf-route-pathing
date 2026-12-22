package br.com.sf.route.app.api

import br.com.sf.route.app.security.SOURCE_ATTRIBUTE
import br.com.sf.route.app.tracks.TrackFiles
import br.com.sf.route.app.tracks.TrackPointDto
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.model.VehicleSize
import br.com.sf.route.core.track.Track
import br.com.sf.route.core.track.TrackRepository
import br.com.sf.route.core.track.TrackService
import br.com.sf.route.core.track.TrackStatus
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DataBufferUtils
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import reactor.core.publisher.Flux
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import java.util.UUID

private const val MAX_BATCH = 1000
private const val MAX_FILE_BYTES = 5 * 1024 * 1024

data class NewTrackDto(
	val vehicle: String,
	val name: String = "",
	val size: VehicleSizeDto = VehicleSizeDto(),
)

data class BatchDto(
	val points: List<TrackPointDto>,
)

data class ReceivedDto(
	val added: Int,
	val refused: Int,
)

data class MatchDto(
	val distanceMeters: Double,
	val onRoadShare: Double,
	val wayIds: List<Long>,
	val path: LineStringDto,
)

data class TrackDto(
	val id: UUID,
	val name: String,
	val vehicle: String,
	val status: TrackStatus,
	val createdAt: Instant,
	val points: Int,
	val rejected: Map<String, Int>,
	val error: String?,
	val match: MatchDto?,
	/** Only when one recording is asked for. */
	val positions: List<PointDto>?,
	val size: VehicleSizeDto,
)

data class TracksDto(
	val tracks: List<TrackDto>,
)

private fun Track.toDto(
	withPath: Boolean,
	positions: List<PointDto>? = null,
) = TrackDto(
	id = id,
	name = name,
	vehicle = vehicle.name.lowercase(),
	status = status,
	createdAt = createdAt,
	points = points,
	rejected = rejected,
	error = error,
	match =
		match?.let { match ->
			val path = if (withPath) match.path.map { listOf(it.longitude, it.latitude) } else emptyList()
			MatchDto(match.distanceMeters, match.onRoadShare, match.wayIds, LineStringDto(path))
		},
	positions = positions,
	size = size.toDto(),
)

@RestController
@RequestMapping("/api/v1/tracks")
class TrackController(
	private val service: TrackService,
	private val tracks: TrackRepository,
) {
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	suspend fun open(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@RequestBody body: NewTrackDto,
	): TrackDto = service.open(source, vehicle(body.vehicle), body.name, size = body.size.toDomain()).toDto(false)

	@PostMapping("/{id}/points")
	suspend fun append(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@PathVariable id: UUID,
		@RequestBody body: BatchDto,
	): ReceivedDto {
		if (body.points.size > MAX_BATCH) {
			throw ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "at most $MAX_BATCH positions per batch")
		}
		// without a sequence number a resent batch could not be told from a new one
		if (body.points.any { it.sequence == null }) {
			throw ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "every position needs a sequence number")
		}
		val received = service.append(source, id, body.points.map { it.toDomain(0) }) ?: missing()
		return ReceivedDto(received.added, received.refused)
	}

	@PostMapping("/{id}/complete")
	@ResponseStatus(HttpStatus.ACCEPTED)
	suspend fun complete(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@PathVariable id: UUID,
	): TrackDto = (service.complete(source, id) ?: missing()).toDto(false)

	/** The body is the file itself, GPX or JSON. A vehicle declared inside it wins over the parameter. */
	@PostMapping("/imports")
	@ResponseStatus(HttpStatus.ACCEPTED)
	suspend fun import(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@RequestParam(defaultValue = "car") vehicle: String,
		@RequestParam(defaultValue = "") name: String,
		@RequestBody body: Flux<DataBuffer>,
	): TrackDto {
		val buffer = DataBufferUtils.join(body, MAX_FILE_BYTES).awaitSingle()
		val content = ByteArray(buffer.readableByteCount()).also { buffer.read(it) }
		DataBufferUtils.release(buffer)
		val digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content))
		val file = TrackFiles.read(content)
		val kind = vehicle(file.vehicle?.type ?: vehicle)
		val size = file.vehicle?.size() ?: VehicleSize()
		return service.import(source, kind, name, digest, file.points, size).toDto(false)
	}

	@GetMapping
	suspend fun list(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@RequestParam(defaultValue = "30") limit: Int,
	): TracksDto = TracksDto(tracks.list(source, limit.coerceIn(1, 100)).map { it.toDto(false) })

	@GetMapping("/{id}")
	suspend fun find(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@PathVariable id: UUID,
	): TrackDto {
		val track = tracks.find(source, id) ?: missing()
		val positions = tracks.points(id).filter { it.rejected == null }.map { PointDto(it.latitude, it.longitude) }
		return track.toDto(true, positions)
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	suspend fun delete(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@PathVariable id: UUID,
	) {
		if (!tracks.delete(source, id)) missing()
	}

	private fun vehicle(name: String) =
		Vehicle.entries.find { it.name.equals(name, ignoreCase = true) }
			?: throw ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "unknown vehicle")

	private fun missing(): Nothing = throw ResponseStatusException(HttpStatus.NOT_FOUND, "no such recording")
}
