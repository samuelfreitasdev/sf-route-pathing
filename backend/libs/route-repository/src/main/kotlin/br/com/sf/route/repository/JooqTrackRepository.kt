package br.com.sf.route.repository

import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.track.Track
import br.com.sf.route.core.track.TrackMatch
import br.com.sf.route.core.track.TrackPoint
import br.com.sf.route.core.track.TrackRepository
import br.com.sf.route.core.track.TrackStatus
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactive.awaitSingle
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.jooq.impl.SQLDataType
import reactor.core.publisher.Flux
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

private val table = DSL.table("track")
private val id = DSL.field("id", SQLDataType.UUID)
private val source = DSL.field("source", SQLDataType.CLOB)
private val vehicle = DSL.field("vehicle", SQLDataType.CLOB)
private val size = DSL.field("size", SQLDataType.CLOB)
private val name = DSL.field("name", SQLDataType.CLOB)
private val status = DSL.field("status", SQLDataType.CLOB)
private val fileDigest = DSL.field("file_digest", SQLDataType.CLOB)
private val match = DSL.field("match", SQLDataType.CLOB)
private val error = DSL.field("error", SQLDataType.CLOB)
private val createdAt = DSL.field("created_at", SQLDataType.TIMESTAMPWITHTIMEZONE)
private val updatedAt = DSL.field("updated_at", SQLDataType.TIMESTAMPWITHTIMEZONE)

private val pointTable = DSL.table("track_point")
private val trackId = DSL.field("track_id", SQLDataType.UUID)
private val sequence = DSL.field("sequence", SQLDataType.INTEGER)
private val latitude = DSL.field("latitude", SQLDataType.DOUBLE)
private val longitude = DSL.field("longitude", SQLDataType.DOUBLE)
private val time = DSL.field("time", SQLDataType.TIMESTAMPWITHTIMEZONE)
private val speed = DSL.field("speed", SQLDataType.DOUBLE)
private val accuracy = DSL.field("accuracy", SQLDataType.DOUBLE)
private val rejected = DSL.field("rejected", SQLDataType.CLOB)

private val columns = listOf(id, source, vehicle, size, name, status, match, error, createdAt)

/** Positions per INSERT statement. */
private const val CHUNK = 500

private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

private fun now() = Instant.now().utc()

