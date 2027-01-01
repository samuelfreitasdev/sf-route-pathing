package br.com.sf.route.solver.pgrouting

import br.com.sf.route.core.model.Area
import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.model.VehicleSize
import br.com.sf.route.core.solver.InvalidAreaException
import br.com.sf.route.core.solver.PointOutOfAreaException
import br.com.sf.route.core.speed.RoadSegment
import br.com.sf.route.core.speed.SegmentSpeed
import br.com.sf.route.core.speed.SpeedBand
import br.com.sf.route.graph.GridMap
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName
import java.io.File
import java.sql.DriverManager
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

private val CALM = Instant.parse("2026-01-05T13:00:00Z")

/** The same made-up grid and the same expectations as the GraphHopper solver. Needs Docker. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PgRoutingSolverTest {
	private val container =
		PostgreSQLContainer(DockerImageName.parse("pgrouting/pgrouting:18-3.7-4.0").asCompatibleSubstituteFor("postgres"))
	private lateinit var solver: PgRoutingSolver

	@BeforeAll
	fun load(
		@TempDir directory: File,
	) {
		container.start()
		val graph = GridMap.build(directory)
		val export = RoutingDbExport(container.jdbcUrl, container.username, container.password)
		assertTrue(export.export(graph))
		assertFalse(export.export(graph), "the same graph is not written twice")
		solver =
			PgRoutingSolver(
				container.host,
				container.firstMappedPort,
				container.databaseName,
				container.username,
				container.password,
				60.seconds,
			)
	}

	@AfterAll
	fun close() {
		solver.close()
		container.stop()
	}

	private fun junction(number: Int) = GridMap.coordinate(number).let { Coordinate(it.first, it.second) }

	private fun route(
		vehicle: Vehicle,
		vararg junctions: Int,
	) = runBlocking { solver.solve(RouteRequest(junctions.map(::junction), vehicle, departureTime = CALM)) }

	private fun openConnections(): Int =
		DriverManager.getConnection(container.jdbcUrl, container.username, container.password).use { connection ->
			connection.createStatement().use { statement ->
				val found = statement.executeQuery("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()")
				found.next()
				found.getInt(1)
			}
		}

	private fun configured(connections: String) =
		PgRoutingSolverProvider().create(
			mapOf(
				"routing-db-host" to container.host,
				"routing-db-port" to container.firstMappedPort.toString(),
				"routing-db-name" to container.databaseName,
				"routing-db-user" to container.username,
				"routing-db-password" to container.password,
				"routing-db-connections" to connections,
			),
		) as PgRoutingSolver

	@Test
	fun `with 2 connections configured, 10 routes at once open only 2`() {
		configured("2").use { limited ->
			val before = openConnections()
			val request = RouteRequest(listOf(junction(1), junction(9)), Vehicle.CAR, departureTime = CALM)

			runBlocking { List(10) { async { limited.solve(request) } }.awaitAll() }

			// the pool keeps them open for the next requests
			assertEquals(2, openConnections() - before)
		}
	}

	@Test
	fun `refuses to start with no connection at all`() {
		assertThrows(IllegalArgumentException::class.java) { configured("0").close() }
	}

	@Test
	fun `follows the streets through the points in order, one leg between each pair`() {
		val route = route(Vehicle.CAR, 1, 3, 9)

		assertEquals(2, route.legs.size)
		assertEquals(4_000.0, route.distanceMeters, 50.0)
		assertTrue(route.durationSeconds > 0)
		assertEquals(junction(1).longitude, route.path.first().longitude, 1e-4)
		assertEquals(junction(9).latitude, route.path.last().latitude, 1e-4)
	}

	@Test
	fun `starts and ends in the middle of a street`() {
		val from = Coordinate(-3.750, -38.5355)
		val to = Coordinate(-3.750, -38.5265)

		val route = runBlocking { solver.solve(RouteRequest(listOf(from, to), Vehicle.CAR)) }

		assertEquals(1_000.0, route.distanceMeters, 20.0)
		assertEquals(from.longitude, route.path.first().longitude, 1e-5)
		assertEquals(to.longitude, route.path.last().longitude, 1e-5)
	}

	@Test
	fun `keeps a truck away from the low bridge that a car uses`() {
		assertTrue(route(Vehicle.TRUCK, 1, 5).distanceMeters > route(Vehicle.CAR, 1, 5).distanceMeters + 500)
	}

	@Test
	fun `goes by the measures of the vehicle, not by its kind, at the bridge 3 meters high`() {
		fun meters(
			vehicle: Vehicle,
			height: Double,
		) = runBlocking {
			solver.solve(RouteRequest(listOf(junction(1), junction(5)), vehicle, departureTime = CALM, size = VehicleSize(heightMeters = height)))
		}.distanceMeters
		val under = route(Vehicle.CAR, 1, 5).distanceMeters

		assertEquals(under, meters(Vehicle.TRUCK, 2.8), 1.0, "a low truck passes")
		assertTrue(meters(Vehicle.CAR, 3.2) > under + 500, "a tall van does not")
	}

	@Test
	fun `respects the one-way street`() {
		assertTrue(route(Vehicle.CAR, 5, 9).distanceMeters > route(Vehicle.CAR, 9, 5).distanceMeters + 500)
	}

	private fun avoiding(
		area: Area,
		vararg junctions: Int,
	) = runBlocking { solver.solve(RouteRequest(junctions.map(::junction), Vehicle.CAR, listOf(area))) }

	@Test
	fun `goes around an area to avoid, and refuses one whose sides cross`() {
		val middle = Coordinate(junction(1).latitude, (junction(1).longitude + junction(2).longitude) / 2)
		val square =
			Area(
				listOf(-1 to -1, -1 to 1, 1 to 1, 1 to -1).map { (dy, dx) ->
					Coordinate(middle.latitude + dy * 0.001, middle.longitude + dx * 0.001)
				},
			)

		assertTrue(avoiding(square, 1, 3).distanceMeters > route(Vehicle.CAR, 1, 3).distanceMeters + 500)
		val bowTie = Area(listOf(junction(1), junction(5), junction(2), junction(4)))
		assertThrows(InvalidAreaException::class.java) { avoiding(bowTie, 1, 9) }
	}

	@Test
	fun `refuses a point far from the map`() {
		assertThrows(PointOutOfAreaException::class.java) {
			runBlocking { solver.solve(RouteRequest(listOf(junction(1), Coordinate(-10.0, -50.0)), Vehicle.CAR)) }
		}
	}

	@Test
	fun `follows learned speeds, leaving a slow street, and drops them when told`() {
		val direct = route(Vehicle.CAR, 1, 3)
		// 1 m/s along the two halves of the southern street
		val slow =
			listOf(1 to 2, 2 to 3).map { (from, to) ->
				val segment = RoadSegment.of(101, listOf(junction(from), junction(to)))
				SegmentSpeed(segment, Vehicle.CAR, SpeedBand.OTHER, 1.0, 1)
			}

		val found = runBlocking { solver.useSpeeds(1, slow) }
		val learned = route(Vehicle.CAR, 1, 3)
		runBlocking { solver.useSpeeds(2, emptyList()) }

		assertEquals(2, found)
		assertTrue(learned.distanceMeters > direct.distanceMeters + 500)
		assertEquals(direct.durationSeconds, route(Vehicle.CAR, 1, 3).durationSeconds, 0.5)
	}
}
