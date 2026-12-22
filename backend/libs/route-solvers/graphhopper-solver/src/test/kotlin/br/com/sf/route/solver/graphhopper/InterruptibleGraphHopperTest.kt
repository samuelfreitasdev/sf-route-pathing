package br.com.sf.route.solver.graphhopper

import br.com.sf.route.graph.GraphDefinition
import br.com.sf.route.graph.GridMap
import com.graphhopper.GHRequest
import com.graphhopper.util.shapes.GHPoint
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class InterruptibleGraphHopperTest {
	@Test
	fun `GraphHopper abandons a computation whose thread was interrupted`(
		@TempDir directory: File,
	) {
		val hopper = GraphDefinition.configure(InterruptibleGraphHopper(), GridMap.build(directory).absolutePath)
		check(hopper.load())
		val request =
			GridMap.coordinate(1).let { from ->
				GridMap.coordinate(9).let { to -> GHRequest(GHPoint(from.first, from.second), GHPoint(to.first, to.second)) }
			}
		request.profile = GraphDefinition.CAR

		try {
			assertFalse(hopper.route(request).hasErrors())
			Thread.currentThread().interrupt()
			assertThrows(RoutingInterruptedException::class.java) { hopper.route(request) }
		} finally {
			Thread.interrupted()
			hopper.close()
		}
	}
}
