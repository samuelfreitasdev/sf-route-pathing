package br.com.sf.route.graph

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GraphCacheTest {
	@TempDir
	lateinit var directory: File

	@Test
	fun `builds once, reuses the graph, and builds another when the adjustments change`() {
		val cache = GraphCache(directory.resolve("graphs"))
		val map = GridMap.copyTo(directory)
		assertNull(cache.current())

		val first = cache.build(map, minNetworkSize = 0)
		val builtAt = first.resolve("properties").lastModified()
		val again = cache.build(map, minNetworkSize = 0)

		assertEquals(first, again)
		assertEquals(builtAt, again.resolve("properties").lastModified())
		assertNotEquals(first, cache.build(map, speedAdjustmentsVersion = "1", minNetworkSize = 0))
		assertEquals(cache.build(map, minNetworkSize = 0), cache.current())
	}
}
