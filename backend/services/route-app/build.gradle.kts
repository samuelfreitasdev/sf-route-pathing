plugins {
	id("route.base")
	id("org.jetbrains.kotlin.plugin.spring")
	alias(libs.plugins.spring.boot)
}

dependencies {
	implementation(platform(libs.spring.boot.bom))

	implementation(project(":libs:route-core"))
	implementation(project(":libs:route-repository"))
	implementation(project(":libs:route-queue:postgres-queue"))
	implementation(project(":libs:route-queue:redis-queue"))
	implementation(project(":libs:route-solvers:graphhopper-solver"))
	implementation(project(":libs:route-solvers:haversine-solver"))
	implementation(project(":libs:route-solvers:pgrouting-solver"))

	implementation(libs.spring.webflux)
	implementation(libs.spring.actuator)
	implementation(libs.spring.opentelemetry)
	implementation(libs.spring.r2dbc)
	implementation(libs.spring.flyway)
	implementation(libs.flyway.postgresql)
	implementation(libs.postgresql.jdbc)
	implementation(libs.jooq)
	implementation(libs.micrometer.prometheus)
	implementation(libs.jackson.kotlin)
	implementation(libs.kotlin.reflect)
	implementation(libs.kotlin.coroutines.reactor)

	testImplementation(libs.spring.test)
	testImplementation(testFixtures(project(":libs:route-graph")))
	testImplementation(testFixtures(project(":libs:route-repository")))
}

springBoot {
	mainClass = "br.com.sf.route.app.RoutePathingApplicationKt"
}

// only the runnable jar: a second, plain one would be ambiguous for the Dockerfile
tasks.named<Jar>("jar") {
	enabled = false
}
