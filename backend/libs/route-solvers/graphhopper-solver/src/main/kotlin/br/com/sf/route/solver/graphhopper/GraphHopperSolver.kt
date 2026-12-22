package br.com.sf.route.solver.graphhopper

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
import br.com.sf.route.core.speed.RoadSegment
import br.com.sf.route.core.speed.SegmentSpeed
import br.com.sf.route.core.speed.SpeedAdjustable
import br.com.sf.route.core.speed.SpeedBand
import br.com.sf.route.core.speed.SpeedRules
import br.com.sf.route.core.speed.TravelledSegment
import br.com.sf.route.core.track.MapMatcher
import br.com.sf.route.core.track.TrackMatch
import br.com.sf.route.core.track.TrackPoint
import br.com.sf.route.core.track.TrackRules
import br.com.sf.route.graph.GraphCache
import br.com.sf.route.graph.GraphDefinition
import com.graphhopper.GHRequest
import com.graphhopper.ResponsePath
import com.graphhopper.json.Statement
import com.graphhopper.matching.MapMatching
import com.graphhopper.matching.Observation
import com.graphhopper.util.CustomModel
import com.graphhopper.util.EdgeIteratorState
import com.graphhopper.util.FetchMode
import com.graphhopper.util.GHUtility
import com.graphhopper.util.JsonFeature
import com.graphhopper.util.JsonFeatureCollection
import com.graphhopper.util.PMap
import com.graphhopper.util.exceptions.PointNotFoundException
import com.graphhopper.util.exceptions.PointOutOfBoundsException
import com.graphhopper.util.shapes.GHPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.locationtech.jts.geom.GeometryFactory
import java.io.File
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import org.locationtech.jts.geom.Coordinate as JtsCoordinate

private const val POSITION_ERROR_METERS = 30.0

