package br.com.sf.route.solver.pgrouting

import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.speed.RoadSegment
import br.com.sf.route.graph.GraphDefinition
import com.graphhopper.GraphHopper
import com.graphhopper.routing.ev.MaxWeightExcept
import com.graphhopper.routing.weighting.Weighting
import com.graphhopper.util.EdgeIteratorState
import com.graphhopper.util.FetchMode
import com.graphhopper.util.PMap
import io.github.oshai.kotlinlogging.KotlinLogging
import org.postgresql.PGConnection
import org.postgresql.copy.PGCopyOutputStream
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

private val logger = KotlinLogging.logger {}

/** Changes when the tables change, so an old copy is replaced. */
private const val FORMAT = 2

internal fun profile(vehicle: Vehicle) =
	when (vehicle) {
		Vehicle.CAR -> GraphDefinition.CAR
		Vehicle.MOTORCYCLE -> GraphDefinition.MOTORCYCLE
		Vehicle.TRUCK -> GraphDefinition.TRUCK
	}

/** Column prefix of each vehicle. */
internal val Vehicle.column get() = name.lowercase()

/**
 * Writes the streets of a graph into the tables pgRouting reads. Access by vehicle, one-way streets, truck limits and
 * forbidden turns come from the graph, so both solvers see the same map.
 */
