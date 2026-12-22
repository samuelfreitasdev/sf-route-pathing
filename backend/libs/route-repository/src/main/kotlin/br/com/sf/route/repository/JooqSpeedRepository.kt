package br.com.sf.route.repository

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.speed.Calibration
import br.com.sf.route.core.speed.RoadSegment
import br.com.sf.route.core.speed.SegmentSpeed
import br.com.sf.route.core.speed.SpeedBand
import br.com.sf.route.core.speed.SpeedObservation
import br.com.sf.route.core.speed.SpeedRepository
import kotlinx.coroutines.reactive.awaitSingle
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.jooq.impl.SQLDataType
import reactor.core.publisher.Flux
import java.time.Instant
import java.time.ZoneOffset

private val observationTable = DSL.table("speed_observation")
private val calibrationTable = DSL.table("calibration")
private val speedTable = DSL.table("calibration_speed")

private val trackId = DSL.field("track_id", SQLDataType.UUID)
private val vehicle = DSL.field("vehicle", SQLDataType.CLOB)
private val wayId = DSL.field("way_id", SQLDataType.BIGINT)
private val fromLat = DSL.field("from_lat", SQLDataType.DOUBLE)
private val fromLon = DSL.field("from_lon", SQLDataType.DOUBLE)
private val toLat = DSL.field("to_lat", SQLDataType.DOUBLE)
private val toLon = DSL.field("to_lon", SQLDataType.DOUBLE)
private val band = DSL.field("band", SQLDataType.CLOB)
private val meters = DSL.field("meters", SQLDataType.DOUBLE)
private val seconds = DSL.field("seconds", SQLDataType.DOUBLE)
private val version = DSL.field("version", SQLDataType.INTEGER)
private val speed = DSL.field("speed", SQLDataType.DOUBLE)
private val samples = DSL.field("samples", SQLDataType.INTEGER)
private val createdAt = DSL.field("created_at", SQLDataType.TIMESTAMPWITHTIMEZONE)
private val segments = DSL.field("segments", SQLDataType.INTEGER)
private val observations = DSL.field("observations", SQLDataType.INTEGER)

/** Rows per INSERT statement. */
private const val CHUNK = 500

private fun Record.segment() =
	RoadSegment(
		get(wayId)!!,
		Coordinate(get(fromLat)!!, get(fromLon)!!),
		Coordinate(get(toLat)!!, get(toLon)!!),
	)

class JooqSpeedRepository(
	private val db: DSLContext,
) : SpeedRepository {
	override suspend fun observations(): List<Pair<Vehicle, SpeedObservation>> =
		Flux
			.from(db.select(vehicle, wayId, fromLat, fromLon, toLat, toLon, band, meters, seconds).from(observationTable))
			.map {
				Vehicle.valueOf(it.get(vehicle)!!) to
					SpeedObservation(it.segment(), SpeedBand.valueOf(it.get(band)!!), it.get(meters)!!, it.get(seconds)!!)
			}.collectList()
			.awaitSingle()

	override suspend fun publish(
		speeds: List<SegmentSpeed>,
		observations: Int,
	): Calibration {
		// one statement per part: the version only counts once all of its speeds are in, so it starts with none
		val now = Instant.now()
		val number =
			Flux
				.from(
					db
						.insertInto(calibrationTable, createdAt, br.com.sf.route.repository.segments, br.com.sf.route.repository.observations)
						.values(now.atOffset(ZoneOffset.UTC), 0, observations)
						.returningResult(version),
				).awaitSingle()
				.value1()!!
		speeds.chunked(CHUNK).forEach { chunk ->
			var insert =
				db.insertInto(speedTable, listOf(version, vehicle, wayId, fromLat, fromLon, toLat, toLon, band, speed, samples))
			for (learned in chunk) {
				insert =
					insert.values(
						listOf(
							number,
							learned.vehicle.name,
							learned.segment.wayId,
							learned.segment.from.latitude,
							learned.segment.from.longitude,
							learned.segment.to.latitude,
							learned.segment.to.longitude,
							learned.band.name,
							learned.metersPerSecond,
							learned.samples,
						),
					)
			}
			insert.awaitSingle()
		}
		val count = speeds.map { it.segment }.distinct().size
		db
			.update(calibrationTable)
			.set(br.com.sf.route.repository.segments, count)
			.where(version.eq(number))
			.awaitSingle()
		return Calibration(number, now, count, observations)
	}

	// a version still being written has no segments yet and is not seen
	override suspend fun versions(): List<Calibration> =
		Flux
			.from(
				db
					.select(version, createdAt, segments, observations)
					.from(calibrationTable)
					.where(segments.gt(0))
					.orderBy(version.desc()),
			).map { Calibration(it.value1()!!, it.value2()!!.toInstant(), it.value3()!!, it.value4()!!) }
			.collectList()
			.awaitSingle()

	override suspend fun speeds(version: Int): List<SegmentSpeed> =
		Flux
			.from(
				db
					.select(vehicle, wayId, fromLat, fromLon, toLat, toLon, band, speed, samples)
					.from(speedTable)
					.where(
						br.com.sf.route.repository.version
							.eq(version),
					),
			).map {
				SegmentSpeed(
					it.segment(),
					Vehicle.valueOf(it.get(vehicle)!!),
					SpeedBand.valueOf(it.get(band)!!),
					it.get(speed)!!,
					it.get(samples)!!,
				)
			}.collectList()
			.awaitSingle()

	override suspend fun delete(version: Int): Boolean =
		db
			.deleteFrom(calibrationTable)
			.where(
				br.com.sf.route.repository.version
					.eq(version),
			).awaitSingle() > 0

	/** What one recording showed, replacing what it showed before. */
	suspend fun keep(
		track: java.util.UUID,
		vehicle: Vehicle,
		seen: List<SpeedObservation>,
	) {
		db.deleteFrom(observationTable).where(trackId.eq(track)).awaitSingle()
		seen.chunked(CHUNK).forEach { chunk ->
			var insert =
				db.insertInto(
					observationTable,
					listOf(trackId, br.com.sf.route.repository.vehicle, wayId, fromLat, fromLon, toLat, toLon, band, meters, seconds),
				)
			for (one in chunk) {
				insert =
					insert.values(
						listOf(
							track,
							vehicle.name,
							one.segment.wayId,
							one.segment.from.latitude,
							one.segment.from.longitude,
							one.segment.to.latitude,
							one.segment.to.longitude,
							one.band.name,
							one.meters,
							one.seconds,
						),
					)
			}
			insert.awaitSingle()
		}
	}
}
