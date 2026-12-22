plugins {
	id("route.base")
}

dependencies {
	implementation(libs.graphhopper.map.matching)
	implementation(project(":libs:route-core"))
	implementation(project(":libs:route-graph"))

	testImplementation(testFixtures(project(":libs:route-graph")))
}
