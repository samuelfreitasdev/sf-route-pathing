plugins {
	id("route.base")
}

dependencies {
	implementation(platform(libs.spring.boot.bom))
	implementation(project(":libs:route-core"))
	implementation(libs.jooq)
	implementation(libs.kotlin.coroutines.reactor)

	testImplementation(testFixtures(project(":libs:route-core")))
	testImplementation(testFixtures(project(":libs:route-repository")))
	testImplementation(project(":libs:route-repository"))
}