class JooqTrackRepository(
	private val db: DSLContext,
) : TrackRepository {
	override suspend fun create(
		track: Track,
		fileDigest: String?,
	): Track {
		val added =
			db
				.insertInto(table)
				.set(id, track.id)
				.set(br.com.sf.route.repository.source, track.source)
				.set(vehicle, track.vehicle.name)
				.set(size, Json.write(track.size))
				.set(name, track.name)
				.set(status, track.status.name)
				.set(br.com.sf.route.repository.fileDigest, fileDigest)
				.set(createdAt, track.createdAt.utc())
				.set(updatedAt, track.createdAt.utc())
				.onConflictDoNothing()
				.awaitSingle()
		if (added > 0) return track
		val existing =
			Flux.from(
				db.select(columns).from(table).where(
					br.com.sf.route.repository.source
						.eq(track.source)
						.and(
							br.com.sf.route.repository.fileDigest
								.eq(fileDigest),
						),
				),
			)
		return complete(existing.awaitSingle())
	}

	override suspend fun find(
		source: String,
		id: UUID,
	): Track? =
		Flux
			.from(
				db.select(columns).from(table).where(
					br.com.sf.route.repository.id
						.eq(id)
						.and(
							br.com.sf.route.repository.source
								.eq(source),
						),
				),
			).awaitFirstOrNull()
			?.let { complete(it) }

	override suspend fun list(
		source: String,
		limit: Int,
	): List<Track> =
		Flux
			.from(
				db
					.select(columns)
					.from(table)
					.where(
						br.com.sf.route.repository.source
							.eq(source),
					).orderBy(createdAt.desc())
					.limit(limit),
			).collectList()
			.awaitSingle()
			.map { complete(it) }

	override suspend fun append(
		id: UUID,
		points: List<TrackPoint>,
	): Int =
		points.chunked(CHUNK).sumOf { chunk ->
			var insert =
				db.insertInto(pointTable, trackId, sequence, latitude, longitude, time, speed, accuracy, rejected)
			for (point in chunk) {
				insert =
					insert.values(
						id,
						point.sequence,
						point.latitude,
						point.longitude,
						point.time.utc(),
						point.speedMetersPerSecond,
						point.accuracyMeters,
						point.rejected,
					)
			}
			insert.onConflictDoNothing().awaitSingle()
		}

	override suspend fun points(id: UUID): List<TrackPoint> =
		Flux
			.from(
				db
					.select(sequence, latitude, longitude, time, speed, accuracy, rejected)
					.from(pointTable)
					.where(trackId.eq(id))
					.orderBy(sequence),
			).map {
				TrackPoint(
					sequence = it.get(sequence)!!,
					latitude = it.get(latitude)!!,
					longitude = it.get(longitude)!!,
					time = it.get(time)!!.toInstant(),
					speedMetersPerSecond = it.get(speed),
					accuracyMeters = it.get(accuracy),
					rejected = it.get(rejected),
				)
			}.collectList()
			.awaitSingle()

	override suspend fun reject(
		id: UUID,
		sequences: List<Int>,
		reason: String,
	) {
		db
			.update(pointTable)
			.set(rejected, reason)
			.where(trackId.eq(id))
			.and(sequence.`in`(sequences))
			.awaitSingle()
	}

	override suspend fun complete(id: UUID): Boolean =
		db
			.update(table)
			.set(status, TrackStatus.COMPLETED.name)
			.set(updatedAt, now())
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).and(status.eq(TrackStatus.OPEN.name))
			.awaitSingle() > 0

	override suspend fun claim(staleBefore: Instant): Track? {
		// skipping locked rows lets several instances work without taking the same track
		val claimed =
			Flux
				.from(
					db.resultQuery(
						"UPDATE track SET status = 'MATCHING', updated_at = now() WHERE id = " +
							"(SELECT id FROM track WHERE status = 'COMPLETED' OR (status = 'MATCHING' AND updated_at < {0}) " +
							"ORDER BY updated_at LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING id",
						DSL.value(staleBefore.utc(), updatedAt),
					),
				).awaitFirstOrNull() ?: return null
		val found =
			Flux.from(
				db.select(columns).from(table).where(
					br.com.sf.route.repository.id
						.eq(claimed.get("id", UUID::class.java)),
				),
			)
		return found.awaitFirstOrNull()?.let { complete(it) }
	}

	override suspend fun matched(
		id: UUID,
		match: TrackMatch,
	) {
		val kind =
			Flux
				.from(
					db.select(vehicle).from(table).where(
						br.com.sf.route.repository.id
							.eq(id),
					),
				).awaitFirstOrNull()
				?.value1() ?: return
		// before the status changes: a track seen as matched already has its speeds
		JooqSpeedRepository(db).keep(id, Vehicle.valueOf(kind), match.speeds)
		db
			.update(table)
			.set(status, TrackStatus.MATCHED.name)
			.set(br.com.sf.route.repository.match, Json.write(match.copy(speeds = emptyList())))
			.set(updatedAt, now())
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).awaitSingle()
	}

	override suspend fun failed(
		id: UUID,
		error: String,
	) {
		db
			.update(table)
			.set(status, TrackStatus.FAILED.name)
			.set(br.com.sf.route.repository.error, error)
			.set(updatedAt, now())
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).awaitSingle()
	}

	override suspend fun delete(
		source: String,
		id: UUID,
	): Boolean =
		db
			.deleteFrom(table)
			.where(
				br.com.sf.route.repository.id
					.eq(id),
			).and(
				br.com.sf.route.repository.source
					.eq(source),
			).awaitSingle() > 0

	/** Adds the counts, which come from the positions themselves. */
	private suspend fun complete(record: Record): Track {
		val key = record.get(id)!!
		val counts =
			Flux
				.from(
					db
						.select(rejected, DSL.count())
						.from(pointTable)
						.where(trackId.eq(key))
						.groupBy(rejected),
				).map { it.value1() to it.value2() }
				.collectList()
				.awaitSingle()
		return Track(
			id = key,
			source = record.get(source)!!,
			vehicle = Vehicle.valueOf(record.get(vehicle)!!),
			name = record.get(name)!!,
			size = Json.size(record.get(br.com.sf.route.repository.size)),
			status = TrackStatus.valueOf(record.get(status)!!),
			createdAt = record.get(createdAt)!!.toInstant(),
			points = counts.sumOf { it.second },
			rejected = counts.mapNotNull { (reason, n) -> reason?.let { it to n } }.toMap(),
			match = record.get(match)?.let(Json::match),
			error = record.get(error),
		)
	}
}
