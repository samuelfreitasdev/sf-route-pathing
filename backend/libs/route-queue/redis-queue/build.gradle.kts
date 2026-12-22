plugins {
	id("route.base")
	`java-library`
}

dependencies {
	api(platform(libs.spring.boot.bom))
	implementation(project(":libs:route-core"))
	api(libs.lettuce)
	implementation(libs.kotlin.coroutines.reactor)

	testImplementation(testFixtures(project(":libs:route-core")))
	testImplementation(libs.testcontainers)
}
