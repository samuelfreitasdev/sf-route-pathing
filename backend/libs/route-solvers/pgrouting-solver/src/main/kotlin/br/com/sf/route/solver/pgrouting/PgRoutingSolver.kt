package br.com.sf.route.solver.pgrouting

import br.com.sf.route.core.model.Area
import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Leg
import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.model.VehicleSize
import br.com.sf.route.core.solver.InvalidAreaException
import br.com.sf.route.core.solver.PointOutOfAreaException
import br.com.sf.route.core.solver.RouteNotFoundException
import br.com.sf.route.core.solver.RoutingTimeoutException
import br.com.sf.route.core.solver.Solver
import br.com.sf.route.core.solver.SolverProvider
import br.com.sf.route.core.solver.SolverUnavailableException
import br.com.sf.route.core.speed.SegmentSpeed
import br.com.sf.route.core.speed.SpeedAdjustable
import br.com.sf.route.core.speed.SpeedBand
import br.com.sf.route.core.speed.SpeedRules
import io.github.oshai.kotlinlogging.KotlinLogging
import io.r2dbc.pool.ConnectionPool
import io.r2dbc.pool.ConnectionPoolConfiguration
import io.r2dbc.postgresql.PostgresqlConnectionConfiguration
import io.r2dbc.postgresql.PostgresqlConnectionFactory
import io.r2dbc.spi.Connection
import io.r2dbc.spi.R2dbcException
import io.r2dbc.spi.Row
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactive.awaitSingle
import kotlinx.coroutines.withContext
import reactor.core.publisher.Flux
import java.time.Instant
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.toJavaDuration

private val logger = KotlinLogging.logger {}

/** A point farther than this from every road is outside the map. */
private const val MAX_SNAP_METERS = 2_000.0

/** Kept away from the ends of a road, where pgRouting would treat the point as the junction itself. */
private const val EDGE_MARGIN = 1e-6

/** Rows per statement when learned speeds are copied. */
private const val CHUNK = 1_000

/** How far around the two ends the search looks first, in degrees (0.03 is about 3 km). */
private const val MIN_MARGIN = 0.03
private const val MARGIN_PART = 0.25

/** How many searches can be running in the routing database at once. */
private const val DEFAULT_CONNECTIONS = 4

private const val QUERY_CANCELED = "57014"

/** The nearest place on a road. */
private data class Snap(
	val road: Long,
	val fraction: Double,
)

private data class Piece(
	val meters: Double,
	val seconds: Double,
	val path: List<Coordinate>,
)

