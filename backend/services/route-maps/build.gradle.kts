plugins {
	id("route.base")
	application
}

dependencies {
	implementation(project(":libs:route-graph"))
	implementation(project(":libs:route-solvers:pgrouting-solver"))
}

application {
	mainClass = "br.com.sf.route.maps.BuildGraphKt"
}
