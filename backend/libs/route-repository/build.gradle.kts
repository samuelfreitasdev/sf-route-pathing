plugins {
	id("route.base")
	`java-library`
	`java-test-fixtures`
}

dependencies {
	api(platform(libs.spring.boot.bom))
	implementation(project(":libs:route-core"))
	api(libs.jooq)
	api(libs.r2dbc.postgresql)
	implementation(libs.jackson.kotlin)
	implementation(libs.kotlin.coroutines.reactor)

	testFixturesApi(libs.testcontainers.postgresql)
	testFixturesImplementation(libs.flyway.postgresql)
	testFixturesImplementation(libs.postgresql.jdbc)
}