class RoutingDbExport(
	private val url: String,
	private val user: String,
	private val password: String,
) {
	/** False when the database already holds this graph. */
	fun export(graph: File): Boolean {
		val key = "${graph.name}/$FORMAT"
		DriverManager.getConnection(url, user, password).use { connection ->
			connection.run("CREATE EXTENSION IF NOT EXISTS pgrouting CASCADE")
			connection.run("CREATE TABLE IF NOT EXISTS routing_meta (graph_key text NOT NULL)")
			connection.createStatement().use { statement ->
				val current = statement.executeQuery("SELECT graph_key FROM routing_meta")
				if (current.next() && current.getString(1) == key) {
					logger.info { "routing database already holds graph ${graph.name}" }
					return false
				}
			}
			val hopper = GraphDefinition.configure(GraphHopper(), graph.absolutePath)
			hopper.isAllowWrites = false
			check(hopper.load()) { "there is no graph at $graph" }
			try {
				// all or nothing: routes keep using the old tables until the new ones are complete
				connection.autoCommit = false
				createTables(connection)
				writeRoads(connection, hopper)
				writeRestrictions(connection, hopper)
				connection.run("DELETE FROM routing_meta")
				connection.run("INSERT INTO routing_meta VALUES ('$key')")
				connection.commit()
				connection.autoCommit = true
				connection.run("ANALYZE")
			} finally {
				hopper.close()
			}
		}
		logger.info { "routing database filled from graph ${graph.name}" }
		return true
	}

	private fun createTables(connection: Connection) {
		val costs =
			Vehicle.entries.joinToString(",") { v ->
				// seconds and search cost, forwards and backwards; a negative number means forbidden
				listOf("s", "rs", "cost", "rcost").joinToString(",") { "${v.column}_$it double precision NOT NULL" }
			}
		connection.run("DROP TABLE IF EXISTS road, restriction, vehicle, learned")
		connection.run(
			"CREATE TABLE road (id bigint PRIMARY KEY, source bigint NOT NULL, target bigint NOT NULL, " +
				"way_id bigint NOT NULL, from_lat double precision NOT NULL, from_lon double precision NOT NULL, " +
				"to_lat double precision NOT NULL, to_lon double precision NOT NULL, length_m double precision NOT NULL, " +
				"geom geometry(LineString, 4326) NOT NULL, max_height double precision NOT NULL, " +
				"max_width double precision NOT NULL, max_weight double precision NOT NULL, " +
				"weight_exempt boolean NOT NULL, $costs)",
		)
		connection.run("CREATE TABLE restriction (vehicle text NOT NULL, path bigint[] NOT NULL)")
		// the part of the search cost that depends only on distance, which learned speeds must not touch
		connection.run("CREATE TABLE vehicle (name text PRIMARY KEY, cost_per_meter double precision NOT NULL)")
		connection.run(
			"CREATE TABLE learned (road_id bigint NOT NULL, forward boolean NOT NULL, vehicle text NOT NULL, " +
				"band text NOT NULL, factor double precision NOT NULL, PRIMARY KEY (vehicle, band, road_id, forward))",
		)
	}

	private fun writeRoads(
		connection: Connection,
		hopper: GraphHopper,
	) {
		val weightings = Vehicle.entries.associateWith { weighting(hopper, it) }
		val usable =
			Vehicle.entries.associateWith { hopper.encodingManager.getBooleanEncodedValue("${profile(it)}_subnetwork") }
		val wayId = hopper.encodingManager.getIntEncodedValue("osm_way_id")
		// infinity where the map sets no limit
		val limits = listOf("max_height", "max_width", "max_weight").map { hopper.encodingManager.getDecimalEncodedValue(it) }
		val exception = hopper.encodingManager.getEnumEncodedValue("max_weight_except", MaxWeightExcept::class.java)
		PGCopyOutputStream(connection.unwrap(PGConnection::class.java), "COPY road FROM STDIN").bufferedWriter().use { out ->
			val edges = hopper.baseGraph.allEdges
			while (edges.next()) {
				val edge = edges.detach(false)
				val shape = edge.fetchWayGeometry(FetchMode.ALL).map { Coordinate(it.lat, it.lon) }
				if (shape.size < 2) continue
				val segment = RoadSegment.of(edge.get(wayId).toLong(), shape)
				val line = shape.joinToString(",") { "${it.longitude} ${it.latitude}" }
				val costs =
					Vehicle.entries.flatMap { vehicle ->
						// islands cut off from the rest of the map would trap a route
						val island = edge.get(usable.getValue(vehicle))
						val weighting = weightings.getValue(vehicle)
						val seconds = listOf(false, true).map { seconds(weighting, edge, it, island) }
						val cost = listOf(false, true).map { cost(weighting, edge, it, island) }
						seconds + cost
					}
				val values =
					listOf<Any>(
						edge.edge + 1,
						edge.baseNode,
						edge.adjNode,
						segment.wayId,
						segment.from.latitude,
						segment.from.longitude,
						segment.to.latitude,
						segment.to.longitude,
						edge.distance,
						"SRID=4326;LINESTRING($line)",
					) + limits.map { edge.get(it) } + (edge.get(exception) != MaxWeightExcept.MISSING) + costs
				out.appendLine(values.joinToString("\t"))
			}
		}
		connection.run("CREATE INDEX road_geom ON road USING gist (geom)")
		connection.run("CREATE INDEX road_way ON road (way_id)")
		Vehicle.entries.forEach {
			val perMeter = (hopper.getProfile(profile(it)).customModel?.distanceInfluence ?: 0.0) / 1000
			connection.run("INSERT INTO vehicle VALUES ('${it.name}', $perMeter)")
		}
	}

	private fun writeRestrictions(
		connection: Connection,
		hopper: GraphHopper,
	) {
		val explorer = hopper.baseGraph.createEdgeExplorer()
		PGCopyOutputStream(connection.unwrap(PGConnection::class.java), "COPY restriction FROM STDIN").bufferedWriter().use { out ->
			Vehicle.entries.forEach { vehicle ->
				val weighting = weighting(hopper, vehicle)
				for (node in 0 until hopper.baseGraph.nodes) {
					val around = mutableListOf<Int>()
					val iterator = explorer.setBaseNode(node)
					while (iterator.next()) around += iterator.edge
					for (from in around) {
						for (to in around) {
							if (from != to && weighting.calcTurnWeight(from, node, to).isInfinite()) {
								out.appendLine("${vehicle.name}\t{${from + 1},${to + 1}}")
							}
						}
					}
				}
			}
		}
	}

	private fun weighting(
		hopper: GraphHopper,
		vehicle: Vehicle,
	) = hopper.createWeighting(hopper.getProfile(profile(vehicle)), PMap())

	private fun cost(
		weighting: Weighting,
		edge: EdgeIteratorState,
		reverse: Boolean,
		island: Boolean,
	): Double {
		if (island) return -1.0
		val weight = weighting.calcEdgeWeight(edge, reverse)
		return if (weight.isFinite()) weight else -1.0
	}

	private fun seconds(
		weighting: Weighting,
		edge: EdgeIteratorState,
		reverse: Boolean,
		island: Boolean,
	): Double = if (cost(weighting, edge, reverse, island) < 0) -1.0 else weighting.calcEdgeMillis(edge, reverse) / 1000.0

	private fun Connection.run(sql: String) {
		createStatement().use { it.execute(sql) }
	}
}
