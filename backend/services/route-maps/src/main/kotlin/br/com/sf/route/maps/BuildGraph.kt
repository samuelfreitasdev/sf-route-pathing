package br.com.sf.route.maps

import br.com.sf.route.graph.GraphCache
import br.com.sf.route.solver.pgrouting.RoutingDbExport
import java.io.File
import kotlin.system.exitProcess

/** Usage: route-maps <map file> <graphs directory> */
fun main(args: Array<String>) {
	if (args.size != 2) {
		System.err.println("usage: route-maps <map file .osm or .osm.pbf> <graphs directory>")
		exitProcess(2)
	}
	val graph = GraphCache(File(args[1])).build(File(args[0]))
	val host = System.getenv("ROUTE_ROUTING_DB_HOST").orEmpty()
	if (host.isNotBlank()) {
		val port = System.getenv("ROUTE_ROUTING_DB_PORT")?.takeIf { it.isNotBlank() } ?: "5432"
		RoutingDbExport("jdbc:postgresql://$host:$port/routing", "route", System.getenv("POSTGRES_PASSWORD").orEmpty())
			.export(graph)
	}
}
