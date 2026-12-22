package br.com.sf.route.repository

import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.plan.RoutePlan
import br.com.sf.route.core.plan.RoutePlanRepository
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactive.awaitSingle
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.jooq.impl.SQLDataType
import reactor.core.publisher.Flux
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

private val table = DSL.table("route_plan")
private val id = DSL.field("id", SQLDataType.UUID)
private val source = DSL.field("source", SQLDataType.CLOB)
private val solver = DSL.field("solver", SQLDataType.CLOB)
private val vehicle = DSL.field("vehicle", SQLDataType.CLOB)
private val points = DSL.field("points", SQLDataType.CLOB)
private val legs = DSL.field("legs", SQLDataType.CLOB)
private val avoid = DSL.field("avoid", SQLDataType.CLOB)
private val distance = DSL.field("distance_meters", SQLDataType.DOUBLE)
private val duration = DSL.field("duration_seconds", SQLDataType.DOUBLE)
private val graphKey = DSL.field("graph_key", SQLDataType.CLOB)
private val createdAt = DSL.field("created_at", SQLDataType.TIMESTAMPWITHTIMEZONE)
private val size = DSL.field("size", SQLDataType.CLOB)
private val departure = DSL.field("departure_time", SQLDataType.TIMESTAMPWITHTIMEZONE)
private val pathAsGeoJson = DSL.field("ST_AsGeoJSON(path, 9)", SQLDataType.CLOB).`as`("path_json")

class JooqRoutePlanRepository(
	private val db: DSLContext,
) : RoutePlanRepository {
	override suspend fun save(plan: RoutePlan) {
		// a line needs two positions, even when both points of the route are the same place
		val line = plan.route.path.let { if (it.size == 1) it + it else it }
		val geoJson = Json.write(mapOf("type" to "LineString", "coordinates" to line.map { listOf(it.longitude, it.latitude) }))
		// plain SQL because of the geometry function
		db
			.query(
				"INSERT INTO route_plan (id, source, solver, vehicle, points, legs, distance_meters, duration_seconds, " +
					"graph_key, path, created_at, avoid, departure_time, size) " +
					"VALUES ({0}, {1}, {2}, {3}, {4}, {5}, {6}, {7}, {8}, ST_SetSRID(ST_GeomFromGeoJSON({9}), 4326), {10}, {11}, {12}, {13})",
				DSL.value(plan.id, id),
				DSL.value(plan.source, source),
				DSL.value(plan.solver, solver),
				DSL.value(plan.request.vehicle.name, vehicle),
				DSL.value(Json.write(plan.request.points), points),
				DSL.value(Json.write(plan.route.legs), legs),
				DSL.value(plan.route.distanceMeters, distance),
				DSL.value(plan.route.durationSeconds, duration),
				DSL.value(plan.route.graphKey, graphKey),
				DSL.value(geoJson, SQLDataType.CLOB),
				DSL.value(plan.createdAt.atOffset(ZoneOffset.UTC), createdAt),
				DSL.value(Json.write(plan.request.avoid), avoid),
				DSL.value(plan.request.departureTime?.atOffset(ZoneOffset.UTC), departure),
				DSL.value(Json.write(plan.request.size), size),
			).awaitSingle()
	}

	override suspend fun find(
		source: String,
		id: UUID,
	): RoutePlan? =
		select(
			br.com.sf.route.repository.source
				.eq(source)
				.and(
					br.com.sf.route.repository.id
						.eq(id),
				),
			1,
		).awaitFirstOrNull()?.toPlan()

	override suspend fun list(
		source: String,
		before: Instant?,
		limit: Int,
	): List<RoutePlan> {
		var condition =
			br.com.sf.route.repository.source
				.eq(source)
		if (before != null) condition = condition.and(createdAt.lt(before.atOffset(ZoneOffset.UTC)))
		return select(condition, limit).map { it.toPlan() }.collectList().awaitSingle()
	}

	private fun select(
		condition: Condition,
		limit: Int,
	): Flux<Record> =
		Flux.from(
			db
				.select(id, source, solver, vehicle, points, avoid, departure, size, legs, graphKey, createdAt, pathAsGeoJson)
				.from(table)
				.where(condition)
				.orderBy(createdAt.desc())
				.limit(limit),
		)

	private fun Record.toPlan() =
		RoutePlan(
			id = get(br.com.sf.route.repository.id)!!,
			source = get(br.com.sf.route.repository.source)!!,
			solver = get(br.com.sf.route.repository.solver)!!,
			request =
				RouteRequest(
					Json.points(get(points)!!),
					Vehicle.valueOf(get(vehicle)!!),
					Json.areas(get(avoid)!!),
					get(departure)?.toInstant(),
					Json.size(get(br.com.sf.route.repository.size)),
				),
			route = Route(Json.path(get(pathAsGeoJson)!!), Json.legs(get(legs)!!), get(graphKey)),
			createdAt = get(createdAt)!!.toInstant(),
		)
}