class PgRoutingSolver(
	host: String,
	port: Int,
	database: String,
	user: String,
	password: String,
	private val timeout: Duration,
	connections: Int = DEFAULT_CONNECTIONS,
) : Solver,
	SpeedAdjustable,
	AutoCloseable {
	init {
		require(connections > 0) { "routing-db-connections must be at least 1, not $connections" }
	}

	private val pool =
		ConnectionPool(
			ConnectionPoolConfiguration
				.builder(
					PostgresqlConnectionFactory(
						PostgresqlConnectionConfiguration
							.builder()
							.host(host)
							.port(port)
							.database(database)
							.username(user)
							.password(password)
							// cancelling a request does not stop a query in the server, so the server has its own limit
							.statementTimeout(timeout.toJavaDuration())
							.build(),
					),
				).initialSize(0)
				.maxSize(connections)
				.build(),
		)

	override val name = "pgrouting"

	override val vehicles = Vehicle.entries.toSet()

	override val avoidsAreas = true

	override suspend fun solve(request: RouteRequest): Route {
		val band = SpeedBand.of(request.departureTime ?: Instant.now())
		return database { connection ->
			// the streets this request must not use: inside an avoided area, or too small or weak for the vehicle
			val closed = limits(request.size.completedFor(request.vehicle)) + " " + avoiding(connection, request.avoid)
			val perMeter =
				connection
					.query("SELECT cost_per_meter FROM vehicle WHERE name = '${request.vehicle.name}'") { it.number(0) }
					.single()
			val snaps = request.points.mapIndexed { index, point -> snap(connection, point, request.vehicle, closed, index) }
			val legs =
				request.points.indices.drop(1).map { to ->
					val ends = request.points[to - 1] to request.points[to]
					val search = Search(request.vehicle, band, perMeter, closed, snaps[to - 1], snaps[to])
					leg(connection, search, ends) ?: throw RouteNotFoundException("no route was found for leg $to")
				}
			Route(
				path = legs.flatMapIndexed { index, leg -> if (index == 0) leg.path else leg.path.drop(1) },
				legs = legs.map { Leg(it.meters, it.seconds) },
				graphKey = connection.query("SELECT graph_key FROM routing_meta") { it.get(0, String::class.java)!! }.single(),
			)
		}
	}

	private data class Search(
		val vehicle: Vehicle,
		val band: SpeedBand,
		val costPerMeter: Double,
		/** SQL condition keeping out the streets not to be used, or blank. */
		val closed: String,
		val from: Snap,
		val to: Snap,
	)

	private suspend fun leg(
		connection: Connection,
		search: Search,
		ends: Pair<Coordinate, Coordinate>,
	): Piece? {
		if (search.from == search.to) return Piece(0.0, 0.0, listOf(ends.first, ends.second))
		val (a, b) = ends
		val margin =
			maxOf(MIN_MARGIN, MARGIN_PART * maxOf(abs(a.latitude - b.latitude), abs(a.longitude - b.longitude)))
		val box =
			"r.geom && ST_MakeEnvelope(${minOf(a.longitude, b.longitude) - margin}, ${minOf(a.latitude, b.latitude) - margin}, " +
				"${maxOf(a.longitude, b.longitude) + margin}, ${maxOf(a.latitude, b.latitude) + margin}, 4326)"
		// reading the whole map is slow, so it is only done when the way goes far around
		return path(connection, search, box) ?: path(connection, search, "true")
	}

	private suspend fun path(
		connection: Connection,
		search: Search,
		area: String,
	): Piece? {
		val v = search.vehicle.column
		val distancePart = "r.length_m * ${search.costPerMeter}"

		fun cost(
			column: String,
			learned: String,
		) = "CASE WHEN r.$column < 0 THEN -1 ELSE (r.$column - $distancePart) / COALESCE($learned.factor, 1) + $distancePart END"

		fun learned(
			alias: String,
			forward: Boolean,
		) = "LEFT JOIN learned $alias ON $alias.vehicle = '${search.vehicle.name}' AND $alias.band = '${search.band.name}' " +
			"AND $alias.road_id = r.id AND $alias.forward = $forward"
		// the roads the two points are on are always part of the search: they were chosen among the open ones
		val roads =
			"SELECT r.id, r.source, r.target, ${cost("${v}_cost", "f")} AS cost, ${cost("${v}_rcost", "b")} AS reverse_cost " +
				"FROM road r ${learned("f", true)} ${learned("b", false)} " +
				"WHERE ($area ${search.closed}) OR r.id IN (${search.from.road}, ${search.to.road})"
		val restrictions = "SELECT path, 'Infinity'::float8 AS cost FROM restriction WHERE vehicle = '${search.vehicle.name}'"
		val points =
			"SELECT 1 AS pid, ${search.from.road}::bigint AS edge_id, ${search.from.fraction}::float8 AS fraction " +
				"UNION ALL SELECT 2, ${search.to.road}::bigint, ${search.to.fraction}::float8"
		// each road of the answer is travelled from position a to position b of its line, between 0 and 1
		val position = { node: String ->
			"CASE $node WHEN -1 THEN ${search.from.fraction}::float8 WHEN -2 THEN ${search.to.fraction}::float8 " +
				"WHEN r.source THEN 0::float8 ELSE 1::float8 END"
		}
		val sql =
			"WITH p AS (SELECT * FROM pgr_trsp_withPoints(\$1, \$2, \$3, -1::bigint, -2::bigint, directed => true)), " +
				"s AS (SELECT seq, node, edge, lead(node) OVER (ORDER BY seq) AS next FROM p), " +
				"t AS (SELECT s.seq, r.*, ${position("s.node")} AS a, ${position("s.next")} AS b " +
				"FROM s JOIN road r ON r.id = s.edge) " +
				"SELECT abs(t.b - t.a) * t.length_m, " +
				"abs(t.b - t.a) * (CASE WHEN t.b >= t.a THEN t.${v}_s ELSE t.${v}_rs END) / COALESCE(l.factor, 1), " +
				"ST_AsGeoJSON(CASE WHEN t.b >= t.a THEN ST_LineSubstring(t.geom, t.a, t.b) " +
				"ELSE ST_Reverse(ST_LineSubstring(t.geom, t.b, t.a)) END, 7) " +
				"FROM t LEFT JOIN learned l ON l.vehicle = '${search.vehicle.name}' AND l.band = '${search.band.name}' " +
				"AND l.road_id = t.id AND l.forward = (t.b >= t.a) WHERE t.a <> t.b ORDER BY t.seq"
		val statement =
			connection
				.createStatement(sql)
				.bind(0, roads)
				.bind(1, restrictions)
				.bind(2, points)
		val pieces =
			Flux
				.from(statement.execute())
				.concatMap { result -> result.map { row, _ -> Piece(row.number(0), row.number(1), line(row.get(2, String::class.java)!!)) } }
				.collectList()
				.awaitSingle()
		if (pieces.isEmpty()) return null
		return Piece(
			meters = pieces.sumOf { it.meters },
			seconds = pieces.sumOf { it.seconds },
			path = pieces.flatMapIndexed { index, piece -> if (index == 0) piece.path else piece.path.drop(1) },
		)
	}

	private suspend fun snap(
		connection: Connection,
		point: Coordinate,
		vehicle: Vehicle,
		closed: String,
		index: Int,
	): Snap {
		val at = "ST_SetSRID(ST_MakePoint(${point.longitude}, ${point.latitude}), 4326)"
		val v = vehicle.column
		val found =
			connection
				.query(
					"SELECT r.id, ST_LineLocatePoint(r.geom, $at), ST_Distance(r.geom::geography, $at::geography) " +
						"FROM road r WHERE (r.${v}_cost >= 0 OR r.${v}_rcost >= 0) $closed ORDER BY r.geom <-> $at LIMIT 1",
				) { Snap(it.number(0).toLong(), it.number(1).coerceIn(EDGE_MARGIN, 1 - EDGE_MARGIN)) to it.number(2) }
				.firstOrNull()
		if (found == null || found.second > MAX_SNAP_METERS) {
			throw PointOutOfAreaException("point ${index + 1} is not near any road of the map")
		}
		return found.first
	}

	private fun limits(size: VehicleSize): String =
		listOfNotNull(
			size.heightMeters?.let { "AND r.max_height >= $it" },
			size.widthMeters?.let { "AND r.max_width >= $it" },
			size.weightTons?.let { "AND (r.max_weight >= $it OR r.weight_exempt)" },
		).joinToString(" ")

	/** A condition that keeps out every street touching one of the areas. */
	private suspend fun avoiding(
		connection: Connection,
		areas: List<Area>,
	): String =
		areas
			.mapIndexed { index, area ->
				val ring = (area.corners + area.corners.first()).joinToString(",") { "${it.longitude} ${it.latitude}" }
				val polygon = "ST_GeomFromText('POLYGON(($ring))', 4326)"
				val valid = connection.query("SELECT ST_IsValid($polygon)") { it.get(0, java.lang.Boolean::class.java)!! }.single()
				if (!valid.booleanValue()) throw InvalidAreaException(index + 1)
				"AND NOT ST_Intersects(r.geom, $polygon)"
			}.joinToString(" ")

	override suspend fun useSpeeds(
		version: Int,
		speeds: List<SegmentSpeed>,
	): Int =
		database { connection ->
			connection.beginTransaction().awaitFirstOrNull()
			try {
				connection.query("DELETE FROM learned") { 0 }
				for (chunk in SpeedRules.withRushHours(speeds).chunked(CHUNK)) copy(connection, chunk)
				val found =
					connection.query("SELECT count(DISTINCT (road_id, forward)) FROM learned") { it.number(0).toInt() }.single()
				connection.commitTransaction().awaitFirstOrNull()
				found
			} catch (e: Throwable) {
				withContext(NonCancellable) { connection.rollbackTransaction().awaitFirstOrNull() }
				throw e
			}
		}

	private suspend fun copy(
		connection: Connection,
		speeds: List<SegmentSpeed>,
	) {
		// numbers and enum names only, so they can go straight into the statement
		val values =
			speeds.joinToString(",") {
				val s = it.segment
				"(${s.wayId}::bigint, ${s.from.latitude}::float8, ${s.from.longitude}::float8, ${s.to.latitude}::float8, " +
					"${s.to.longitude}::float8, '${it.vehicle.name}', '${it.band.name}', ${it.metersPerSecond}::float8)"
			}

		fun direction(forward: Boolean): String {
			val (from, to) = if (forward) "from" to "to" else "to" to "from"
			val seconds =
				Vehicle.entries.joinToString(" ") { "WHEN '${it.name}' THEN r.${it.column}_${if (forward) "s" else "rs"}" }
			return "SELECT r.id, $forward, n.vehicle, n.band, greatest(${SpeedRules.MIN_FACTOR}, " +
				"least(${SpeedRules.MAX_FACTOR}, n.speed * (CASE n.vehicle $seconds END) / r.length_m)) " +
				"FROM new n JOIN road r ON r.way_id = n.way_id AND r.${from}_lat = n.from_lat AND r.${from}_lon = n.from_lon " +
				"AND r.${to}_lat = n.to_lat AND r.${to}_lon = n.to_lon " +
				"WHERE (CASE n.vehicle $seconds END) > 0 AND r.length_m > 0"
		}
		connection.query(
			"WITH new (way_id, from_lat, from_lon, to_lat, to_lon, vehicle, band, speed) AS (VALUES $values) " +
				"INSERT INTO learned ${direction(true)} UNION ALL ${direction(false)} ON CONFLICT DO NOTHING",
		) { 0 }
	}

	private suspend fun <T> database(work: suspend (Connection) -> T): T {
		try {
			val connection = pool.create().awaitSingle()
			try {
				return work(connection)
			} finally {
				withContext(NonCancellable) { connection.close().awaitFirstOrNull() }
			}
		} catch (e: R2dbcException) {
			if (e.sqlState == QUERY_CANCELED) throw RoutingTimeoutException("the route took longer than $timeout")
			// only the kind of failure: the message may quote the statement, which has coordinates
			logger.warn { "routing database failure: ${e.javaClass.simpleName} ${e.sqlState}" }
			throw SolverUnavailableException(name)
		}
	}

	private suspend fun <T : Any> Connection.query(
		sql: String,
		read: (Row) -> T,
	): List<T> =
		Flux
			.from(createStatement(sql).execute())
			.concatMap { result -> result.map { row, _ -> read(row) } }
			.collectList()
			.awaitSingle()

	private fun Row.number(index: Int) = (get(index) as Number).toDouble()

	/** The coordinates of a GeoJSON line, which this program asked the database to write. */
	private fun line(geoJson: String): List<Coordinate> =
		POSITION
			.findAll(geoJson)
			.map { Coordinate(it.groupValues[2].toDouble(), it.groupValues[1].toDouble()) }
			.toList()

	override fun close() = pool.dispose()

	private companion object {
		val POSITION = Regex("""\[(-?[\d.]+),(-?[\d.]+)]""")
	}
}

/** Available when `routing-db-host` says where the routing database is. */
class PgRoutingSolverProvider : SolverProvider {
	override fun create(settings: Map<String, String>): Solver? {
		val host = settings["routing-db-host"]?.takeIf { it.isNotBlank() } ?: return null
		return PgRoutingSolver(
			host = host,
			port = settings["routing-db-port"]?.toInt() ?: 5432,
			database = settings["routing-db-name"] ?: "routing",
			user = settings["routing-db-user"] ?: "route",
			password = settings["routing-db-password"].orEmpty(),
			timeout = (settings["routing-db-timeout-millis"]?.toLong() ?: 30_000).milliseconds,
			connections = settings["routing-db-connections"]?.toInt() ?: DEFAULT_CONNECTIONS,
		)
	}
}