class GraphHopperSolver(
	private val graph: File,
	private val timeout: Duration,
	threads: Int,
) : Solver,
	MapMatcher,
	SpeedAdjustable,
	AutoCloseable {
	private val hopper =
		GraphDefinition.configure(InterruptibleGraphHopper(), graph.absolutePath).also {
			it.isAllowWrites = false
			check(it.load()) { "there is no graph at $graph" }
		}

	// route computation occupies its thread until the end, so it gets a limited group of its own
	private val dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(threads)

	private val geometry = GeometryFactory()

	override val name = "graphhopper"

	override val vehicles = Vehicle.entries.toSet()

	override val avoidsAreas = true

	override suspend fun solve(request: RouteRequest): Route {
		val closed = closedTo(request.size.completedFor(request.vehicle), request.avoid)
		val band = SpeedBand.of(request.departureTime ?: Instant.now())
		val version = hopper.learned.version
		val legs =
			request.points.zipWithNext().mapIndexed { index, (from, to) ->
				runInterruptible(dispatcher) { leg(from, to, request.vehicle, closed, band, index) }
			}
		return Route(
			path = legs.flatMapIndexed { index, leg -> if (index == 0) leg.path else leg.path.drop(1) },
			legs = legs.map { Leg(it.distance, it.time / 1000.0) },
			graphKey = if (version == 0) graph.name else "${graph.name}+v$version",
		)
	}

	override suspend fun match(
		points: List<TrackPoint>,
		vehicle: Vehicle,
	): TrackMatch =
		runInterruptible(dispatcher) {
			val matching = MapMatching.fromGraphHopper(hopper, PMap().putObject("profile", profile(vehicle)))
			// how far off a reading may be: with the library's 10 m, real streets gave loops and broken sequences
			matching.setMeasurementErrorSigma(POSITION_ERROR_METERS)
			val result = matching.match(points.map { Observation(GHPoint(it.latitude, it.longitude)) })
			val wayId = hopper.encodingManager.getIntEncodedValue("osm_way_id")
			val path = result.mergedPath.calcPoints().map { Coordinate(it.lat, it.lon) }
			val ways = result.edgeMatches.map { it.edgeState.get(wayId).toLong() }
			TrackMatch(
				path = path,
				wayIds = ways.filterIndexed { index, way -> index == 0 || ways[index - 1] != way },
				distanceMeters = result.matchLength,
				onRoadShare = TrackRules.onRoadShare(points, path),
				speeds = SpeedRules.observe(points, result.edgeMatches.map { travelled(it.edgeState) }),
			)
		}

	override suspend fun useSpeeds(
		version: Int,
		speeds: List<SegmentSpeed>,
	): Int =
		runInterruptible(dispatcher) {
			val bySegment = speeds.groupBy { it.segment }
			val ways = bySegment.keys.mapTo(HashSet()) { it.wayId }
			val tables = HashMap<Pair<String, SpeedBand>, HashMap<Int, Double>>()
			val weightings = Vehicle.entries.associateWith { mapWeighting(profile(it)) }
			val wayId = hopper.encodingManager.getIntEncodedValue("osm_way_id")
			var found = 0
			val all = hopper.baseGraph.allEdges
			while (all.next()) {
				if (all.get(wayId).toLong() !in ways) continue
				val forward = all.detach(false)
				for (edge in listOf(forward, forward.detach(true))) {
					val learned = bySegment[travelled(edge).segment] ?: continue
					found++
					for (speed in SpeedRules.withRushHours(learned)) {
						val millis = weightings.getValue(speed.vehicle).calcEdgeMillis(edge, false)
						if (millis <= 0 || millis == Long.MAX_VALUE) continue
						val expected = edge.distance / (millis / 1000.0)
						val key = GHUtility.createEdgeKey(edge.edge, edge.get(EdgeIteratorState.REVERSE_STATE))
						tables.getOrPut(profile(speed.vehicle) to speed.band) { HashMap() }[key] =
							(speed.metersPerSecond / expected).coerceIn(SpeedRules.MIN_FACTOR, SpeedRules.MAX_FACTOR)
					}
				}
			}
			hopper.learned = LearnedSpeeds(version, tables.mapValues { EdgeFactors(it.value) })
			found
		}

	/** The speeds of the map itself, whatever is in use: without the band hint nothing is learned. */
	private fun mapWeighting(profile: String) = hopper.createWeighting(hopper.getProfile(profile), PMap())

	private fun travelled(edge: EdgeIteratorState): TravelledSegment {
		val shape = edge.fetchWayGeometry(FetchMode.ALL).map { Coordinate(it.lat, it.lon) }
		val wayId = edge.get(hopper.encodingManager.getIntEncodedValue("osm_way_id")).toLong()
		return TravelledSegment(RoadSegment.of(wayId, shape), shape)
	}

	private val ResponsePath.path: List<Coordinate>
		get() = points.map { Coordinate(it.lat, it.lon) }

	private fun leg(
		from: Coordinate,
		to: Coordinate,
		vehicle: Vehicle,
		closed: CustomModel?,
		band: SpeedBand,
		index: Int,
	): ResponsePath {
		val request =
			GHRequest(GHPoint(from.latitude, from.longitude), GHPoint(to.latitude, to.longitude))
				.setProfile(profile(vehicle))
		closed?.let { request.customModel = it }
		request.putHint("instructions", false)
		request.putHint(BAND_HINT, band.name)
		request.putHint("timeout_ms", timeout.inWholeMilliseconds)

		val start = TimeSource.Monotonic.markNow()
		val response =
			try {
				hopper.route(request)
			} catch (e: RoutingInterruptedException) {
				Thread.interrupted()
				throw InterruptedException("route computation cancelled")
			}
		if (!response.hasErrors()) return response.best

		val cause = response.errors.first()
		when {
			cause is PointNotFoundException || cause is PointOutOfBoundsException -> {
				throw PointOutOfAreaException("a point of leg ${index + 1} is not near any road of the map")
			}

			start.elapsedNow() >= timeout -> {
				throw RoutingTimeoutException("the route took longer than $timeout")
			}

			else -> {
				throw RouteNotFoundException("no route was found for leg ${index + 1}")
			}
		}
	}

	/** A priority of zero removes from the search the streets this request must not use. */
	private fun closedTo(
		size: VehicleSize,
		areas: List<Area>,
	): CustomModel? {
		val limits =
			listOfNotNull(
				size.heightMeters?.let { "max_height < $it" },
				size.widthMeters?.let { "max_width < $it" },
				size.weightTons?.let { "max_weight < $it && max_weight_except == MISSING" },
			)
		val avoid = avoiding(areas)
		if (limits.isEmpty()) return avoid
		val model = avoid ?: CustomModel()
		limits.forEach { model.addToPriority(Statement.If(it, Statement.Op.MULTIPLY, "0")) }
		return model
	}

	/** A priority of zero on every street that touches an area removes it from the search. */
	private fun avoiding(areas: List<Area>): CustomModel? {
		if (areas.isEmpty()) return null
		val model = CustomModel()
		val features = JsonFeatureCollection()
		areas.forEachIndexed { index, area ->
			val corners = (area.corners + area.corners.first()).map { JtsCoordinate(it.longitude, it.latitude) }
			val polygon = geometry.createPolygon(corners.toTypedArray())
			if (!polygon.isValid) throw InvalidAreaException(index + 1)
			val id = "avoid$index"
			features.features.add(JsonFeature(id, "Feature", null, polygon, emptyMap()))
			model.addToPriority(Statement.If("in_$id", Statement.Op.MULTIPLY, "0"))
		}
		return model.setAreas(features)
	}

	private fun profile(vehicle: Vehicle) =
		when (vehicle) {
			Vehicle.CAR -> GraphDefinition.CAR
			Vehicle.MOTORCYCLE -> GraphDefinition.MOTORCYCLE
			Vehicle.TRUCK -> GraphDefinition.TRUCK
		}

	override fun close() = hopper.close()
}

/** Available when `graphs-directory` points to a directory holding a built graph. */
class GraphHopperSolverProvider : SolverProvider {
	override fun create(settings: Map<String, String>): Solver? {
		val directory = settings["graphs-directory"]?.takeIf { it.isNotBlank() } ?: return null
		val graph = checkNotNull(GraphCache(File(directory)).current()) { "no graph built in $directory" }
		val timeout = settings["timeout-millis"]?.toLong() ?: 5_000
		val threads = settings["threads"]?.toInt() ?: Runtime.getRuntime().availableProcessors()
		return GraphHopperSolver(graph, timeout.milliseconds, threads)
	}
}
