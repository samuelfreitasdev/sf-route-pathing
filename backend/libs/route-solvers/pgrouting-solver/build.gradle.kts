plugins {
	id("route.base")
	`java-library`
}

dependencies {
	implementation(platform(libs.spring.boot.bom))
	implementation(project(":libs:route-core"))
	implementation(project(":libs:route-graph"))
	implementation(libs.r2dbc.postgresql)
	implementation(libs.r2dbc.pool)
	implementation(libs.postgresql.jdbc)
	implementation(libs.kotlin.coroutines.reactor)

	testImplementation(platform(libs.spring.boot.bom))
	testImplementation(libs.testcontainers.postgresql)
	testImplementation(testFixtures(project(":libs:route-graph")))
}
