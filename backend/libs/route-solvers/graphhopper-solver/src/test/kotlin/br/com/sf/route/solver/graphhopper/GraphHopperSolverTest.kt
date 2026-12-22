package br.com.sf.route.solver.graphhopper

import br.com.sf.route.core.model.Area
import br.com.sf.route.core.model.Coordinate
import br.com.sf.route.core.model.RouteRequest
import br.com.sf.route.core.model.Vehicle
import br.com.sf.route.core.model.VehicleSize
import br.com.sf.route.core.solver.InvalidAreaException
import br.com.sf.route.core.solver.PointOutOfAreaException
import br.com.sf.route.graph.GridMap
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GraphHopperSolverTest {
	private lateinit var solver: GraphHopperSolver

	@BeforeAll
	fun load(
		@TempDir directory: File,
	) {
		solver = GraphHopperSolver(GridMap.build(directory), 5.seconds, threads = 2)
	}

	@AfterAll
	fun close() = solver.close()

	private fun junction(number: Int) = GridMap.coordinate(number).let { Coordinate(it.first, it.second) }

	private fun route(
		vehicle: Vehicle,
		vararg junctions: Int,
	) = runBlocking { solver.solve(RouteRequest(junctions.map(::junction), vehicle)) }

	@Test
	fun `follows the streets through the points in order, one leg between each pair`() {
		val route = route(Vehicle.CAR, 1, 3, 9)

		assertEquals(2, route.legs.size)
		assertEquals(4_000.0, route.distanceMeters, 50.0)
		assertTrue(route.durationSeconds > 0)
		assertEquals(junction(1), route.path.first())
		assertEquals(junction(9), route.path.last())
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
			solver.solve(RouteRequest(listOf(junction(1), junction(5)), vehicle, size = VehicleSize(heightMeters = height)))
		}.distanceMeters
		val under = route(Vehicle.CAR, 1, 5).distanceMeters

		assertEquals(under, meters(Vehicle.TRUCK, 2.8), 1.0, "a low truck passes")
		assertTrue(meters(Vehicle.CAR, 3.2) > under + 500, "a tall van does not")
	}

	@Test
	fun `respects the one-way street`() {
		assertTrue(route(Vehicle.CAR, 5, 9).distanceMeters > route(Vehicle.CAR, 9, 5).distanceMeters + 500)
	}

	/** A small square around the middle of the block between two junctions. */
	private fun blockade(
		from: Int,
		to: Int,
	): Area {
		val latitude = (junction(from).latitude + junction(to).latitude) / 2
		val longitude = (junction(from).longitude + junction(to).longitude) / 2
		val half = 0.001
		return Area(
			listOf(
				Coordinate(latitude - half, longitude - half),
				Coordinate(latitude - half, longitude + half),
				Coordinate(latitude + half, longitude + half),
				Coordinate(latitude + half, longitude - half),
			),
		)
	}

	private fun avoiding(
		area: Area,
		vararg junctions: Int,
	) = runBlocking { solver.solve(RouteRequest(junctions.map(::junction), Vehicle.CAR, listOf(area))) }

	@Test
	fun `goes around an area to avoid`() {
		val direct = route(Vehicle.CAR, 1, 3)
		val around = avoiding(blockade(1, 2), 1, 3)

		assertTrue(around.distanceMeters > direct.distanceMeters + 500)
		assertEquals(direct.distanceMeters, route(Vehicle.CAR, 1, 3).distanceMeters, "the area is only for its request")
	}

	@Test
	fun `refuses an area whose sides cross`() {
		val bowTie = Area(listOf(junction(1), junction(5), junction(2), junction(4)))

		assertThrows(InvalidAreaException::class.java) { avoiding(bowTie, 1, 9) }
	}

	@Test
	fun `refuses a point far from the map`() {
		assertThrows(PointOutOfAreaException::class.java) {
			runBlocking { solver.solve(RouteRequest(listOf(junction(1), Coordinate(-10.0, -50.0)), Vehicle.CAR)) }
		}
	}
}
