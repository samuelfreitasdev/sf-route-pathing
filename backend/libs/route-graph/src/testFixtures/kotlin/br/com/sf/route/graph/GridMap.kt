package br.com.sf.route.graph

import java.io.File

/** The made-up street grid: junctions 1..9, three per row, from the south-west corner. */
object GridMap {
	fun coordinate(junction: Int): Pair<Double, Double> {
		val index = junction - 1
		return -3.750 + (index / 3) * 0.009 to -38.540 + (index % 3) * 0.009
	}

	fun copyTo(directory: File): File {
		val target = directory.resolve("grid.osm")
		val source = checkNotNull(GridMap::class.java.getResourceAsStream("grid.osm"))
		source.use { input -> target.outputStream().use { input.copyTo(it) } }
		return target
	}

	fun build(directory: File): File = GraphCache(directory.resolve("graphs")).build(copyTo(directory), minNetworkSize = 0)
}
